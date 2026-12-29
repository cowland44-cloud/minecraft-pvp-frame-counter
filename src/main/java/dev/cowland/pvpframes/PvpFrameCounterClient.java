package dev.cowland.pvpframes;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.block.AbstractRailBlock;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.entity.Entity;
import net.minecraft.entity.decoration.EndCrystalEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.vehicle.AbstractMinecartEntity;
import net.minecraft.item.BlockItem;
import net.minecraft.item.CrossbowItem;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import java.util.UUID;
import java.util.HashSet;
import java.util.Set;

public class PvpFrameCounterClient implements ClientModInitializer {
    private static long renderedFrames;
    static boolean enabled = true, hudVisible = true, xbowEnabled = true, dtapEnabled = true;
    static int crystalsRequired = 2;
    static int xbowTarget = 20, dtapTarget = 30;
    static int xbowTimeLimitMillis = 500, dtapTimeLimitMillis = 500;

    private static final int IDLE = 0;
    private static final int RAIL = 1, CART = 2, IGNITED = 3, WAIT_XBOW_AND_EXPLOSION = 4;
    private static final int HIT = 1, OBSIDIAN = 2, CRYSTAL = 3;
    private static int xbowStage, dtapStage;
    private static boolean xbowRunning, dtapRunning;
    private static int xbowStart, dtapStart, crystalsHit;
    private static long xbowStartedAt, dtapStartedAt, pendingRailAtNanos;
    private static int pendingRailAtFrame;
    private static BlockPos pendingRailPos, pendingObsidianPos;
    private static boolean pendingRail, pendingCart, pendingObsidian, pendingCrystal;
    private static UUID cartUuid, crystalUuid;
    private static Set<UUID> cartsBeforePlacement = new HashSet<>();
    private static Set<UUID> crystalsBeforePlacement = new HashSet<>();
    private static AbstractMinecartEntity trackedCart;
    private static EndCrystalEntity trackedCrystal;
    private static boolean crossbowWasCharged, crossbowFired, cartExploded, igniteAttempted;
    private static boolean pendingOverloadCart, xbowOverload;
    private static Set<UUID> overloadCartsBefore = new HashSet<>();
    private static int overloadAttempts, overloadTotal, overloadBest = Integer.MAX_VALUE;
    private static int xbowAttempts, xbowTotal, xbowBest = Integer.MAX_VALUE;
    private static int dtapAttempts, dtapTotal, dtapBest = Integer.MAX_VALUE;
    private static String lastResultText = "";
    private static long lastResultUntilNanos;
    private static Path configPath;
    private static KeyBinding hudKey, modKey, xbowKey, dtapKey, settingsKey;

