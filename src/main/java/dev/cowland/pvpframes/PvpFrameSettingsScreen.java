package dev.cowland.pvpframes;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

public class PvpFrameSettingsScreen extends Screen {
    private final Screen parent;

    public PvpFrameSettingsScreen(Screen parent) {
        super(Text.literal("PvP Frame Counter Settings"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int gap = 8;
        int buttonWidth = Math.min(190, (this.width - 40 - gap) / 2);
        int left = (this.width - (buttonWidth * 2 + gap)) / 2;
        int right = left + buttonWidth + gap;
        int y = 48;
        int h = 20;
        addSetting(left, y, buttonWidth, h, "Mod: " + (PvpFrameCounterClient.enabled ? "ON" : "OFF"),
                () -> PvpFrameCounterClient.enabled = !PvpFrameCounterClient.enabled);
        addSetting(right, y, buttonWidth, h, "HUD: " + (PvpFrameCounterClient.hudVisible ? "ON" : "OFF"),
                () -> PvpFrameCounterClient.hudVisible = !PvpFrameCounterClient.hudVisible);

        y += 27;
        addSetting(left, y, buttonWidth, h, "Crossbow: " + (PvpFrameCounterClient.xbowEnabled ? "ON" : "OFF"),
                () -> PvpFrameCounterClient.xbowEnabled = !PvpFrameCounterClient.xbowEnabled);
        addSetting(right, y, buttonWidth, h, "Crystal D-tap: " + (PvpFrameCounterClient.dtapEnabled ? "ON" : "OFF"),
                () -> PvpFrameCounterClient.dtapEnabled = !PvpFrameCounterClient.dtapEnabled);

        y += 32;
        addSetting(left, y, buttonWidth, h, "Xbow target: " + PvpFrameCounterClient.xbowTarget + "f  -", () -> PvpFrameCounterClient.xbowTarget = Math.max(1, PvpFrameCounterClient.xbowTarget - 1));
        addSetting(right, y, buttonWidth, h, "Xbow target: " + PvpFrameCounterClient.xbowTarget + "f  +", () -> PvpFrameCounterClient.xbowTarget = Math.min(240, PvpFrameCounterClient.xbowTarget + 1));

        y += 27;
        addSetting(left, y, buttonWidth, h, "D-tap target: " + PvpFrameCounterClient.dtapTarget + "f  -", () -> PvpFrameCounterClient.dtapTarget = Math.max(1, PvpFrameCounterClient.dtapTarget - 1));
        addSetting(right, y, buttonWidth, h, "D-tap target: " + PvpFrameCounterClient.dtapTarget + "f  +", () -> PvpFrameCounterClient.dtapTarget = Math.min(240, PvpFrameCounterClient.dtapTarget + 1));

        y += 27;
        addSetting(left, y, buttonWidth, h, "Crystals required: " + PvpFrameCounterClient.crystalsRequired + "  -", () -> PvpFrameCounterClient.crystalsRequired = Math.max(1, PvpFrameCounterClient.crystalsRequired - 1));
        addSetting(right, y, buttonWidth, h, "Crystals required: " + PvpFrameCounterClient.crystalsRequired + "  +", () -> PvpFrameCounterClient.crystalsRequired = Math.min(10, PvpFrameCounterClient.crystalsRequired + 1));

        y += 27;
        addSetting(left, y, buttonWidth, h, "Xbow limit: " + formatLimit(PvpFrameCounterClient.xbowTimeLimitMillis) + "s  -", () -> PvpFrameCounterClient.xbowTimeLimitMillis = Math.max(500, PvpFrameCounterClient.xbowTimeLimitMillis - 10));
        addSetting(right, y, buttonWidth, h, "Xbow limit: " + formatLimit(PvpFrameCounterClient.xbowTimeLimitMillis) + "s  +", () -> PvpFrameCounterClient.xbowTimeLimitMillis = Math.min(750, PvpFrameCounterClient.xbowTimeLimitMillis + 10));

        y += 27;
        addSetting(left, y, buttonWidth, h, "D-tap limit: " + formatLimit(PvpFrameCounterClient.dtapTimeLimitMillis) + "s  -", () -> PvpFrameCounterClient.dtapTimeLimitMillis = Math.max(500, PvpFrameCounterClient.dtapTimeLimitMillis - 10));
        addSetting(right, y, buttonWidth, h, "D-tap limit: " + formatLimit(PvpFrameCounterClient.dtapTimeLimitMillis) + "s  +", () -> PvpFrameCounterClient.dtapTimeLimitMillis = Math.min(750, PvpFrameCounterClient.dtapTimeLimitMillis + 10));

        addDrawableChild(ButtonWidget.builder(Text.literal("Done"), b -> {
            PvpFrameCounterClient.saveStats();
            this.close();
        }).dimensions(this.width / 2 - 75, this.height - 30, 150, 20).build());
    }

    private static String formatLimit(int millis) { return String.format(java.util.Locale.ROOT, "%.2f", millis / 1000.0); }

    private void addSetting(int x, int y, int width, int height, String label, Runnable action) {
        addDrawableChild(ButtonWidget.builder(Text.literal(label), button -> {
            action.run();
            PvpFrameCounterClient.saveStats();
            MinecraftClient.getInstance().setScreen(new PvpFrameSettingsScreen(parent));
        }).dimensions(x, y, width, height).build());
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        this.renderBackground(context, mouseX, mouseY, delta);
        super.render(context, mouseX, mouseY, delta);
        context.drawCenteredTextWithShadow(this.textRenderer, this.title, this.width / 2, 18, 0xFFFFFFFF);
        context.drawCenteredTextWithShadow(this.textRenderer,
                Text.literal("Time limits: 0.50–0.75 seconds (10ms steps). Timed-out attempts are ignored."),
                this.width / 2, 34, 0xFFAAAAAA);
        context.drawCenteredTextWithShadow(this.textRenderer,
                Text.literal("Crossbow average: " + PvpFrameCounterClient.xbowAverageText()
                        + "   Personal best: " + PvpFrameCounterClient.xbowBestText()),
                this.width / 2, this.height - 68, 0xFFFFFFFF);
        context.drawCenteredTextWithShadow(this.textRenderer,
                Text.literal("D-tap average: " + PvpFrameCounterClient.dtapAverageText()
                        + "   Personal best: " + PvpFrameCounterClient.dtapBestText()),
                this.width / 2, this.height - 55, 0xFFFFFFFF);
        context.drawCenteredTextWithShadow(this.textRenderer,
                Text.literal("Overload average: " + PvpFrameCounterClient.overloadAverageText()
                        + "   Personal best: " + PvpFrameCounterClient.overloadBestText()),
                this.width / 2, this.height - 82, 0xFFFFAA55);
        context.drawCenteredTextWithShadow(this.textRenderer,
                Text.literal("Keys: O settings | H HUD | J mod | K crossbow | L D-tap"),
                this.width / 2, this.height - 43, 0xFFAAAAAA);
    }

    @Override
    public void close() {
        PvpFrameCounterClient.saveStats();
        this.client.setScreen(parent);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
