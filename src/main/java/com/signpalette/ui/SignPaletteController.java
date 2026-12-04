package com.signpalette.ui;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import com.signpalette.config.SignPaletteConfig;
import com.signpalette.logic.ColorUtils;
import com.signpalette.logic.FormatCodeEngine;
import com.signpalette.logic.GradientEngine;
import com.signpalette.ui.render.ColorWheelTextures;
import com.signpalette.ui.render.GlassRenderer;
import com.signpalette.ui.widget.GradientControlsWidget;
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
import net.minecraft.util.Util;

import java.util.Optional;

/**
 * Coordinates the left color/gradient palette panel, right 3-section Chinese style &amp; copy panel,
 * top live rich-text preview bar, lightweight floating toast messages, drag-capture state,
 * keyboard focus handoff, and cached HiDPI GPU texture lifecycle.
 */
public final class SignPaletteController implements AutoCloseable {

    private static final long TOAST_DURATION_MS = 1800L;
    private static final long TOAST_FADE_IN_MS = 140L;
    private static final long TOAST_FADE_OUT_MS = 340L;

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
    private final GradientControlsWidget gradientControlsWidget = new GradientControlsWidget();
    private final HexInputWidget hexInputWidget = new HexInputWidget();
    private final PresetColorGrid presetColorGrid = new PresetColorGrid();
    private final StylePanelWidget stylePanelWidget = new StylePanelWidget();
    private final LivePreviewBar livePreviewBar = new LivePreviewBar();

    private GlassRenderer glassRenderer;
    private ColorWheelTextures wheelTextures;

    private int screenWidth;
    private int screenHeight;
    private PaletteLayout layout;

    // Mode & color state
    private boolean gradientMode;
    private float modeSwitchAnim;
    private float switchHoverAnim;

    private String solidHexLower;
    private String gradStartHexLower;
    private String gradEndHexLower;
    private int gradStartRgb;
    private int gradEndRgb;
    private boolean editingStartSlot = true;

    private float hue;
    private float saturation;
    private float value;
    private int currentRgb;
    private String currentHexLower;

    // Drag lock state
    private DragTarget activeDragTarget = DragTarget.NONE;
    private String dragStartHex;
    private boolean dragChangedColor;

    // Frame timing & toggle pill animation
    private long lastFrameNanos;
    private float pillHoverAnim;
    private float pillPressAnim;
    private boolean pillPressed;

    // Floating lightweight toast state
    private Component toastMessage;
    private long toastStartMs;

    public SignPaletteController(Minecraft minecraft, SignPaletteConfig config, SignScreenBridge bridge) {
        this.minecraft = minecraft;
        this.config = config;
        this.bridge = bridge;
        this.solidHexLower = config.getInitialHex();
        this.gradStartHexLower = config.getGradientStartColor();
        this.gradEndHexLower = config.getGradientEndColor();
        this.gradStartRgb = ColorUtils.hexToRgb(this.gradStartHexLower);
        this.gradEndRgb = ColorUtils.hexToRgb(this.gradEndHexLower);
        syncPickerToHex(this.solidHexLower, true);
    }