    @Override
    public void onInitializeClient() {
        configPath = MinecraftClient.getInstance().runDirectory.toPath().resolve("config/pvp-frame-counter.properties");
        loadStats();

        hudKey = register("key.pvpframes.toggle_hud", GLFW.GLFW_KEY_H);
        modKey = register("key.pvpframes.toggle_mod", GLFW.GLFW_KEY_J);
        xbowKey = register("key.pvpframes.toggle_xbow", GLFW.GLFW_KEY_K);
        dtapKey = register("key.pvpframes.toggle_dtap", GLFW.GLFW_KEY_L);
        settingsKey = register("key.pvpframes.open_settings", GLFW.GLFW_KEY_O);

        HudRenderCallback.EVENT.register((context, tickCounter) -> {
            renderedFrames++;
            if (enabled && hudVisible) renderHud(context);
        });

        // Stage 1: successfully place a rail. The next client tick verifies the block exists.
        UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
            if (!enabled || !world.isClient() || player != MinecraftClient.getInstance().player) return ActionResult.PASS;
            ItemStack stack = player.getStackInHand(hand);
            if (xbowEnabled && stack.getItem() instanceof BlockItem blockItem && blockItem.getBlock() instanceof AbstractRailBlock) {
                pendingRailPos = hit.getBlockPos().offset(hit.getSide());
                pendingRailAtNanos = System.nanoTime();
                pendingRail = true;
            }
            if (dtapRunning && dtapStage == HIT && stack.getItem() instanceof BlockItem blockItem
                    && blockItem.getBlock() == net.minecraft.block.Blocks.OBSIDIAN) {
                pendingObsidianPos = hit.getBlockPos().offset(hit.getSide());
                pendingObsidian = true;
            } else if (dtapRunning && dtapStage == OBSIDIAN && stack.isOf(Items.END_CRYSTAL)
                    && hit.getBlockPos().equals(pendingObsidianPos)) {
                crystalsBeforePlacement = new HashSet<>();
                for (EndCrystalEntity crystal : world.getEntitiesByClass(EndCrystalEntity.class, new Box(pendingObsidianPos).expand(3.0), e -> true)) {
                    crystalsBeforePlacement.add(crystal.getUuid());
                }
                pendingCrystal = true;
            }
            if (xbowRunning && (xbowStage == CART || (xbowStage == RAIL && pendingCart))
                    && stack.isOf(Items.MINECART) && pendingRailPos != null
                    && hit.getBlockPos().isWithinDistance(pendingRailPos, 2.0)) {
                overloadCartsBefore = new HashSet<>();
                for (AbstractMinecartEntity cart : world.getEntitiesByClass(AbstractMinecartEntity.class, new Box(pendingRailPos).expand(3.0), e -> true)) overloadCartsBefore.add(cart.getUuid());
                pendingOverloadCart = true;
            }
            if (xbowRunning && xbowStage == RAIL && stack.isOf(Items.MINECART) && !pendingCart) {
                cartsBeforePlacement = new HashSet<>();
                for (AbstractMinecartEntity cart : world.getEntitiesByClass(AbstractMinecartEntity.class, new Box(pendingRailPos).expand(3.0), e -> true)) {
                    cartsBeforePlacement.add(cart.getUuid());
                }
                pendingCart = true;
            }
            return ActionResult.PASS;
        });

        // Flint and steel must be used on the minecart, not merely selected.
        UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
            if (world.isClient() && player == MinecraftClient.getInstance().player && xbowRunning
                    && xbowStage == CART && entity instanceof AbstractMinecartEntity cart
                    && cartUuid != null && cartUuid.equals(cart.getUuid())
                    && player.getStackInHand(hand).isOf(Items.FLINT_AND_STEEL)) {
                // The next tick verifies that ignition actually took effect.
                igniteAttempted = true;
                trackedCart = cart;
            }
            return ActionResult.PASS;
        });

        // A D-tap begins only with a sprinting hit on another player.
        AttackEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
            if (!enabled || !dtapEnabled || !world.isClient() || player != MinecraftClient.getInstance().player) return ActionResult.PASS;
            if (entity instanceof PlayerEntity && player.isSprinting()) {
                resetDtap();
                dtapRunning = true;
                dtapStage = HIT;
                dtapStart = (int) renderedFrames;
                dtapStartedAt = System.nanoTime();
            }
            return ActionResult.PASS;
        });

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (hudKey.wasPressed()) { hudVisible = !hudVisible; saveStats(); }
            while (modKey.wasPressed()) { enabled = !enabled; resetXbow(); resetDtap(); saveStats(); }
            while (xbowKey.wasPressed()) { xbowEnabled = !xbowEnabled; resetXbow(); saveStats(); }
            while (dtapKey.wasPressed()) { dtapEnabled = !dtapEnabled; resetDtap(); saveStats(); }
            while (settingsKey.wasPressed()) client.setScreen(new PvpFrameSettingsScreen(client.currentScreen));
            if (client.player == null || client.world == null) return;

            long now = System.nanoTime();
            if (pendingRail) {
                pendingRail = false;
                if (client.world.getBlockState(pendingRailPos).getBlock() instanceof AbstractRailBlock) {
                    resetXbow();
                    xbowRunning = true; xbowStage = RAIL;
                    xbowStart = (int) renderedFrames;
                    xbowStartedAt = pendingRailAtNanos;
                    showResult("Xbow: rail placed");
                }
            }
            if (xbowRunning) {
                if (!enabled || !xbowEnabled || now - xbowStartedAt >= xbowTimeLimitMillis * 1_000_000L) {
                    resetXbow();
                    showResult("Xbow timed out / cancelled");
                } else {
                    if (pendingOverloadCart) {
                        pendingOverloadCart = false;
                        var extraCarts = client.world.getEntitiesByClass(AbstractMinecartEntity.class, new Box(pendingRailPos).expand(3.0), e -> true);
                        if (extraCarts.stream().anyMatch(cart -> !overloadCartsBefore.contains(cart.getUuid()))) {
                            xbowOverload = true;
                            showResult("Xbow OVERLOAD detected");
                        }
                    }
                    if (pendingCart) {
                        // Keep checking after the placement interaction. The cart may not
                        // exist in the client world until a later tick due to server sync.
                        var carts = client.world.getEntitiesByClass(AbstractMinecartEntity.class,
                                new Box(pendingRailPos).expand(3.0), e -> true);
                        if (!carts.isEmpty()) {
                            trackedCart = carts.stream().filter(cart -> !cartsBeforePlacement.contains(cart.getUuid())).findFirst().orElse(null);
                        }
                        if (trackedCart != null) {
                            pendingCart = false;
                            cartUuid = trackedCart.getUuid();
                            xbowStage = CART;
                            showResult("Xbow: cart placed");
                        }
                    }
                    if (xbowStage == CART && igniteAttempted && cartUuid != null) {
                        // Reacquire the cart from the client world every tick. This avoids
                        // relying on the entity instance captured by the interaction callback
                        // while the server's ignition update is still syncing to the client.
                        Entity currentCart = client.world.getEntity(cartUuid);
                        if (currentCart instanceof AbstractMinecartEntity currentMinecart) {
                            trackedCart = currentMinecart;
                            if (currentMinecart.isOnFire()) {
                                igniteAttempted = false;
                                xbowStage = IGNITED;
                                showResult("Xbow: cart ignited");
                            }
                        }
                    }

                    // Track charging from the start of the sequence. Players often load the
                    // crossbow before placing the rail/cart, so starting this watcher at CART
                    // misses the charged -> fired transition entirely.
                    if (xbowStage == RAIL || xbowStage == CART || xbowStage == IGNITED || xbowStage == WAIT_XBOW_AND_EXPLOSION) {
                        boolean chargedNow = hasChargedCrossbow(client.player);
                        if (chargedNow) {
                            crossbowWasCharged = true;
                        } else if (crossbowWasCharged) {
                            // Only accept the shot once the cart has been placed. A shot made
                            // during the rail setup must not count as the xbow shot.
                            if (xbowStage != RAIL) crossbowFired = true;
                            crossbowWasCharged = false;
                        }

                        if (trackedCart != null && (trackedCart.isRemoved() || client.world.getEntity(cartUuid) == null)) {
                            cartExploded = true;
                        }
                        if (xbowStage == IGNITED) xbowStage = WAIT_XBOW_AND_EXPLOSION;
                        if (crossbowFired && cartExploded) {
                            finishXbow(framesFromNanos(now - xbowStartedAt), (now - xbowStartedAt) / 1_000_000L);
                        }
                    }
                }
            }

            if (pendingObsidian && dtapRunning) {
                pendingObsidian = false;
                if (client.world.getBlockState(pendingObsidianPos).isOf(net.minecraft.block.Blocks.OBSIDIAN)) {
                    dtapStage = OBSIDIAN;
                    showResult("D-tap: obsidian placed");
                }
            }
            if (pendingCrystal && dtapRunning && dtapStage == OBSIDIAN) {
                pendingCrystal = false;
                var crystals = client.world.getEntitiesByClass(EndCrystalEntity.class,
                        new Box(pendingObsidianPos).expand(2.0), e -> true);
                if (!crystals.isEmpty()) {
                    trackedCrystal = crystals.stream().filter(crystal -> !crystalsBeforePlacement.contains(crystal.getUuid())).findFirst().orElse(null);
                }
                if (trackedCrystal != null) {
                    crystalUuid = trackedCrystal.getUuid();
                    dtapStage = CRYSTAL;
                    showResult("D-tap: crystal placed");
                }
            }
            if (dtapRunning) {
                if (!enabled || !dtapEnabled || now - dtapStartedAt >= dtapTimeLimitMillis * 1_000_000L) {
                    resetDtap();
                    showResult("D-tap timed out / cancelled");
                } else if (dtapStage == CRYSTAL && trackedCrystal != null
                        && (trackedCrystal.isRemoved() || client.world.getEntity(crystalUuid) == null)) {
                    crystalsHit++;
                    if (crystalsHit >= crystalsRequired) {
                        finishDtap(framesFromNanos(now - dtapStartedAt), (now - dtapStartedAt) / 1_000_000L);
                    } else {
                        dtapStage = OBSIDIAN;
                        trackedCrystal = null;
                        crystalUuid = null;
                        showResult("D-tap: explosion " + crystalsHit + "/" + crystalsRequired);
                    }
                }
            }
        });
    }

    private static KeyBinding register(String translationKey, int key) {
        return KeyBindingHelper.registerKeyBinding(new KeyBinding(
                translationKey, InputUtil.Type.KEYSYM, key, KeyBinding.Category.MISC));
    }

    private static boolean hasChargedCrossbow(PlayerEntity player) {
        return CrossbowItem.isCharged(player.getMainHandStack()) || CrossbowItem.isCharged(player.getOffHandStack());
    }

    private static void resetXbow() {
        xbowRunning = false; xbowStage = IDLE; pendingRail = false; pendingCart = false;
        pendingRailPos = null; cartUuid = null; trackedCart = null;
        pendingOverloadCart = false; xbowOverload = false;
        crossbowWasCharged = false; crossbowFired = false; cartExploded = false; igniteAttempted = false;
    }

    private static void resetDtap() {
        dtapRunning = false; dtapStage = IDLE; pendingObsidian = false; pendingCrystal = false;
        pendingObsidianPos = null; crystalUuid = null; trackedCrystal = null; crystalsHit = 0;
    }

    private static void finishXbow(int frames, long elapsedMillis) {
        xbowRunning = false; xbowStage = IDLE;
        if (frames <= 0) return;
        if (xbowOverload) {
            overloadAttempts++; overloadTotal += frames; overloadBest = Math.min(overloadBest, frames);
            showResult("Xbow OVERLOAD: " + frames + "f | " + formatElapsed(elapsedMillis));
        } else {
            xbowAttempts++; xbowTotal += frames; xbowBest = Math.min(xbowBest, frames);
            showResult("Crossbow completed: " + frames + "f | " + formatElapsed(elapsedMillis));
        }
        saveStats();
    }

    private static void finishDtap(int frames, long elapsedMillis) {
        dtapRunning = false; dtapStage = IDLE;
        if (frames <= 0) return;
        dtapAttempts++; dtapTotal += frames; dtapBest = Math.min(dtapBest, frames);
        showResult("Crystal D-tap completed: " + frames + "f | " + formatElapsed(elapsedMillis));
        saveStats();
    }

    private static int framesFromNanos(long elapsedNanos) { return (int) Math.max(0L, Math.round(elapsedNanos / 20_000_000.0)); }

    private static String formatElapsed(long millis) { return String.format(java.util.Locale.ROOT, "%.3fs", millis / 1000.0); }

    private static void showResult(String message) {
        lastResultText = message;
        lastResultUntilNanos = System.nanoTime() + 3_000_000_000L;
    }

    private static void renderHud(DrawContext context) {
        MinecraftClient client = MinecraftClient.getInstance();
        var renderer = client.textRenderer;
        String line;
        if (xbowRunning) line = "Xbow " + xbowStageName() + " | " + framesFromNanos(System.nanoTime() - xbowStartedAt) + "f | " + formatElapsed((System.nanoTime() - xbowStartedAt) / 1_000_000L);
        else if (dtapRunning) line = "D-tap " + dtapStageName() + " | " + framesFromNanos(System.nanoTime() - dtapStartedAt) + "f | " + formatElapsed((System.nanoTime() - dtapStartedAt) / 1_000_000L) + " (" + crystalsHit + "/" + crystalsRequired + ")";
        else if (System.nanoTime() < lastResultUntilNanos) line = lastResultText;
        else line = enabled ? "PvP Frames | Xbow PB " + best(xbowBest) + "f | D-tap PB " + best(dtapBest) + "f" : "PvP Frames: OFF";
        int width = renderer.getWidth(line) + 16;
        int x = (client.getWindow().getScaledWidth() - width) / 2;
        context.fill(x, 8, x + width, 33, 0xC9000000);
        context.drawText(renderer, Text.literal(line), x + 8, 16, 0xFFFFFFFF, true);
    }

    private static String xbowStageName() {
        return switch (xbowStage) { case RAIL -> "rail"; case CART -> "cart"; case IGNITED -> "ignited"; case WAIT_XBOW_AND_EXPLOSION -> "waiting for shot + explosion"; default -> "starting"; };
    }
    private static String dtapStageName() {
        return switch (dtapStage) { case HIT -> "sprint hit"; case OBSIDIAN -> "obsidian"; case CRYSTAL -> "crystal"; default -> "starting"; };
    }

    static String xbowAverageText() { return xbowAttempts == 0 ? "--" : xbowTotal / xbowAttempts + "f"; }
    static String overloadAverageText() { return overloadAttempts == 0 ? "--" : overloadTotal / overloadAttempts + "f"; }
    static String overloadBestText() { return best(overloadBest) + "f"; }
    static String dtapAverageText() { return dtapAttempts == 0 ? "--" : dtapTotal / dtapAttempts + "f"; }
    static String xbowBestText() { return best(xbowBest) + "f"; }
    static String dtapBestText() { return best(dtapBest) + "f"; }
    private static String best(int value) { return value == Integer.MAX_VALUE ? "--" : Integer.toString(value); }

    private static void loadStats() {
        Properties p = new Properties();
        try {
            if (Files.exists(configPath)) try (var in = Files.newInputStream(configPath)) { p.load(in); }
            xbowAttempts = Integer.parseInt(p.getProperty("xbowAttempts", "0"));
            xbowTotal = Integer.parseInt(p.getProperty("xbowTotal", "0"));
            xbowBest = Integer.parseInt(p.getProperty("xbowBest", "-1")); if (xbowBest < 0) xbowBest = Integer.MAX_VALUE;
            dtapAttempts = Integer.parseInt(p.getProperty("dtapAttempts", "0"));
            dtapTotal = Integer.parseInt(p.getProperty("dtapTotal", "0"));
            dtapBest = Integer.parseInt(p.getProperty("dtapBest", "-1")); if (dtapBest < 0) dtapBest = Integer.MAX_VALUE;
            overloadAttempts = Integer.parseInt(p.getProperty("overloadAttempts", "0"));
            overloadTotal = Integer.parseInt(p.getProperty("overloadTotal", "0"));
            overloadBest = Integer.parseInt(p.getProperty("overloadBest", "-1")); if (overloadBest < 0) overloadBest = Integer.MAX_VALUE;
            xbowTarget = Integer.parseInt(p.getProperty("xbowTarget", "20"));
            dtapTarget = Integer.parseInt(p.getProperty("dtapTarget", "30"));
            xbowTimeLimitMillis = Integer.parseInt(p.getProperty("xbowTimeLimitMillis", "500"));
            dtapTimeLimitMillis = Integer.parseInt(p.getProperty("dtapTimeLimitMillis", "500"));
            crystalsRequired = Integer.parseInt(p.getProperty("crystalsRequired", "2"));
        } catch (Exception ignored) { }
    }

    static void saveStats() {
        Properties p = new Properties();
        p.setProperty("xbowAttempts", Integer.toString(xbowAttempts)); p.setProperty("xbowTotal", Integer.toString(xbowTotal));
        p.setProperty("xbowBest", Integer.toString(xbowBest == Integer.MAX_VALUE ? -1 : xbowBest));
        p.setProperty("dtapAttempts", Integer.toString(dtapAttempts)); p.setProperty("dtapTotal", Integer.toString(dtapTotal));
        p.setProperty("dtapBest", Integer.toString(dtapBest == Integer.MAX_VALUE ? -1 : dtapBest));
        p.setProperty("overloadAttempts", Integer.toString(overloadAttempts));
        p.setProperty("overloadTotal", Integer.toString(overloadTotal));
        p.setProperty("overloadBest", Integer.toString(overloadBest == Integer.MAX_VALUE ? -1 : overloadBest));
        p.setProperty("xbowTarget", Integer.toString(xbowTarget)); p.setProperty("dtapTarget", Integer.toString(dtapTarget));
        p.setProperty("xbowTimeLimitMillis", Integer.toString(xbowTimeLimitMillis));
        p.setProperty("dtapTimeLimitMillis", Integer.toString(dtapTimeLimitMillis));
        p.setProperty("crystalsRequired", Integer.toString(crystalsRequired));
        try {
            Files.createDirectories(configPath.getParent());
            try (var out = Files.newOutputStream(configPath)) { p.store(out, "PvP Frame Counter settings and statistics"); }
        } catch (IOException ignored) { }
    }
}
