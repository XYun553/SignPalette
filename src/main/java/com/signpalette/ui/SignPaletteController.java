package com.signpalette.ui;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import com.signpalette.config.SignPaletteConfig;
import com.signpalette.logic.ColorUtils;
import com.signpalette.logic.FormatCodeEngine;
import com.signpalette.ui.render.ColorWheelTextures;
import com.signpalette.ui.render.GlassRenderer;
import com.signpalette.ui.widget.HexInputWidget;
import com.signpalette.ui.widget.HueSliderWidget;
import com.signpalette.ui.widget.LivePreviewBar;
import com.signpalette.ui.widget.PresetColorGrid;
import com.signpalette.ui.widget.StylePanelWidget;
import com.signpalette.ui.widget.SvColorBoxWidget;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;

/**
 * Coordinates the left color palette panel, right Chinese style panel, top live rich-text preview bar,
 * drag-capture state, keyboard focus handoff, and cached GPU texture lifecycle for a sign edit screen.
 */
public final class SignPaletteController implements AutoCloseable {

    /**
     * Narrow abstraction decoupling UI logic from the {@code AbstractSignEditScreen} Mixin.
     * Methods are prefixed with {@code signpalette$} so the mixin can safely implement this interface
     * directly without colliding with vanilla or other mods' methods or generating inner classes.
     */
    public interface SignScreenBridge {
        String[] signpalette$getMessages();

        int signpalette$getActiveLine();

        int signpalette$getCursorPos();

        int signpalette$getSelectionPos();

        boolean signpalette$canAcceptLine(String candidate);

        void signpalette$applyLineEdit(String newText, int newCursorPos);

        void signpalette$clearScreenFocus();

        boolean signpalette$isHangingSign();
    }

    private enum DragTarget {
        NONE,
        SV_BOX,
        HUE_SLIDER,
        HEX_SELECT
    }

    private final Minecraft minecraft;
    private final SignPaletteConfig config;
    private final SignScreenBridge bridge;

    private final SvColorBoxWidget svBoxWidget = new SvColorBoxWidget();
    private final HueSliderWidget hueSliderWidget = new HueSliderWidget();
    private final HexInputWidget hexInputWidget = new HexInputWidget();
    private final PresetColorGrid presetColorGrid = new PresetColorGrid();
    private final StylePanelWidget stylePanelWidget = new StylePanelWidget();
    private final LivePreviewBar livePreviewBar = new LivePreviewBar();

    private GlassRenderer glassRenderer;
    private ColorWheelTextures wheelTextures;

    private int screenWidth;
    private int screenHeight;
    private PaletteLayout layout;

    private float hue;
    private float saturation;
    private float value;
    private int currentRgb;
    private String currentHexLower;

    private DragTarget activeDragTarget = DragTarget.NONE;
    private String dragStartHex;
    private boolean dragChangedColor;

    private long lastFrameNanos;
    private float pillHoverAnim;
    private float pillPressAnim;
    private boolean pillPressed;

    public SignPaletteController(Minecraft minecraft, SignPaletteConfig config, SignScreenBridge bridge) {
        this.minecraft = minecraft;
        this.config = config;
        this.bridge = bridge;
        setColorFromHex(config.getInitialHex(), true);
    }

    /**
     * Updates cached screen geometry (invoked from {@code init} and window resize rebuilds).
     * Reuses existing dynamic textures and preserves current picker state across resizes.
     */
    public void updateLayout(int width, int height) {
        this.screenWidth = width;
        this.screenHeight = height;
        this.layout = PaletteLayout.compute(width, height, bridge.signpalette$isHangingSign(), config.isPanelCollapsed());
        ensureRenderResources();
    }