    /**
     * Updates cached screen geometry (invoked from {@code init} and window resize rebuilds).
     * Reuses existing dynamic textures and preserves current picker/gradient state across resizes.
     */
    public void updateLayout(int width, int height) {
        this.screenWidth = width;
        this.screenHeight = height;
        this.layout = PaletteLayout.compute(
                width,
                height,
                bridge.signpalette$isHangingSign(),
                config.isPanelCollapsed(),
                this.gradientMode
        );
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

        renderToast(graphics, font);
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

        // Top segmented switch: 单色 | 渐变
        if (layout.modeSwitch().contains(mx, my)) {
            hexInputWidget.setFocused(false, config.isUppercaseHex());
            bridge.signpalette$clearScreenFocus();
            boolean targetGradient = layout.gradientTab().contains(mx, my);
            if (targetGradient != this.gradientMode) {
                setGradientMode(targetGradient);
                playUiClick(targetGradient ? 1.12f : 0.98f);
            }
            return true;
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

        // Gradient mode slot selector & swap button
        if (gradientMode && gradientControlsWidget.mouseClicked(
                layout,
                mx,
                my,
                () -> selectGradientSlot(true),
                () -> selectGradientSlot(false),
                this::swapGradientSlots
        )) {
            hexInputWidget.setFocused(false, config.isUppercaseHex());
            bridge.signpalette$clearScreenFocus();
            return true;
        }

        // Color preview swatch / Hex input / primary action button ("插入" or "应用渐变")
        if (hexInputWidget.mouseClicked(
                minecraft.font,
                layout.colorPreview(),
                layout.hexInput(),
                layout.insertButton(),
                mx,
                my,
                doubleClick,
                config.isUppercaseHex(),
                this::handlePrimaryAction
        )) {
            bridge.signpalette$clearScreenFocus();
            if (hexInputWidget.isSelectingWithMouse()) {
                activeDragTarget = DragTarget.HEX_SELECT;
            }
            return true;
        }

        // 4x4 Preset grid & optional 8-slot recent row
        if (presetColorGrid.mouseClicked(layout, config.getRecentColors(), mx, my, this::handlePresetColorClicked)) {
            hexInputWidget.setFocused(false, config.isUppercaseHex());
            bridge.signpalette$clearScreenFocus();
            return true;
        }

        // Right 3-section panel (文本样式 / 内容复制 / 快捷操作)
        if (stylePanelWidget.mouseClicked(
                layout,
                mx,
                my,
                this::handleStyleClicked,
                this::handleCopyLineClicked,
                this::handleCopyAllClicked,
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
        gradientControlsWidget.mouseReleased();
        presetColorGrid.mouseReleased();
        stylePanelWidget.mouseReleased();
        pillPressed = false;

        if (activeDragTarget != DragTarget.NONE) {
            DragTarget finished = activeDragTarget;
            activeDragTarget = DragTarget.NONE;
            if ((finished == DragTarget.SV_BOX || finished == DragTarget.HUE_SLIDER)
                    && dragChangedColor
                    && !currentHexLower.equals(dragStartHex)) {
                boolean dirty = config.recordRecentColor(currentHexLower);
                if (gradientMode) {
                    config.setGradientStartColor(gradStartHexLower);
                    config.setGradientEndColor(gradEndHexLower);
                    dirty = true;
                }
                if (dirty) {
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
                this::handleHexEdited,
                this::handlePrimaryAction
        );
    }

    public boolean charTyped(CharacterEvent event) {
        if (!hexInputWidget.isFocused()) {
            return false;
        }
        return hexInputWidget.charTyped(event, config.isUppercaseHex(), this::handleHexEdited);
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
        int guiScale = minecraft.getWindow().getGuiScale();
        if (glassRenderer == null) {
            glassRenderer = new GlassRenderer(minecraft.getTextureManager(), guiScale);
        } else {
            glassRenderer.syncScale(guiScale);
        }
        if (wheelTextures == null) {
            wheelTextures = new ColorWheelTextures(minecraft.getTextureManager());
        }
    }

    private void renderLeftPanel(GuiGraphicsExtractor graphics, Font font, int mouseX, int mouseY, float dt) {
        PaletteLayout.Rect panel = layout.leftPanel();
        glassRenderer.drawGlassPanel(graphics, GlassRenderer.PanelSlot.LEFT_PANEL, panel, GlassRenderer.RADIUS_PANEL);

        // Title on the left + frosted glass segmented mode switch (单色 | 渐变) on the right
        graphics.text(
                font,
                Component.translatable("signpalette.panel.palette"),
                layout.leftTitleX(),
                layout.leftTitleY(),
                0xC8FFFFFF,
                false
        );
        renderModeSwitch(graphics, font, mouseX, mouseY, dt);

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

        if (gradientMode) {
            gradientControlsWidget.render(
                    graphics,
                    font,
                    glassRenderer,
                    wheelTextures,
                    layout,
                    gradStartRgb,
                    gradEndRgb,
                    editingStartSlot,
                    config.isUppercaseHex(),
                    mouseX,
                    mouseY,
                    dt
            );
        }

        hexInputWidget.render(
                graphics,
                font,
                glassRenderer,
                layout.colorPreview(),
                layout.hexInput(),
                layout.insertButton(),
                currentRgb,
                gradientMode,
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

    private void renderModeSwitch(GuiGraphicsExtractor graphics, Font font, int mouseX, int mouseY, float dt) {
        PaletteLayout.Rect track = layout.modeSwitch();
        PaletteLayout.Rect solidRect = layout.solidTab();
        PaletteLayout.Rect gradRect = layout.gradientTab();

        boolean hovered = track.contains(mouseX, mouseY);
        if (hovered) {
            graphics.requestCursor(CursorTypes.POINTING_HAND);
        }

        modeSwitchAnim = GlassRenderer.approach(modeSwitchAnim, gradientMode ? 1.0f : 0.0f, dt, 0.04f);
        switchHoverAnim = GlassRenderer.approach(switchHoverAnim, hovered ? 1.0f : 0.0f, dt, 0.042f);

        int trackRadius = Math.min(GlassRenderer.RADIUS_SEGMENT, Math.max(4, track.height() / 2));
        int trackBorder = ColorUtils.lerpArgb(0x22FFFFFF, 0x48FFFFFF, switchHoverAnim);
        glassRenderer.drawRoundedCard(graphics, track, trackRadius, 0x2E06080C, trackBorder);

        // Sliding pure-white translucent glass capsule indicator (no blue/purple tint)
        int inset = 1;
        int thumbW = Math.max(10, solidRect.width() - inset);
        int thumbH = Math.max(6, track.height() - inset * 2);
        float minX = track.x() + inset;
        float maxX = track.right() - inset - thumbW;
        int thumbX = Math.round(minX + (maxX - minX) * modeSwitchAnim);
        int thumbY = track.y() + inset;
        int thumbRadius = Math.max(3, trackRadius - 1);

        glassRenderer.drawRoundedFill(graphics, thumbX, thumbY, thumbW, thumbH, thumbRadius, 0x3AFFFFFF);
        glassRenderer.drawRoundedBorder(graphics, thumbX, thumbY, thumbW, thumbH, thumbRadius, 0xA8FFFFFF);

        int textY = track.y() + (track.height() - font.lineHeight) / 2 + 1;
        int solidColor = ColorUtils.lerpArgb(0xFAFFFFFF, 0x94FFFFFF, modeSwitchAnim);
        int gradColor = ColorUtils.lerpArgb(0x94FFFFFF, 0xFAFFFFFF, modeSwitchAnim);
        graphics.centeredText(font, Component.translatable("signpalette.mode.solid"), solidRect.centerX(), textY, solidColor);
        graphics.centeredText(font, Component.translatable("signpalette.mode.gradient"), gradRect.centerX(), textY, gradColor);

        if (solidRect.contains(mouseX, mouseY)) {
            graphics.setTooltipForNextFrame(font, Component.translatable("signpalette.tooltip.mode_solid"), mouseX, mouseY);
        } else if (gradRect.contains(mouseX, mouseY)) {
            graphics.setTooltipForNextFrame(font, Component.translatable("signpalette.tooltip.mode_gradient"), mouseX, mouseY);
        }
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

        int fill = ColorUtils.lerpArgb(0xB415181F, 0xCC222732, pillHoverAnim);
        fill = ColorUtils.lerpArgb(fill, 0xB40E1015, pillPressAnim);
        int border = ColorUtils.lerpArgb(canExpand ? 0x48FFFFFF : 0x22FFFFFF, 0xA8FFFFFF, pillHoverAnim);
        glassRenderer.drawRoundedCard(graphics, pill, GlassRenderer.RADIUS_PILL, fill, border);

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
                canExpand ? 0xF2FFFFFF : 0x7AFFFFFF
        );

        if (hovered) {
            Component tip = Component.translatable(
                    canExpand ? "signpalette.tooltip.show_panel" : "signpalette.tooltip.window_too_narrow"
            );
            graphics.setTooltipForNextFrame(font, tip, mouseX, mouseY);
        }
    }

    private void renderToast(GuiGraphicsExtractor graphics, Font font) {
        if (toastMessage == null) {
            return;
        }
        long elapsed = Util.getMillis() - toastStartMs;
        if (elapsed >= TOAST_DURATION_MS) {
            toastMessage = null;
            return;
        }
        float alpha;
        if (elapsed < TOAST_FADE_IN_MS) {
            alpha = elapsed / (float) TOAST_FADE_IN_MS;
        } else if (elapsed > TOAST_DURATION_MS - TOAST_FADE_OUT_MS) {
            alpha = (TOAST_DURATION_MS - elapsed) / (float) TOAST_FADE_OUT_MS;
        } else {
            alpha = 1.0f;
        }
        alpha = ColorUtils.clamp(alpha, 0.0f, 1.0f);
        int textAlpha = Math.max(4, Math.round(alpha * 244.0f));
        int bgAlpha = Math.round(alpha * 0xCC);
        int rimAlpha = Math.round(alpha * 0x58);

        int textW = font.width(toastMessage);
        int pillW = Math.min(Math.max(56, textW + 18), Math.max(56, screenWidth - 20));
        int pillH = 16;
        int pillX = layout.toastCenterX() - pillW / 2;
        int pillY = layout.toastBottomY() - pillH;
        PaletteLayout.Rect rect = new PaletteLayout.Rect(pillX, pillY, pillW, pillH);

        glassRenderer.drawRoundedCard(graphics, rect, GlassRenderer.RADIUS_PILL - 1, (bgAlpha << 24) | 0x161920, (rimAlpha << 24) | 0xFFFFFF);
        int textY = pillY + (pillH - font.lineHeight) / 2 + 1;
        graphics.centeredText(font, toastMessage, rect.centerX(), textY, (textAlpha << 24) | 0xFFFFFF);
    }

    private void showToast(String translationKey) {
        this.toastMessage = Component.translatable(translationKey);
        this.toastStartMs = Util.getMillis();
    }

    private void setGradientMode(boolean enableGradient) {
        this.gradientMode = enableGradient;
        String activeHex = enableGradient
                ? (editingStartSlot ? gradStartHexLower : gradEndHexLower)
                : solidHexLower;
        syncPickerToHex(activeHex, true);
        updateLayout(screenWidth, screenHeight);
    }

    private void selectGradientSlot(boolean startSlot) {
        if (this.editingStartSlot != startSlot) {
            this.editingStartSlot = startSlot;
            syncPickerToHex(startSlot ? gradStartHexLower : gradEndHexLower, true);
            playUiClick(startSlot ? 1.04f : 1.10f);
        }
    }

    private void swapGradientSlots() {
        String tmpHex = this.gradStartHexLower;
        int tmpRgb = this.gradStartRgb;
        this.gradStartHexLower = this.gradEndHexLower;
        this.gradStartRgb = this.gradEndRgb;
        this.gradEndHexLower = tmpHex;
        this.gradEndRgb = tmpRgb;

        config.setGradientStartColor(this.gradStartHexLower);
        config.setGradientEndColor(this.gradEndHexLower);
        config.save();

        syncPickerToHex(editingStartSlot ? gradStartHexLower : gradEndHexLower, true);
        playUiClick(1.14f);
    }

    private void updateSvFromMouse(double mx, double my) {
        float[] sv = SvColorBoxWidget.sampleFromMouse(layout.svBox(), mx, my);
        this.saturation = sv[0];
        this.value = sv[1];
        recomputeRgbFromHsv();
        if (!gradientMode) {
            applyLiveDragColorIfPresent();
        }
    }

    private void updateHueFromMouse(double mx) {
        this.hue = hueSliderWidget.updateFromMouse(layout.hueSlider(), mx);
        recomputeRgbFromHsv();
        if (!gradientMode) {
            applyLiveDragColorIfPresent();
        }
    }

    private void recomputeRgbFromHsv() {
        int nextRgb = ColorUtils.hsvToRgb(hue, saturation, value);
        if (nextRgb != this.currentRgb) {
            this.currentRgb = nextRgb;
            this.currentHexLower = ColorUtils.rgbToHex(nextRgb, false);
            this.dragChangedColor = true;
            storeCurrentIntoActiveTarget();
            hexInputWidget.syncFromRgb(nextRgb, config.isUppercaseHex());
        }
    }

    private void handleHexEdited(int rgb) {
        syncPickerToRgb(rgb, false);
        storeCurrentIntoActiveTarget();
        if (gradientMode) {
            config.setGradientStartColor(gradStartHexLower);
            config.setGradientEndColor(gradEndHexLower);
            config.save();
        } else {
            applyLiveDragColorIfPresent();
        }
    }

    private void storeCurrentIntoActiveTarget() {
        if (gradientMode) {
            if (editingStartSlot) {
                this.gradStartHexLower = this.currentHexLower;
                this.gradStartRgb = this.currentRgb;
            } else {
                this.gradEndHexLower = this.currentHexLower;
                this.gradEndRgb = this.currentRgb;
            }
        } else {
            this.solidHexLower = this.currentHexLower;
        }
    }

    private void syncPickerToHex(String hex, boolean syncHexWidget) {
        int rgb = ColorUtils.normalizeHex(hex)
                .map(ColorUtils::hexToRgb)
                .orElseGet(() -> ColorUtils.hexToRgb(SignPaletteConfig.DEFAULT_PRIMARY_HEX));
        syncPickerToRgb(rgb, syncHexWidget);
    }

    private void syncPickerToRgb(int rgb, boolean syncHexWidget) {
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

    private void handlePrimaryAction() {
        if (gradientMode) {
            handleApplyGradient();
        } else {
            handleInsertCurrentColor();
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
        bridge.signpalette$clearScreenFocus();
        playUiClick(1.0f);
    }

    private void handleApplyGradient() {
        String currentLine = getSafeCurrentLine();
        GradientEngine.GradientResult res = GradientEngine.applyGradient(
                currentLine,
                bridge.signpalette$getCursorPos(),
                bridge.signpalette$getSelectionPos(),
                gradStartHexLower,
                gradEndHexLower,
                config.isUppercaseHex()
        );
        switch (res.status()) {
            case EMPTY_TEXT -> {
                showToast("signpalette.toast.enter_text_first");
                playUiClick(0.78f);
            }
            case EXCEEDS_MAX_LENGTH -> {
                showToast("signpalette.toast.exceeds_max_length");
                playUiClick(0.75f);
            }
            case SUCCESS -> {
                if (!bridge.signpalette$canAcceptLine(res.text())) {
                    showToast("signpalette.toast.exceeds_max_length");
                    playUiClick(0.75f);
                } else {
                    if (res.changed()) {
                        bridge.signpalette$applyLineEdit(res.text(), res.cursorPos());
                    }
                    config.setGradientStartColor(gradStartHexLower);
                    config.setGradientEndColor(gradEndHexLower);
                    config.recordRecentColor(gradEndHexLower);
                    config.recordRecentColor(gradStartHexLower);
                    config.save();
                    playUiClick(1.08f);
                }
            }
        }
        bridge.signpalette$clearScreenFocus();
    }

    private void handlePresetColorClicked(String hexLower) {
        syncPickerToHex(hexLower, true);
        storeCurrentIntoActiveTarget();
        if (gradientMode) {
            config.setGradientStartColor(gradStartHexLower);
            config.setGradientEndColor(gradEndHexLower);
            config.recordRecentColor(currentHexLower);
            config.save();
            playUiClick(1.04f);
        } else {
            handleInsertCurrentColor();
        }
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

    private void handleCopyLineClicked() {
        Optional<String> payload = FormatCodeEngine.prepareLineForCopy(getSafeCurrentLine());
        if (payload.isEmpty()) {
            showToast("signpalette.toast.empty_content");
            playUiClick(0.78f);
            return;
        }
        minecraft.keyboardHandler.setClipboard(payload.get());
        stylePanelWidget.triggerCopyLineFeedback();
        playUiClick(1.12f);
    }

    private void handleCopyAllClicked() {
        Optional<String> payload = FormatCodeEngine.prepareAllLinesForCopy(bridge.signpalette$getMessages());
        if (payload.isEmpty()) {
            showToast("signpalette.toast.empty_content");
            playUiClick(0.78f);
            return;
        }
        minecraft.keyboardHandler.setClipboard(payload.get());
        stylePanelWidget.triggerCopyAllFeedback();
        playUiClick(1.12f);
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
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), pitch, 0.24f));
    }
}
