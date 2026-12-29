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
    private static boolean enabled = true;
    private static boolean hudVisible = true;
    private static boolean xbowEnabled = true;
    private static boolean dtapEnabled = true;
    private static boolean xbowRunning = false;
    private static boolean dtapRunning = false;
    private static int xbowStart = 0;
    private static int dtapStart = 0;
    private static int crystalsHit = 0;
    private static int crystalsRequired = 2;
    private static int arrowsBeforeShot = -1;
    private static int xbowAttempts = 0, xbowTotal = 0, xbowBest = Integer.MAX_VALUE;
    private static int dtapAttempts = 0, dtapTotal = 0, dtapBest = Integer.MAX_VALUE;
    private static int xbowTarget = 20, dtapTarget = 30; // Example targets; editable in config file.
    private static Path configPath;

    private static KeyBinding hudKey, modKey, xbowKey, dtapKey;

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
                crystalsHit = 0;
            }
            return ActionResult.PASS;
        });

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (hudKey.wasPressed()) hudVisible = !hudVisible;
            while (modKey.wasPressed()) enabled = !enabled;
            while (xbowKey.wasPressed()) xbowEnabled = !xbowEnabled;
            while (dtapKey.wasPressed()) dtapEnabled = !dtapEnabled;

            if (client.player == null) return;
            if (!enabled || !xbowEnabled) {
                xbowRunning = false;
                return;
            }
            if (xbowRunning && arrowsBeforeShot >= 0 && countArrows(client.player) < arrowsBeforeShot) {
                finishXbow((int) renderedFrames - xbowStart);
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
        saveStats();
    }

    private static void finishDtap(int frames) {
        dtapRunning = false;
        if (frames <= 0) return;
        dtapAttempts++;
        dtapTotal += frames;
        dtapBest = Math.min(dtapBest, frames);
        saveStats();
    }

    private static void renderHud(DrawContext context) {
        MinecraftClient client = MinecraftClient.getInstance();
        var renderer = client.textRenderer;
        String[] lines = {
                "PvP Frame Counter",
                "Xbows: " + (xbowEnabled ? "ON" : "OFF") + " | avg " + average(xbowTotal, xbowAttempts)
                        + "f | PB " + best(xbowBest) + "f | target " + xbowTarget + "f",
                "Crystal D-tap: " + (dtapEnabled ? "ON" : "OFF") + " | avg " + average(dtapTotal, dtapAttempts)
                        + "f | PB " + best(dtapBest) + "f | target " + dtapTarget + "f",
                "D-tap crystals: " + crystalsRequired + " | hit " + crystalsHit,
                "H HUD | J mod | K xbows | L D-tap",
                xbowRunning ? "Recording xbow..." : dtapRunning ? "Recording D-tap..." : "Ready"
        };

        int widest = 0;
        for (String line : lines) widest = Math.max(widest, renderer.getWidth(line));
        int boxWidth = widest + 16;
        int boxHeight = lines.length * 13 + 12;
        int x = (client.getWindow().getScaledWidth() - boxWidth) / 2;
        int y = 8;

        context.fill(x, y, x + boxWidth, y + boxHeight, 0xC9000000);
        int textY = y + 6;
        for (int i = 0; i < lines.length; i++) {
            int color = i == 0 ? 0xFF55FFFF : i == lines.length - 1 ? 0xFF55FF55 : i == 3 || i == 4 ? 0xFFAAAAAA : 0xFFFFFFFF;
            context.drawText(renderer, Text.literal(lines[i]), x + 8, textY, color, true);
            textY += 13;
        }
    }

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
            crystalsRequired = Integer.parseInt(p.getProperty("crystalsRequired", "2"));
        } catch (Exception ignored) { }
    }

    private static void saveStats() {
        Properties p = new Properties();
        p.setProperty("xbowAttempts", Integer.toString(xbowAttempts));
        p.setProperty("xbowTotal", Integer.toString(xbowTotal));
        p.setProperty("xbowBest", Integer.toString(xbowBest == Integer.MAX_VALUE ? -1 : xbowBest));
        p.setProperty("dtapAttempts", Integer.toString(dtapAttempts));
        p.setProperty("dtapTotal", Integer.toString(dtapTotal));
        p.setProperty("dtapBest", Integer.toString(dtapBest == Integer.MAX_VALUE ? -1 : dtapBest));
        p.setProperty("xbowTarget", Integer.toString(xbowTarget));
        p.setProperty("dtapTarget", Integer.toString(dtapTarget));
        p.setProperty("crystalsRequired", Integer.toString(crystalsRequired));
        try {
            Files.createDirectories(configPath.getParent());
            try (var out = Files.newOutputStream(configPath)) { p.store(out, "PvP Frame Counter settings and statistics"); }
        } catch (IOException ignored) { }
    }
}