    public void render(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        if (layout == null) {
            return;
        }
        ensureRenderResources();

        long now = System.nanoTime();
        float dt = lastFrameNanos == 0L ? 0.0f : (float) ((now - lastFrameNanos) / 1_000_000_000.0);
        lastFrameNanos = now;

        Font font = minecraft.font;
        String[] messages = bridge.signpalette$getMessages();
        int activeLine = bridge.signpalette$getActiveLine();
        String currentLine = (activeLine >= 0 && activeLine < messages.length && messages[activeLine] != null)
                ? messages[activeLine]
                : "";

        if (config.isLivePreviewBar()) {
            livePreviewBar.render(graphics, font, glassRenderer, layout.previewBar(), messages, activeLine, mouseX, mouseY);
        }

        if (layout.panelsVisible()) {
            renderLeftPanel(graphics, font, mouseX, mouseY, dt);
            renderRightPanel(graphics, font, currentLine, bridge.signpalette$getCursorPos(), mouseX, mouseY, dt);
        } else {
            renderTogglePill(graphics, font, mouseX, mouseY, dt);
        }
    }

    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (layout == null) {
            return false;
        }
        double mx = event.x();
        double my = event.y();

        if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) {
            releaseHexFocusIfOutside(mx, my);
            return false;
        }

        if (!layout.panelsVisible()) {
            hexInputWidget.setFocused(false, config.isUppercaseHex());
            if (layout.togglePill().contains(mx, my)) {
                pillPressed = true;
                bridge.signpalette$clearScreenFocus();
                if (layout.canFitPanels()) {
                    config.setPanelCollapsed(false);
                    config.save();
                    updateLayout(screenWidth, screenHeight);
                    playUiClick(1.08f);
                }
                return true;
            }
            return false;
        }

        // 2D SV color box drag capture
        if (layout.svBox().contains(mx, my)) {
            hexInputWidget.setFocused(false, config.isUppercaseHex());
            bridge.signpalette$clearScreenFocus();
            activeDragTarget = DragTarget.SV_BOX;
            dragStartHex = currentHexLower;
            dragChangedColor = false;
            updateSvFromMouse(mx, my);
            return true;
        }

        // Hue slider drag capture
        if (hueSliderWidget.hitTest(layout.hueSlider(), mx, my)) {
            hexInputWidget.setFocused(false, config.isUppercaseHex());
            bridge.signpalette$clearScreenFocus();
            activeDragTarget = DragTarget.HUE_SLIDER;
            dragStartHex = currentHexLower;
            dragChangedColor = false;
            updateHueFromMouse(mx);
            return true;
        }

        // Color preview swatch / Hex input / Insert button row
        if (hexInputWidget.mouseClicked(
                minecraft.font,
                layout.colorPreview(),
                layout.hexInput(),
                layout.insertButton(),
                mx,
                my,
                doubleClick,
                config.isUppercaseHex(),
                this::handleInsertCurrentColor
        )) {
            bridge.signpalette$clearScreenFocus();
            if (hexInputWidget.isSelectingWithMouse()) {
                activeDragTarget = DragTarget.HEX_SELECT;
            }
            return true;
        }

        // 4x4 Preset grid & 8-slot recent row
        if (presetColorGrid.mouseClicked(layout, config.getRecentColors(), mx, my, this::handlePresetColorClicked)) {
            hexInputWidget.setFocused(false, config.isUppercaseHex());
            bridge.signpalette$clearScreenFocus();
            return true;
        }

        // Right style & shortcut panel
        if (stylePanelWidget.mouseClicked(
                layout,
                mx,
                my,
                this::handleStyleClicked,
                this::handleClearLineClicked,
                this::handleCollapseClicked
        )) {
            hexInputWidget.setFocused(false, config.isUppercaseHex());
            bridge.signpalette$clearScreenFocus();
            return true;
        }

        // Consume clicks on empty frosted glass areas inside either panel
        if (layout.leftPanel().contains(mx, my) || layout.rightPanel().contains(mx, my)) {
            hexInputWidget.setFocused(false, config.isUppercaseHex());
            bridge.signpalette$clearScreenFocus();
            return true;
        }

        // Outside panels: unfocus Hex input and pass through to vanilla AbstractSignEditScreen
        hexInputWidget.setFocused(false, config.isUppercaseHex());
        return false;
    }

    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (layout == null || activeDragTarget == DragTarget.NONE) {
            return false;
        }
        return switch (activeDragTarget) {
            case SV_BOX -> {
                updateSvFromMouse(event.x(), event.y());
                yield true;
            }
            case HUE_SLIDER -> {
                updateHueFromMouse(event.x());
                yield true;
            }
            case HEX_SELECT -> {
                hexInputWidget.mouseDragged(minecraft.font, layout.hexInput(), event.x());
                yield true;
            }
            case NONE -> false;
        };
    }

    public boolean mouseReleased(MouseButtonEvent event) {
        hexInputWidget.mouseReleased();
        presetColorGrid.mouseReleased();
        stylePanelWidget.mouseReleased();
        pillPressed = false;

        if (activeDragTarget != DragTarget.NONE) {
            DragTarget finished = activeDragTarget;
            activeDragTarget = DragTarget.NONE;
            if ((finished == DragTarget.SV_BOX || finished == DragTarget.HUE_SLIDER)
                    && dragChangedColor
                    && !currentHexLower.equals(dragStartHex)) {
                if (config.recordRecentColor(currentHexLower)) {
                    config.save();
                }
            }
            dragChangedColor = false;
            bridge.signpalette$clearScreenFocus();
            return true;
        }
        return false;
    }

    public boolean keyPressed(KeyEvent event) {
        if (!hexInputWidget.isFocused()) {
            return false;
        }
        return hexInputWidget.keyPressed(
                minecraft,
                event,
                config.isUppercaseHex(),
                rgb -> {
                    setColorFromRgb(rgb, false);
                    applyLiveDragColorIfPresent();
                },
                this::handleInsertCurrentColor
        );
    }

    public boolean charTyped(CharacterEvent event) {
        if (!hexInputWidget.isFocused()) {
            return false;
        }
        return hexInputWidget.charTyped(
                event,
                config.isUppercaseHex(),
                rgb -> {
                    setColorFromRgb(rgb, false);
                    applyLiveDragColorIfPresent();
                }
        );
    }

    public boolean isHexInputFocused() {
        return hexInputWidget.isFocused();
    }

    @Override
    public void close() {
        activeDragTarget = DragTarget.NONE;
        if (wheelTextures != null) {
            wheelTextures.close();
            wheelTextures = null;
        }
        if (glassRenderer != null) {
            glassRenderer.close();
            glassRenderer = null;
        }
    }

    private void ensureRenderResources() {
        if (glassRenderer == null) {
            glassRenderer = new GlassRenderer(minecraft.getTextureManager());
        }
        if (wheelTextures == null) {
            wheelTextures = new ColorWheelTextures(minecraft.getTextureManager());
        }
    }

    private void renderLeftPanel(GuiGraphicsExtractor graphics, Font font, int mouseX, int mouseY, float dt) {
        PaletteLayout.Rect panel = layout.leftPanel();
        glassRenderer.drawGlassPanel(graphics, GlassRenderer.PanelSlot.LEFT_PANEL, panel, GlassRenderer.RADIUS_PANEL);

        graphics.centeredText(
                font,
                Component.translatable("signpalette.panel.palette"),
                panel.centerX(),
                layout.leftTitleY(),
                0xCCFFFFFF
        );

        svBoxWidget.render(
                graphics,
                glassRenderer,
                wheelTextures,
                layout.svBox(),
                hue,
                saturation,
                value,
                currentRgb,
                mouseX,
                mouseY,
                activeDragTarget == DragTarget.SV_BOX,
                dt
        );

        hueSliderWidget.render(
                graphics,
                glassRenderer,
                wheelTextures,
                layout.hueSlider(),
                mouseX,
                mouseY,
                activeDragTarget == DragTarget.HUE_SLIDER,
                dt
        );

        hexInputWidget.render(
                graphics,
                font,
                glassRenderer,
                layout.colorPreview(),
                layout.hexInput(),
                layout.insertButton(),
                currentRgb,
                config.isUppercaseHex(),
                mouseX,
                mouseY,
                dt
        );

        presetColorGrid.render(
                graphics,
                font,
                glassRenderer,
                layout,
                config.getRecentColors(),
                currentHexLower,
                config.isUppercaseHex(),
                mouseX,
                mouseY,
                dt
        );
    }

    private void renderRightPanel(
            GuiGraphicsExtractor graphics,
            Font font,
            String currentLine,
            int cursorPos,
            int mouseX,
            int mouseY,
            float dt
    ) {
        glassRenderer.drawGlassPanel(graphics, GlassRenderer.PanelSlot.RIGHT_PANEL, layout.rightPanel(), GlassRenderer.RADIUS_PANEL);
        stylePanelWidget.render(graphics, font, glassRenderer, layout, currentLine, cursorPos, mouseX, mouseY, dt);
    }

    private void renderTogglePill(GuiGraphicsExtractor graphics, Font font, int mouseX, int mouseY, float dt) {
        PaletteLayout.Rect pill = layout.togglePill();
        boolean hovered = pill.contains(mouseX, mouseY);
        boolean canExpand = layout.canFitPanels();

        if (hovered) {
            graphics.requestCursor(canExpand ? CursorTypes.POINTING_HAND : CursorTypes.NOT_ALLOWED);
        }

        pillHoverAnim = GlassRenderer.approach(pillHoverAnim, (hovered && canExpand) ? 1.0f : 0.0f, dt, 0.042f);
        pillPressAnim = GlassRenderer.approach(pillPressAnim, pillPressed ? 1.0f : 0.0f, dt, 0.03f);

        int fill = ColorUtils.lerpArgb(0xB8181B22, 0xD2242934, pillHoverAnim);
        fill = ColorUtils.lerpArgb(fill, 0xB8101216, pillPressAnim);
        int border = ColorUtils.lerpArgb(canExpand ? 0x42FFFFFF : 0x22FFFFFF, 0x99FFFFFF, pillHoverAnim);
        glassRenderer.drawRoundedCard(graphics, pill, GlassRenderer.RADIUS_PILL, fill, border);

        // Tiny subtle color indicator dot matching the active color
        if (pill.width() >= 66) {
            int dotX = pill.x() + 7;
            int dotY = pill.centerY() - 2;
            glassRenderer.drawRoundedFill(graphics, dotX, dotY, 4, 4, 2, ColorUtils.withAlpha(currentRgb, 0xFF));
        }

        int labelCenterX = pill.width() >= 66 ? pill.centerX() + 3 : pill.centerX();
        int textY = pill.y() + (pill.height() - font.lineHeight) / 2 + 1;
        graphics.centeredText(
                font,
                Component.translatable("signpalette.button.show_panel"),
                labelCenterX,
                textY,
                canExpand ? 0xF0FFFFFF : 0x7AFFFFFF
        );

        if (hovered) {
            Component tip = Component.translatable(
                    canExpand ? "signpalette.tooltip.show_panel" : "signpalette.tooltip.window_too_narrow"
            );
            graphics.setTooltipForNextFrame(font, tip, mouseX, mouseY);
        }
    }

    private void updateSvFromMouse(double mx, double my) {
        float[] sv = SvColorBoxWidget.sampleFromMouse(layout.svBox(), mx, my);
        this.saturation = sv[0];
        this.value = sv[1];
        recomputeRgbFromHsv();
        applyLiveDragColorIfPresent();
    }

    private void updateHueFromMouse(double mx) {
        this.hue = hueSliderWidget.updateFromMouse(layout.hueSlider(), mx);
        recomputeRgbFromHsv();
        applyLiveDragColorIfPresent();
    }

    private void recomputeRgbFromHsv() {
        int nextRgb = ColorUtils.hsvToRgb(hue, saturation, value);
        if (nextRgb != this.currentRgb) {
            this.currentRgb = nextRgb;
            this.currentHexLower = ColorUtils.rgbToHex(nextRgb, false);
            this.dragChangedColor = true;
            hexInputWidget.syncFromRgb(nextRgb, config.isUppercaseHex());
        }
    }

    private void setColorFromHex(String hex, boolean syncHexWidget) {
        int rgb = ColorUtils.normalizeHex(hex)
                .map(ColorUtils::hexToRgb)
                .orElseGet(() -> ColorUtils.hexToRgb(SignPaletteConfig.DEFAULT_PRIMARY_HEX));
        setColorFromRgb(rgb, syncHexWidget);
    }

    private void setColorFromRgb(int rgb, boolean syncHexWidget) {
        ColorUtils.HsvColor hsv = ColorUtils.rgbToHsv(rgb, this.hue);
        this.hue = hsv.h();
        this.saturation = hsv.s();
        this.value = hsv.v();
        this.currentRgb = rgb & 0x00FFFFFF;
        this.currentHexLower = ColorUtils.rgbToHex(this.currentRgb, false);
        hueSliderWidget.syncFromHue(this.hue);
        if (syncHexWidget) {
            hexInputWidget.syncFromRgb(this.currentRgb, config.isUppercaseHex());
        }
    }

    private void applyLiveDragColorIfPresent() {
        if (!config.isDragUpdatesExistingColor()) {
            return;
        }
        String currentLine = getSafeCurrentLine();
        FormatCodeEngine.InsertResult res = FormatCodeEngine.replaceExistingColorAtCursor(
                currentLine,
                bridge.signpalette$getCursorPos(),
                currentHexLower,
                config.isSmartStyleOrder(),
                config.isUppercaseHex()
        );
        if (res.changed() && bridge.signpalette$canAcceptLine(res.text())) {
            bridge.signpalette$applyLineEdit(res.text(), res.cursorPos());
        }
    }

    private void handleInsertCurrentColor() {
        String currentLine = getSafeCurrentLine();
        FormatCodeEngine.InsertResult res = FormatCodeEngine.applyColor(
                currentLine,
                bridge.signpalette$getCursorPos(),
                bridge.signpalette$getSelectionPos(),
                currentHexLower,
                config.isSmartStyleOrder(),
                config.isUppercaseHex()
        );
        if (res.changed() && bridge.signpalette$canAcceptLine(res.text())) {
            bridge.signpalette$applyLineEdit(res.text(), res.cursorPos());
        }
        if (config.recordRecentColor(currentHexLower)) {
            config.save();
        }
        playUiClick(1.0f);
    }

    private void handlePresetColorClicked(String hexLower) {
        setColorFromHex(hexLower, true);
        handleInsertCurrentColor();
    }

    private void handleStyleClicked(char code) {
        String currentLine = getSafeCurrentLine();
        FormatCodeEngine.InsertResult res = FormatCodeEngine.applyStyle(
                currentLine,
                bridge.signpalette$getCursorPos(),
                bridge.signpalette$getSelectionPos(),
                code
        );
        if (res.changed() && bridge.signpalette$canAcceptLine(res.text())) {
            bridge.signpalette$applyLineEdit(res.text(), res.cursorPos());
            playUiClick(1.04f);
        } else {
            playUiClick(0.85f);
        }
    }

    private void handleClearLineClicked() {
        String currentLine = getSafeCurrentLine();
        FormatCodeEngine.InsertResult res = FormatCodeEngine.clearLineFormatting(currentLine);
        if (res.changed()) {
            bridge.signpalette$applyLineEdit(res.text(), res.cursorPos());
            playUiClick(0.92f);
        }
    }

    private void handleCollapseClicked() {
        config.setPanelCollapsed(true);
        config.save();
        updateLayout(screenWidth, screenHeight);
        playUiClick(0.95f);
    }

    private void releaseHexFocusIfOutside(double mx, double my) {
        if (hexInputWidget.isFocused() && (!layout.panelsVisible() || !layout.hexInput().contains(mx, my))) {
            hexInputWidget.setFocused(false, config.isUppercaseHex());
        }
    }

    private String getSafeCurrentLine() {
        String[] messages = bridge.signpalette$getMessages();
        int idx = bridge.signpalette$getActiveLine();
        if (messages == null || idx < 0 || idx >= messages.length || messages[idx] == null) {
            return "";
        }
        return messages[idx];
    }

    private void playUiClick(float pitch) {
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), pitch, 0.25f));
    }
}
