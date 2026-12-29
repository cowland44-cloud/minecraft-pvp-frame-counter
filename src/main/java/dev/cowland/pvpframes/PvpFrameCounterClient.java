package dev.cowland.pvpframes;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.entity.Entity;
import net.minecraft.entity.decoration.EndCrystalEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.block.AbstractRailBlock;
import net.minecraft.item.BlockItem;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.world.World;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

public class PvpFrameCounterClient implements ClientModInitializer {
    private static long renderedFrames = 0;
    static boolean enabled = true;
    static boolean hudVisible = true;
    static boolean xbowEnabled = true;
    static boolean dtapEnabled = true;
    private static boolean xbowRunning = false;
    private static boolean dtapRunning = false;
    private static int xbowStart = 0;
    private static int dtapStart = 0;
    private static int crystalsHit = 0;
    static int crystalsRequired = 2;
    private static int arrowsBeforeShot = -1;
    private static int xbowAttempts = 0, xbowTotal = 0, xbowBest = Integer.MAX_VALUE;
    private static int dtapAttempts = 0, dtapTotal = 0, dtapBest = Integer.MAX_VALUE;
    static int xbowTarget = 20, dtapTarget = 30; // Example targets.
    static int xbowTimeLimitMillis = 500, dtapTimeLimitMillis = 500;
    private static long xbowStartedAtNanos = 0, dtapStartedAtNanos = 0;
    private static String lastResultText = "";
    private static long lastResultUntilNanos = 0;
    private static Path configPath;

    private static KeyBinding hudKey, modKey, xbowKey, dtapKey, settingsKey;

    @Override
    public void onInitializeClient() {
        configPath = MinecraftClient.getInstance().runDirectory.toPath().resolve("config/pvp-frame-counter.properties");
        loadStats();

        hudKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.pvpframes.toggle_hud", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_H, KeyBinding.Category.MISC));
        modKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.pvpframes.toggle_mod", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_J, KeyBinding.Category.MISC));
        xbowKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.pvpframes.toggle_xbow", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_K, KeyBinding.Category.MISC));
        dtapKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.pvpframes.toggle_dtap", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_L, KeyBinding.Category.MISC));
        settingsKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.pvpframes.open_settings", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_O, KeyBinding.Category.MISC));

        HudRenderCallback.EVENT.register((context, tickCounter) -> {
            renderedFrames++;
            if (enabled && hudVisible) renderHud(context);
        });

        UseBlockCallback.EVENT.register((player, world, hand, hitResult) -> {
            if (enabled && xbowEnabled && !world.isClient() && false) return ActionResult.PASS;
            if (enabled && xbowEnabled && world.isClient() && player == MinecraftClient.getInstance().player
                    && player.getStackInHand(hand).getItem() instanceof BlockItem blockItem && blockItem.getBlock() instanceof AbstractRailBlock) {
                xbowRunning = true;
                xbowStart = (int) renderedFrames;
                xbowStartedAtNanos = System.nanoTime();
                arrowsBeforeShot = countArrows(player);
            }
            return ActionResult.PASS;
        });

        AttackEntityCallback.EVENT.register((player, world, hand, entity, hitResult) -> {
            if (!enabled || !world.isClient() || player != MinecraftClient.getInstance().player) return ActionResult.PASS;
            if (entity instanceof EndCrystalEntity) {
                if (dtapEnabled && dtapRunning) {
                    crystalsHit++;
                    if (crystalsHit >= crystalsRequired) {
                        finishDtap((int) renderedFrames - dtapStart);
                    }
                }
            } else if (dtapEnabled) {
                dtapRunning = true;
                dtapStart = (int) renderedFrames;
                dtapStartedAtNanos = System.nanoTime();
                crystalsHit = 0;
            }
            return ActionResult.PASS;
        });

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (hudKey.wasPressed()) { hudVisible = !hudVisible; saveStats(); }
            while (modKey.wasPressed()) { enabled = !enabled; xbowRunning = false; dtapRunning = false; saveStats(); }
            while (xbowKey.wasPressed()) { xbowEnabled = !xbowEnabled; xbowRunning = false; saveStats(); }
            while (dtapKey.wasPressed()) { dtapEnabled = !dtapEnabled; dtapRunning = false; saveStats(); }
            while (settingsKey.wasPressed()) client.setScreen(new PvpFrameSettingsScreen(client.currentScreen));

            if (client.player == null) return;
            long now = System.nanoTime();
            if (!enabled || !xbowEnabled) {
                xbowRunning = false;
            } else if (xbowRunning && now - xbowStartedAtNanos >= xbowTimeLimitMillis * 1_000_000L) {
                xbowRunning = false; // Timed-out attempts are not recorded.
            } else if (xbowRunning && arrowsBeforeShot >= 0 && countArrows(client.player) < arrowsBeforeShot) {
                finishXbow((int) renderedFrames - xbowStart);
            }
            if (!enabled || !dtapEnabled) {
                dtapRunning = false;
            } else if (dtapRunning && now - dtapStartedAtNanos >= dtapTimeLimitMillis * 1_000_000L) {
                dtapRunning = false; // Timed-out attempts are not recorded.
            }
        });
    }

    private static int countArrows(net.minecraft.entity.player.PlayerEntity player) {
        int count = 0;
        for (int i = 0; i < player.getInventory().size(); i++) {
            ItemStack stack = player.getInventory().getStack(i);
            if (stack.isOf(Items.ARROW) || stack.isOf(Items.SPECTRAL_ARROW) || stack.isOf(Items.TIPPED_ARROW)) {
                count += stack.getCount();
            }
        }
        return count;
    }

    private static void finishXbow(int frames) {
        xbowRunning = false;
        if (frames <= 0) return;
        xbowAttempts++;
        xbowTotal += frames;
        xbowBest = Math.min(xbowBest, frames);
        lastResultText = "Crossbow completed: " + frames + " frames";
        lastResultUntilNanos = System.nanoTime() + 3_000_000_000L;
        saveStats();
    }

    private static void finishDtap(int frames) {
        dtapRunning = false;
        if (frames <= 0) return;
        dtapAttempts++;
        dtapTotal += frames;
        dtapBest = Math.min(dtapBest, frames);
        lastResultText = "Crystal D-tap completed: " + frames + " frames";
        lastResultUntilNanos = System.nanoTime() + 3_000_000_000L;
        saveStats();
    }

    private static void renderHud(DrawContext context) {
        MinecraftClient client = MinecraftClient.getInstance();
        var renderer = client.textRenderer;
        String line;
        if (!enabled) line = "PvP Frames: OFF";
        else if (xbowRunning) line = "Xbow: " + ((int) renderedFrames - xbowStart) + " frames";
        else if (dtapRunning) line = "Crystal D-tap: " + ((int) renderedFrames - dtapStart) + " frames (" + crystalsHit + "/" + crystalsRequired + ")";
        else if (System.nanoTime() < lastResultUntilNanos) line = lastResultText;
        else line = "PvP Frames | Xbow PB " + best(xbowBest) + "f | D-tap PB " + best(dtapBest) + "f";
        int boxWidth = renderer.getWidth(line) + 16;
        int x = (client.getWindow().getScaledWidth() - boxWidth) / 2;
        int y = 8;
        context.fill(x, y, x + boxWidth, y + 25, 0xC9000000);
        context.drawText(renderer, Text.literal(line), x + 8, y + 8, 0xFFFFFFFF, true);
    }

    static String xbowAverageText() { return xbowAttempts == 0 ? "--" : average(xbowTotal, xbowAttempts) + "f"; }
    static String dtapAverageText() { return dtapAttempts == 0 ? "--" : average(dtapTotal, dtapAttempts) + "f"; }
    static String xbowBestText() { return best(xbowBest) + "f"; }
    static String dtapBestText() { return best(dtapBest) + "f"; }

    private static int average(int total, int attempts) { return attempts == 0 ? 0 : total / attempts; }
    private static String best(int best) { return best == Integer.MAX_VALUE ? "--" : Integer.toString(best); }

    private static void loadStats() {
        Properties p = new Properties();
        try {
            if (Files.exists(configPath)) {
                try (var in = Files.newInputStream(configPath)) { p.load(in); }
            }
            xbowAttempts = Integer.parseInt(p.getProperty("xbowAttempts", "0"));
            xbowTotal = Integer.parseInt(p.getProperty("xbowTotal", "0"));
            xbowBest = Integer.parseInt(p.getProperty("xbowBest", "-1"));
            if (xbowBest < 0) xbowBest = Integer.MAX_VALUE;
            dtapAttempts = Integer.parseInt(p.getProperty("dtapAttempts", "0"));
            dtapTotal = Integer.parseInt(p.getProperty("dtapTotal", "0"));
            dtapBest = Integer.parseInt(p.getProperty("dtapBest", "-1"));
            if (dtapBest < 0) dtapBest = Integer.MAX_VALUE;
            xbowTarget = Integer.parseInt(p.getProperty("xbowTarget", "20"));
            dtapTarget = Integer.parseInt(p.getProperty("dtapTarget", "30"));
            xbowTimeLimitMillis = Integer.parseInt(p.getProperty("xbowTimeLimitMillis", "500"));
            dtapTimeLimitMillis = Integer.parseInt(p.getProperty("dtapTimeLimitMillis", "500"));
            crystalsRequired = Integer.parseInt(p.getProperty("crystalsRequired", "2"));
        } catch (Exception ignored) { }
    }

    static void saveStats() {
        Properties p = new Properties();
        p.setProperty("xbowAttempts", Integer.toString(xbowAttempts));
        p.setProperty("xbowTotal", Integer.toString(xbowTotal));
        p.setProperty("xbowBest", Integer.toString(xbowBest == Integer.MAX_VALUE ? -1 : xbowBest));
        p.setProperty("dtapAttempts", Integer.toString(dtapAttempts));
        p.setProperty("dtapTotal", Integer.toString(dtapTotal));
        p.setProperty("dtapBest", Integer.toString(dtapBest == Integer.MAX_VALUE ? -1 : dtapBest));
        p.setProperty("xbowTarget", Integer.toString(xbowTarget));
        p.setProperty("dtapTarget", Integer.toString(dtapTarget));
        p.setProperty("xbowTimeLimitMillis", Integer.toString(xbowTimeLimitMillis));
        p.setProperty("dtapTimeLimitMillis", Integer.toString(dtapTimeLimitMillis));
        p.setProperty("crystalsRequired", Integer.toString(crystalsRequired));
        try {
            Files.createDirectories(configPath.getParent());
            try (var out = Files.newOutputStream(configPath)) { p.store(out, "PvP Frame Counter settings and statistics"); }
        } catch (IOException ignored) { }
    }
}
