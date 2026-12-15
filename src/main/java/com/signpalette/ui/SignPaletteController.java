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
import net.minecraft.client.gui.font.TextFieldHelper;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Util;
import org.joml.Vector2i;

import java.util.List;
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
    private static final float SCROLL_STEP_PX = 18.0f;

    // Static cached UI Components (Language-reactive via TranslatableContents; zero per-frame allocations)
    private static final Component TITLE_PALETTE = Component.translatable("signpalette.panel.palette");
    private static final Component TAB_PALETTE = Component.translatable("signpalette.tab.palette");
    private static final Component TAB_STYLES = Component.translatable("signpalette.tab.styles");
    private static final Component CLOSE_SYMBOL = Component.translatable("signpalette.button.close_symbol");
    private static final Component MODE_SOLID = Component.translatable("signpalette.mode.solid");
    private static final Component MODE_GRADIENT = Component.translatable("signpalette.mode.gradient");
    private static final Component BTN_SHOW_PANEL = Component.translatable("signpalette.button.show_panel");
    private static final Component TIP_TAB_PALETTE = Component.translatable("signpalette.tooltip.tab_palette");
    private static final Component TIP_TAB_STYLES = Component.translatable("signpalette.tooltip.tab_styles");
    private static final Component TIP_HIDE_PANEL = Component.translatable("signpalette.tooltip.hide_panel");
    private static final Component TIP_MODE_SOLID = Component.translatable("signpalette.tooltip.mode_solid");
    private static final Component TIP_MODE_GRADIENT = Component.translatable("signpalette.tooltip.mode_gradient");
    private static final Component TIP_SHOW_PANEL = Component.translatable("signpalette.tooltip.show_panel");
    private static final Component TIP_WINDOW_TOO_NARROW = Component.translatable("signpalette.tooltip.window_too_narrow");
    private static final Component TOAST_ENTER_TEXT = Component.translatable("signpalette.toast.enter_text_first");
    private static final Component TOAST_EXCEEDS_MAX = Component.translatable("signpalette.toast.exceeds_max_length");
    private static final Component TOAST_EMPTY_CONTENT = Component.translatable("signpalette.toast.empty_content");
    private static final Component TOAST_ALREADY_CENTERED = Component.translatable("signpalette.toast.already_centered");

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

        void signpalette$applyAllLinesEdit(String[] newLines, int newActiveLine, int newActiveCursorPos);

        void signpalette$clearScreenFocus();

        boolean signpalette$isHangingSign();

        PaletteLayout.Rect signpalette$getBottomButtonsBounds();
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
    private boolean lastLayoutCollapsed;
    private boolean lastLayoutGradient;
    private PaletteLayout layout;
    private int cachedLeftScrollPx = Integer.MIN_VALUE;
    private PaletteLayout cachedScrolledLeft;
    private int cachedRightScrollPx = Integer.MIN_VALUE;
    private PaletteLayout cachedScrolledRight;
    private PaletteLayout.Rect cachedTogglePillRect;
    private int cachedTogglePillLabelW = -1;

    // Wrapped tooltip split cache for top-bar anchored tooltips
    private Component cachedWrappedTipText;
    private int cachedWrappedTipMaxW = -1;
    private List<FormattedCharSequence> cachedWrappedTipLines;

    // Mode & color state
    private boolean gradientMode;
    private float modeSwitchAnim;
    private float switchHoverAnim;

    // Single-side unified tabbed panel state (used when Mode == UNIFIED_SINGLE)
    private boolean unifiedStyleTabActive;
    private float unifiedTabAnim;
    private float unifiedTabHoverAnim;
    private float unifiedCloseHoverAnim;
    private float unifiedClosePressAnim;
    private boolean unifiedClosePressed;
    private float rightCloseHoverAnim;
    private float rightClosePressAnim;
    private boolean rightClosePressed;

    // Smooth vertical scroll offsets for short/high-scale panels
    private float leftScrollTarget;
    private float leftScrollCurrent;
    private float rightScrollTarget;
    private float rightScrollCurrent;
    private PaletteLayout.Rect lastBottomButtonsBounds;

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

    // Per-sign cross-line format memory state (cleared whenever the sign screen closes)
    private String rememberedFormat = "";
    private int lastObservedLine = -1;
    private String lastObservedLineText;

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
        initializeRememberedFormat();
    }

    /**
     * Updates cached screen geometry (invoked from {@code init}, window resize, or mode/collapse toggle).
     * Reuses global persistent dynamic textures and skips redundant recomputation when inputs are unchanged.
     */
    public void updateLayout(int width, int height) {
        PaletteLayout.Rect bottomBounds = bridge.signpalette$getBottomButtonsBounds();
        boolean collapsed = config.isPanelCollapsed();
        if (this.layout != null
                && this.screenWidth == width
                && this.screenHeight == height
                && this.lastLayoutCollapsed == collapsed
                && this.lastLayoutGradient == this.gradientMode
                && (bottomBounds == this.lastBottomButtonsBounds
                || (bottomBounds != null && bottomBounds.equals(this.lastBottomButtonsBounds)))) {
            ensureRenderResources();
            return;
        }
        this.screenWidth = width;
        this.screenHeight = height;
        this.lastLayoutCollapsed = collapsed;
        this.lastLayoutGradient = this.gradientMode;
        this.lastBottomButtonsBounds = bottomBounds;
        this.layout = PaletteLayout.compute(
                width,
                height,
                bridge.signpalette$isHangingSign(),
                collapsed,
                this.gradientMode,
                bottomBounds
        );
        this.cachedLeftScrollPx = Integer.MIN_VALUE;
        this.cachedScrolledLeft = null;
        this.cachedRightScrollPx = Integer.MIN_VALUE;
        this.cachedScrolledRight = null;
        this.cachedTogglePillRect = null;
        this.cachedTogglePillLabelW = -1;
        clampScrollState();
        ensureRenderResources();
    }

    public void render(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        if (layout == null) {
            return;
        }
        // Re-layout automatically if another mod added/moved Done/Cancel buttons after init() (O(1) pointer fast-path)
        PaletteLayout.Rect currentBottomBounds = bridge.signpalette$getBottomButtonsBounds();
        if (currentBottomBounds != this.lastBottomButtonsBounds
                && currentBottomBounds != null
                && !currentBottomBounds.equals(this.lastBottomButtonsBounds)) {
            updateLayout(screenWidth, screenHeight);
        }
        ensureRenderResources();

        long now = System.nanoTime();
        float dt = lastFrameNanos == 0L ? 0.0f : (float) ((now - lastFrameNanos) / 1_000_000_000.0);
        lastFrameNanos = now;

        leftScrollCurrent = GlassRenderer.approach(leftScrollCurrent, leftScrollTarget, dt, 0.035f);
        rightScrollCurrent = GlassRenderer.approach(rightScrollCurrent, rightScrollTarget, dt, 0.035f);

        Font font = minecraft.font;
        String[] messages = bridge.signpalette$getMessages();
        int activeLine = bridge.signpalette$getActiveLine();
        String currentLine = (activeLine >= 0 && activeLine < messages.length && messages[activeLine] != null)
                ? messages[activeLine]
                : "";
        syncRememberedFormatIfChanged(messages, activeLine, currentLine);

        if (config.isLivePreviewBar() && !layout.previewBar().isEmpty()) {
            livePreviewBar.render(graphics, font, glassRenderer, layout.previewBar(), messages, activeLine, mouseX, mouseY);
        }

        if (layout.panelsVisible()) {
            if (layout.isUnifiedPanel()) {
                renderUnifiedPanel(graphics, font, messages, currentLine, bridge.signpalette$getCursorPos(), mouseX, mouseY, dt);
            } else {
                renderLeftPanel(graphics, font, mouseX, mouseY, dt);
                renderRightPanel(graphics, font, messages, currentLine, bridge.signpalette$getCursorPos(), mouseX, mouseY, dt);
            }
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
            PaletteLayout.Rect pill = resolveTogglePillRect(minecraft.font);
            if (pill.contains(mx, my)) {
                pillPressed = true;
                bridge.signpalette$clearScreenFocus();
                if (layout.canFitPanels()) {
                    config.setPanelCollapsed(false);
                    config.saveAsync();
                    updateLayout(screenWidth, screenHeight);
                    playUiClick(1.08f);
                }
                return true;
            }
            return false;
        }

        if (layout.isUnifiedPanel()) {
            return handleUnifiedMouseClicked(mx, my, doubleClick);
        }

        // Dual panel mode: sticky top segmented switch (单色 | 渐变)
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

        // Left scrollable palette body
        if (layout.leftViewport().contains(mx, my) && handlePaletteBodyClicked(scrolledLeftLayout(), mx, my, doubleClick)) {
            return true;
        }

        // Right scrollable 3-section panel (文本样式 + 右上角收起 / 内容复制 / 快捷操作)
        if (layout.rightViewport().contains(mx, my)) {
            PaletteLayout sr = scrolledRightLayout();
            if (!sr.collapseButton().isEmpty() && sr.collapseButton().contains(mx, my)) {
                rightClosePressed = true;
                hexInputWidget.setFocused(false, config.isUppercaseHex());
                bridge.signpalette$clearScreenFocus();
                handleCollapseClicked();
                return true;
            }
            if (handleStyleBodyClicked(sr, mx, my)) {
                return true;
            }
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

    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (layout == null || !layout.panelsVisible() || activeDragTarget != DragTarget.NONE || scrollY == 0.0) {
            return false;
        }
        if (layout.isUnifiedPanel()) {
            if (!layout.unifiedPanel().contains(mouseX, mouseY)) {
                return false;
            }
            if (!unifiedStyleTabActive && layout.leftMaxScroll() > 0) {
                leftScrollTarget = ColorUtils.clamp(leftScrollTarget - (float) scrollY * SCROLL_STEP_PX, 0.0f, layout.leftMaxScroll());
                return true;
            }
            if (unifiedStyleTabActive && layout.rightMaxScroll() > 0) {
                rightScrollTarget = ColorUtils.clamp(rightScrollTarget - (float) scrollY * SCROLL_STEP_PX, 0.0f, layout.rightMaxScroll());
                return true;
            }
            return false;
        }
        if (layout.leftPanel().contains(mouseX, mouseY) && layout.leftMaxScroll() > 0) {
            leftScrollTarget = ColorUtils.clamp(leftScrollTarget - (float) scrollY * SCROLL_STEP_PX, 0.0f, layout.leftMaxScroll());
            return true;
        }
        if (layout.rightPanel().contains(mouseX, mouseY) && layout.rightMaxScroll() > 0) {
            rightScrollTarget = ColorUtils.clamp(rightScrollTarget - (float) scrollY * SCROLL_STEP_PX, 0.0f, layout.rightMaxScroll());
            return true;
        }
        return false;
    }

    private boolean handleUnifiedMouseClicked(double mx, double my, boolean doubleClick) {
        if (layout.unifiedTabSwitch().contains(mx, my)) {
            hexInputWidget.setFocused(false, config.isUppercaseHex());
            bridge.signpalette$clearScreenFocus();
            boolean targetStyle = layout.unifiedStyleTab().contains(mx, my);
            if (targetStyle != this.unifiedStyleTabActive) {
                this.unifiedStyleTabActive = targetStyle;
                playUiClick(targetStyle ? 1.08f : 1.0f);
            }
            return true;
        }
        if (layout.unifiedCollapseButton().contains(mx, my)) {
            unifiedClosePressed = true;
            hexInputWidget.setFocused(false, config.isUppercaseHex());
            bridge.signpalette$clearScreenFocus();
            handleCollapseClicked();
            return true;
        }
        if (!unifiedStyleTabActive && layout.leftViewport().contains(mx, my)) {
            PaletteLayout sl = scrolledLeftLayout();
            if (sl.modeSwitch().contains(mx, my)) {
                hexInputWidget.setFocused(false, config.isUppercaseHex());
                bridge.signpalette$clearScreenFocus();
                boolean targetGradient = sl.gradientTab().contains(mx, my);
                if (targetGradient != this.gradientMode) {
                    setGradientMode(targetGradient);
                    playUiClick(targetGradient ? 1.12f : 0.98f);
                }
                return true;
            }
            if (handlePaletteBodyClicked(sl, mx, my, doubleClick)) {
                return true;
            }
        } else if (unifiedStyleTabActive && layout.rightViewport().contains(mx, my)) {
            if (handleStyleBodyClicked(scrolledRightLayout(), mx, my)) {
                return true;
            }
        }
        if (layout.unifiedPanel().contains(mx, my)) {
            hexInputWidget.setFocused(false, config.isUppercaseHex());
            bridge.signpalette$clearScreenFocus();
            return true;
        }
        hexInputWidget.setFocused(false, config.isUppercaseHex());
        return false;
    }

    private boolean handlePaletteBodyClicked(PaletteLayout sl, double mx, double my, boolean doubleClick) {
        if (sl.svBox().contains(mx, my)) {
            hexInputWidget.setFocused(false, config.isUppercaseHex());
            bridge.signpalette$clearScreenFocus();
            activeDragTarget = DragTarget.SV_BOX;
            dragStartHex = currentHexLower;
            dragChangedColor = false;
            updateSvFromMouse(mx, my);
            return true;
        }
        if (hueSliderWidget.hitTest(sl.hueSlider(), mx, my)) {
            hexInputWidget.setFocused(false, config.isUppercaseHex());
            bridge.signpalette$clearScreenFocus();
            activeDragTarget = DragTarget.HUE_SLIDER;
            dragStartHex = currentHexLower;
            dragChangedColor = false;
            updateHueFromMouse(mx);
            return true;
        }
        if (gradientMode && gradientControlsWidget.mouseClicked(
                sl,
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
        if (hexInputWidget.mouseClicked(
                minecraft.font,
                sl.colorPreview(),
                sl.hexInput(),
                sl.insertButton(),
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
        if (presetColorGrid.mouseClicked(sl, config.getRecentColors(), mx, my, this::handlePresetColorClicked)) {
            hexInputWidget.setFocused(false, config.isUppercaseHex());
            bridge.signpalette$clearScreenFocus();
            return true;
        }
        return false;
    }

    private boolean handleStyleBodyClicked(PaletteLayout sr, double mx, double my) {
        if (stylePanelWidget.mouseClicked(
                sr,
                mx,
                my,
                this::handleStyleClicked,
                this::handleCopyLineClicked,
                this::handleCopyAllClicked,
                this::handleCenterTextClicked,
                this::handleClearLineClicked,
                this::handleToggleFormatMemory
        )) {
            hexInputWidget.setFocused(false, config.isUppercaseHex());
            bridge.signpalette$clearScreenFocus();
            return true;
        }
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
                hexInputWidget.mouseDragged(minecraft.font, scrolledLeftLayout().hexInput(), event.x());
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
        unifiedClosePressed = false;
        rightClosePressed = false;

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
                }
                if (dirty || config.isDirty()) {
                    config.saveAsync();
                }
            }
            dragChangedColor = false;
            bridge.signpalette$clearScreenFocus();
            return true;
        }
        return false;
    }

    public boolean keyPressed(KeyEvent event) {
        if (hexInputWidget.isFocused()) {
            return hexInputWidget.keyPressed(
                    minecraft,
                    event,
                    config.isUppercaseHex(),
                    this::handleHexEdited,
                    this::handlePrimaryAction
            );
        }
        if (event.isPaste() && config.isRememberFormat()) {
            onSignStateChanged();
            String currentLine = getSafeCurrentLine();
            String clip = TextFieldHelper.getClipboardContents(minecraft);
            String prefix = FormatCodeEngine.resolveAutoPrefixForPaste(
                    currentLine,
                    true,
                    rememberedFormat,
                    clip
            );
            if (!prefix.isEmpty() && bridge.signpalette$canAcceptLine(prefix + clip)) {
                bridge.signpalette$applyLineEdit(prefix, prefix.length());
            }
        }
        return false;
    }

    public boolean charTyped(CharacterEvent event) {
        if (hexInputWidget.isFocused()) {
            return hexInputWidget.charTyped(event, config.isUppercaseHex(), this::handleHexEdited);
        }
        if (config.isRememberFormat() && event.isAllowedChatCharacter()) {
            onSignStateChanged();
            String currentLine = getSafeCurrentLine();
            String prefix = FormatCodeEngine.resolveAutoPrefixForEmptyLine(
                    currentLine,
                    true,
                    rememberedFormat,
                    event.codepoint()
            );
            if (!prefix.isEmpty() && bridge.signpalette$canAcceptLine(prefix + event.codepointAsString())) {
                bridge.signpalette$applyLineEdit(prefix, prefix.length());
            }
        }
        return false;
    }

    /**
     * Synchronizes per-sign remembered format whenever the active line index or line text changes.
     */
    public void onSignStateChanged() {
        String[] messages = bridge.signpalette$getMessages();
        int activeLine = bridge.signpalette$getActiveLine();
        String currentLine = (messages != null && activeLine >= 0 && activeLine < messages.length && messages[activeLine] != null)
                ? messages[activeLine]
                : "";
        syncRememberedFormatIfChanged(messages, activeLine, currentLine);
    }

    public boolean isHexInputFocused() {
        return hexInputWidget.isFocused();
    }

    /**
     * Clears transient interaction state and triggers a non-blocking background flush if config is dirty.
     * Intentionally keeps global persistent GPU textures alive across sign opens (zero recreation spikes).
     */
    @Override
    public void close() {
        activeDragTarget = DragTarget.NONE;
        config.flushAsyncIfDirty();
        wheelTextures = null;
        glassRenderer = null;
    }

    private void ensureRenderResources() {
        if (glassRenderer == null) {
            glassRenderer = new GlassRenderer(minecraft.getTextureManager());
        } else {
            glassRenderer.ensureReady();
        }
        if (wheelTextures == null) {
            wheelTextures = new ColorWheelTextures(minecraft.getTextureManager());
        }
    }

    private void renderLeftPanel(GuiGraphicsExtractor graphics, Font font, int mouseX, int mouseY, float dt) {
        PaletteLayout.Rect panel = layout.leftPanel();
        glassRenderer.drawGlassPanel(graphics, GlassRenderer.PanelSlot.LEFT_PANEL, panel, GlassRenderer.RADIUS_PANEL);

        // Sticky title on the left + frosted glass segmented mode switch (单色 | 渐变) on the right
        graphics.text(
                font,
                TITLE_PALETTE,
                layout.leftTitleX(),
                layout.leftTitleY(),
                0xC8FFFFFF,
                false
        );
        renderModeSwitch(graphics, font, layout, mouseX, mouseY, dt);

        PaletteLayout.Rect vp = layout.leftViewport();
        PaletteLayout sl = scrolledLeftLayout();
        boolean inViewport = vp.contains(mouseX, mouseY);
        int bodyMouseX = inViewport ? mouseX : Integer.MIN_VALUE;
        int bodyMouseY = inViewport ? mouseY : Integer.MIN_VALUE;

        boolean clipped = layout.leftMaxScroll() > 0;
        if (clipped) {
            graphics.enableScissor(vp.x(), vp.y(), vp.right(), vp.bottom());
        }
        renderPaletteBody(graphics, font, sl, bodyMouseX, bodyMouseY, dt);
        if (clipped) {
            graphics.disableScissor();
            drawScrollbar(graphics, panel, vp, layout.leftContentHeight(), leftScrollCurrent, layout.leftMaxScroll(),
                    panel.contains(mouseX, mouseY));
        }
    }

    private void renderPaletteBody(
            GuiGraphicsExtractor graphics,
            Font font,
            PaletteLayout sl,
            int mouseX,
            int mouseY,
            float dt
    ) {
        svBoxWidget.render(
                graphics,
                glassRenderer,
                wheelTextures,
                sl.svBox(),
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
                sl.hueSlider(),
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
                    sl,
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
                sl.colorPreview(),
                sl.hexInput(),
                sl.insertButton(),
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
                sl,
                config.getRecentColors(),
                currentHexLower,
                config.isUppercaseHex(),
                mouseX,
                mouseY,
                dt
        );
    }

    private void renderUnifiedPanel(
            GuiGraphicsExtractor graphics,
            Font font,
            String[] messages,
            String currentLine,
            int cursorPos,
            int mouseX,
            int mouseY,
            float dt
    ) {
        PaletteLayout.Rect panel = layout.unifiedPanel();
        glassRenderer.drawGlassPanel(graphics, GlassRenderer.PanelSlot.RIGHT_PANEL, panel, GlassRenderer.RADIUS_PANEL);

        // Sticky top tab switcher: 调色 | 样式
        PaletteLayout.Rect track = layout.unifiedTabSwitch();
        PaletteLayout.Rect palTab = layout.unifiedPaletteTab();
        PaletteLayout.Rect styTab = layout.unifiedStyleTab();
        boolean trackHovered = track.contains(mouseX, mouseY);
        if (trackHovered) {
            graphics.requestCursor(CursorTypes.POINTING_HAND);
        }
        unifiedTabAnim = GlassRenderer.approach(unifiedTabAnim, unifiedStyleTabActive ? 1.0f : 0.0f, dt, 0.04f);
        unifiedTabHoverAnim = GlassRenderer.approach(unifiedTabHoverAnim, trackHovered ? 1.0f : 0.0f, dt, 0.042f);

        int trackRadius = Math.min(GlassRenderer.RADIUS_SEGMENT, Math.max(4, track.height() / 2));
        int trackBorder = ColorUtils.lerpArgb(0x26FFFFFF, 0x52FFFFFF, unifiedTabHoverAnim);
        glassRenderer.drawRoundedCard(graphics, track, trackRadius, 0x3206080C, trackBorder);

        int inset = 1;
        int thumbW = Math.max(10, palTab.width() - inset);
        int thumbH = Math.max(6, track.height() - inset * 2);
        float minX = track.x() + inset;
        float maxX = track.right() - inset - thumbW;
        int thumbX = Math.round(minX + (maxX - minX) * unifiedTabAnim);
        int thumbY = track.y() + inset;
        int thumbRadius = Math.max(3, trackRadius - 1);
        glassRenderer.drawRoundedFill(graphics, thumbX, thumbY, thumbW, thumbH, thumbRadius, 0x3EFFFFFF);
        glassRenderer.drawRoundedBorder(graphics, thumbX, thumbY, thumbW, thumbH, thumbRadius, 0xB2FFFFFF);

        int textY = track.y() + (track.height() - font.lineHeight) / 2 + 1;
        int palColor = ColorUtils.lerpArgb(0xFAFFFFFF, 0x90FFFFFF, unifiedTabAnim);
        int styColor = ColorUtils.lerpArgb(0x90FFFFFF, 0xFAFFFFFF, unifiedTabAnim);
        graphics.enableScissor(track.x() + 1, track.y() + 1, Math.max(track.x() + 1, track.right() - 1), track.bottom() - 1);
        graphics.centeredText(font, TAB_PALETTE, palTab.centerX(), textY, palColor);
        graphics.centeredText(font, TAB_STYLES, styTab.centerX(), textY, styColor);
        graphics.disableScissor();

        if (palTab.contains(mouseX, mouseY)) {
            setBoundedTooltip(graphics, font, TIP_TAB_PALETTE, track);
        } else if (styTab.contains(mouseX, mouseY)) {
            setBoundedTooltip(graphics, font, TIP_TAB_STYLES, track);
        }

        // Compact hide button in unified header
        PaletteLayout.Rect closeRect = layout.unifiedCollapseButton();
        boolean closeHovered = closeRect.contains(mouseX, mouseY);
        if (closeHovered) {
            graphics.requestCursor(CursorTypes.POINTING_HAND);
        }
        unifiedCloseHoverAnim = GlassRenderer.approach(unifiedCloseHoverAnim, closeHovered ? 1.0f : 0.0f, dt, 0.042f);
        unifiedClosePressAnim = GlassRenderer.approach(unifiedClosePressAnim, unifiedClosePressed ? 1.0f : 0.0f, dt, 0.03f);
        glassRenderer.drawGlassButton(graphics, closeRect, GlassRenderer.RADIUS_CONTROL, unifiedCloseHoverAnim,
                unifiedClosePressAnim, false, true, true, 0.0f);
        int closeTextY = closeRect.y() + (closeRect.height() - font.lineHeight) / 2 + 1;
        graphics.centeredText(font, CLOSE_SYMBOL, closeRect.centerX(), closeTextY,
                closeHovered ? 0xFAFFFFFF : 0xB8FFFFFF);
        if (closeHovered) {
            setBoundedTooltip(graphics, font, TIP_HIDE_PANEL, closeRect);
        }

        glassRenderer.drawHairlineDivider(graphics, track.x(), layout.unifiedDividerY(),
                closeRect.right() - track.x(), 0x28);

        if (!unifiedStyleTabActive) {
            PaletteLayout.Rect vp = layout.leftViewport();
            PaletteLayout sl = scrolledLeftLayout();
            boolean inVp = vp.contains(mouseX, mouseY);
            int bx = inVp ? mouseX : Integer.MIN_VALUE;
            int by = inVp ? mouseY : Integer.MIN_VALUE;

            graphics.enableScissor(vp.x(), vp.y(), vp.right(), vp.bottom());
            renderModeSwitch(graphics, font, sl, bx, by, dt);
            renderPaletteBody(graphics, font, sl, bx, by, dt);
            graphics.disableScissor();

            if (layout.leftMaxScroll() > 0) {
                drawScrollbar(graphics, panel, vp, layout.leftContentHeight(), leftScrollCurrent, layout.leftMaxScroll(),
                        panel.contains(mouseX, mouseY));
            }
        } else {
            PaletteLayout.Rect vp = layout.rightViewport();
            PaletteLayout sr = scrolledRightLayout();
            boolean inVp = vp.contains(mouseX, mouseY);
            int bx = inVp ? mouseX : Integer.MIN_VALUE;
            int by = inVp ? mouseY : Integer.MIN_VALUE;

            graphics.enableScissor(vp.x(), vp.y(), vp.right(), vp.bottom());
            stylePanelWidget.render(
                    graphics, font, glassRenderer, sr, messages, currentLine, cursorPos,
                    config.isRememberFormat(), rememberedFormat, bx, by, dt
            );
            graphics.disableScissor();

            if (layout.rightMaxScroll() > 0) {
                drawScrollbar(graphics, panel, vp, layout.rightContentHeight(), rightScrollCurrent, layout.rightMaxScroll(),
                        panel.contains(mouseX, mouseY));
            }
        }
    }

    private void renderModeSwitch(
            GuiGraphicsExtractor graphics,
            Font font,
            PaletteLayout targetLayout,
            int mouseX,
            int mouseY,
            float dt
    ) {
        PaletteLayout.Rect track = targetLayout.modeSwitch();
        PaletteLayout.Rect solidRect = targetLayout.solidTab();
        PaletteLayout.Rect gradRect = targetLayout.gradientTab();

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
        graphics.centeredText(font, MODE_SOLID, solidRect.centerX(), textY, solidColor);
        graphics.centeredText(font, MODE_GRADIENT, gradRect.centerX(), textY, gradColor);

        if (solidRect.contains(mouseX, mouseY)) {
            setBoundedTooltip(graphics, font, TIP_MODE_SOLID, solidRect);
        } else if (gradRect.contains(mouseX, mouseY)) {
            setBoundedTooltip(graphics, font, TIP_MODE_GRADIENT, gradRect);
        }
    }

    private void renderRightPanel(
            GuiGraphicsExtractor graphics,
            Font font,
            String[] messages,
            String currentLine,
            int cursorPos,
            int mouseX,
            int mouseY,
            float dt
    ) {
        PaletteLayout.Rect panel = layout.rightPanel();
        glassRenderer.drawGlassPanel(graphics, GlassRenderer.PanelSlot.RIGHT_PANEL, panel, GlassRenderer.RADIUS_PANEL);

        PaletteLayout.Rect vp = layout.rightViewport();
        PaletteLayout sr = scrolledRightLayout();
        boolean clipped = layout.rightMaxScroll() > 0;
        boolean inVp = !clipped || vp.contains(mouseX, mouseY);
        int bx = inVp ? mouseX : Integer.MIN_VALUE;
        int by = inVp ? mouseY : Integer.MIN_VALUE;

        if (clipped) {
            graphics.enableScissor(vp.x(), vp.y(), vp.right(), vp.bottom());
        }
        stylePanelWidget.render(
                graphics, font, glassRenderer, sr, messages, currentLine, cursorPos,
                config.isRememberFormat(), rememberedFormat, bx, by, dt
        );

        // Compact top-right translucent glass collapse icon aligned with "文本样式" header
        PaletteLayout.Rect closeRect = sr.collapseButton();
        if (!closeRect.isEmpty()) {
            boolean closeHovered = closeRect.contains(bx, by);
            if (closeHovered) {
                graphics.requestCursor(CursorTypes.POINTING_HAND);
            }
            rightCloseHoverAnim = GlassRenderer.approach(rightCloseHoverAnim, closeHovered ? 1.0f : 0.0f, dt, 0.042f);
            rightClosePressAnim = GlassRenderer.approach(rightClosePressAnim, rightClosePressed ? 1.0f : 0.0f, dt, 0.03f);
            glassRenderer.drawGlassButton(
                    graphics,
                    closeRect,
                    GlassRenderer.RADIUS_SWATCH,
                    rightCloseHoverAnim,
                    rightClosePressAnim,
                    false,
                    true,
                    true,
                    0.0f
            );
            int closeTextY = closeRect.y() + (closeRect.height() - font.lineHeight) / 2 + 1;
            graphics.centeredText(font, CLOSE_SYMBOL, closeRect.centerX(), closeTextY,
                    closeHovered ? 0xFAFFFFFF : 0xB8FFFFFF);
            if (closeHovered) {
                setBoundedTooltip(graphics, font, TIP_HIDE_PANEL, closeRect);
            }
        }
        if (clipped) {
            graphics.disableScissor();
            drawScrollbar(graphics, panel, vp, layout.rightContentHeight(), rightScrollCurrent, layout.rightMaxScroll(),
                    panel.contains(mouseX, mouseY));
        }
    }

    private void drawScrollbar(
            GuiGraphicsExtractor graphics,
            PaletteLayout.Rect panel,
            PaletteLayout.Rect viewport,
            int contentHeight,
            float scrollCurrent,
            int maxScroll,
            boolean panelHovered
    ) {
        if (maxScroll <= 0 || viewport.height() < 12 || contentHeight <= viewport.height()) {
            return;
        }
        int barW = 2;
        int barX = panel.right() - barW - 2;
        int trackY = viewport.y() + 1;
        int trackH = Math.max(8, viewport.height() - 2);
        graphics.fill(barX, trackY, barX + barW, trackY + trackH, 0x18FFFFFF);

        float ratio = viewport.height() / (float) contentHeight;
        int thumbH = Math.max(14, Math.min(trackH, Math.round(trackH * ratio)));
        float progress = ColorUtils.clamp(scrollCurrent / maxScroll, 0.0f, 1.0f);
        int thumbY = trackY + Math.round((trackH - thumbH) * progress);
        int thumbColor = panelHovered ? 0x7AFFFFFF : 0x52FFFFFF;
        graphics.fill(barX, thumbY, barX + barW, thumbY + thumbH, thumbColor);
    }

    private PaletteLayout.Rect resolveTogglePillRect(Font font) {
        int labelW = font.width(BTN_SHOW_PANEL);
        if (cachedTogglePillRect != null && cachedTogglePillLabelW == labelW) {
            return cachedTogglePillRect;
        }
        PaletteLayout.Rect base = layout.togglePill();
        int margin = PaletteLayout.TOGGLE_PILL_EDGE_MARGIN;
        int maxW = Math.max(40, screenWidth - margin * 2);
        int neededW = labelW + 20; // dot (4) + gaps + horizontal padding
        int width = Math.min(maxW, Math.max(base.width(), neededW));
        int x = Math.max(margin, screenWidth - width - margin);
        cachedTogglePillLabelW = labelW;
        cachedTogglePillRect = new PaletteLayout.Rect(x, base.y(), width, base.height());
        return cachedTogglePillRect;
    }

    private void renderTogglePill(GuiGraphicsExtractor graphics, Font font, int mouseX, int mouseY, float dt) {
        PaletteLayout.Rect pill = resolveTogglePillRect(font);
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

        boolean showDot = pill.width() >= cachedTogglePillLabelW + 16;
        graphics.enableScissor(pill.x() + 2, pill.y() + 1, Math.max(pill.x() + 2, pill.right() - 2), pill.bottom() - 1);
        if (showDot) {
            int dotX = pill.x() + 6;
            int dotY = pill.centerY() - 2;
            glassRenderer.drawRoundedFill(graphics, dotX, dotY, 4, 4, GlassRenderer.RADIUS_RECENT, ColorUtils.withAlpha(currentRgb, 0xFF));
        }

        int labelCenterX = showDot ? pill.centerX() + 3 : pill.centerX();
        int textY = pill.y() + (pill.height() - font.lineHeight) / 2 + 1;
        graphics.centeredText(
                font,
                BTN_SHOW_PANEL,
                labelCenterX,
                textY,
                canExpand ? 0xF2FFFFFF : 0x7AFFFFFF
        );
        graphics.disableScissor();

        if (hovered) {
            setBoundedTooltip(graphics, font, canExpand ? TIP_SHOW_PANEL : TIP_WINDOW_TOO_NARROW, pill);
        }
    }

    /**
     * Positions a wrapped tooltip cleanly below {@code anchor} without overflowing screen borders
     * or covering the anchor widget / centered sign-edit title.
     */
    private void setBoundedTooltip(
            GuiGraphicsExtractor graphics,
            Font font,
            Component text,
            PaletteLayout.Rect anchor
    ) {
        int maxLineW = Math.min(180, Math.max(84, screenWidth - 20));
        List<FormattedCharSequence> lines;
        if (cachedWrappedTipLines != null && cachedWrappedTipText == text && cachedWrappedTipMaxW == maxLineW) {
            lines = cachedWrappedTipLines;
        } else {
            lines = font.split(text, maxLineW);
            cachedWrappedTipText = text;
            cachedWrappedTipMaxW = maxLineW;
            cachedWrappedTipLines = lines;
        }
        int titleY = config.isLivePreviewBar() ? PaletteLayout.TITLE_Y_WITH_PREVIEW : 40;
        int titleX0 = screenWidth / 2 - 58;
        int titleX1 = titleX0 + 116;
        int titleY0 = titleY - 3;
        int titleY1 = titleY0 + PaletteLayout.TITLE_HEIGHT + 6;

        ClientTooltipPositioner positioner = (sw, sh, mx, my, tw, th) -> {
            int pad = 6;
            // Align right edge with anchor by default so top-right widgets never push past screenWidth
            int tx = anchor.right() - tw - 2;
            if (tx + tw > sw - pad) {
                tx = sw - pad - tw;
            }
            if (tx < pad) {
                tx = pad;
            }
            // Place below anchor so the button itself stays fully visible
            int ty = anchor.bottom() + 6;
            if (tx < titleX1 && tx + tw > titleX0 && ty < titleY1 && ty + th > titleY0) {
                int belowTitle = titleY1 + 4;
                if (belowTitle + th <= sh - pad) {
                    ty = belowTitle;
                }
            }
            if (ty + th > sh - pad) {
                int aboveAnchor = anchor.y() - th - 6;
                ty = aboveAnchor >= pad ? aboveAnchor : Math.max(pad, sh - pad - th);
            }
            return new Vector2i(tx, ty);
        };
        graphics.setTooltipForNextFrame(font, lines, positioner, anchor.centerX(), anchor.bottom(), false);
    }

    private PaletteLayout scrolledLeftLayout() {
        int scrollPx = Math.round(leftScrollCurrent);
        if (scrollPx <= 0) {
            return layout;
        }
        if (scrollPx != cachedLeftScrollPx || cachedScrolledLeft == null) {
            cachedLeftScrollPx = scrollPx;
            cachedScrolledLeft = layout.withLeftScroll(scrollPx);
        }
        return cachedScrolledLeft;
    }

    private PaletteLayout scrolledRightLayout() {
        int scrollPx = Math.round(rightScrollCurrent);
        if (scrollPx <= 0) {
            return layout;
        }
        if (scrollPx != cachedRightScrollPx || cachedScrolledRight == null) {
            cachedRightScrollPx = scrollPx;
            cachedScrolledRight = layout.withRightScroll(scrollPx);
        }
        return cachedScrolledRight;
    }

    private void clampScrollState() {
        if (layout == null) {
            return;
        }
        leftScrollTarget = ColorUtils.clamp(leftScrollTarget, 0.0f, layout.leftMaxScroll());
        leftScrollCurrent = ColorUtils.clamp(leftScrollCurrent, 0.0f, layout.leftMaxScroll());
        rightScrollTarget = ColorUtils.clamp(rightScrollTarget, 0.0f, layout.rightMaxScroll());
        rightScrollCurrent = ColorUtils.clamp(rightScrollCurrent, 0.0f, layout.rightMaxScroll());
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

        glassRenderer.drawRoundedCard(graphics, pillX, pillY, pillW, pillH, GlassRenderer.RADIUS_SEGMENT, (bgAlpha << 24) | 0x161920, (rimAlpha << 24) | 0xFFFFFF);
        int textY = pillY + (pillH - font.lineHeight) / 2 + 1;
        graphics.centeredText(font, toastMessage, pillX + pillW / 2, textY, (textAlpha << 24) | 0xFFFFFF);
    }

    private void showToast(Component message) {
        this.toastMessage = message;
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
        config.saveAsync();

        syncPickerToHex(editingStartSlot ? gradStartHexLower : gradEndHexLower, true);
        playUiClick(1.14f);
    }

    private void updateSvFromMouse(double mx, double my) {
        PaletteLayout.Rect box = scrolledLeftLayout().svBox();
        this.saturation = SvColorBoxWidget.sampleSaturation(box, mx);
        this.value = SvColorBoxWidget.sampleValue(box, my);
        recomputeRgbFromHsv();
        if (!gradientMode) {
            applyLiveDragColorIfPresent();
        }
    }

    private void updateHueFromMouse(double mx) {
        this.hue = hueSliderWidget.updateFromMouse(scrolledLeftLayout().hueSlider(), mx);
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
            config.saveAsync();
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
            config.saveAsync();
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
                showToast(TOAST_ENTER_TEXT);
                playUiClick(0.78f);
            }
            case EXCEEDS_MAX_LENGTH -> {
                showToast(TOAST_EXCEEDS_MAX);
                playUiClick(0.75f);
            }
            case SUCCESS -> {
                if (!bridge.signpalette$canAcceptLine(res.text())) {
                    showToast(TOAST_EXCEEDS_MAX);
                    playUiClick(0.75f);
                } else {
                    if (res.changed()) {
                        bridge.signpalette$applyLineEdit(res.text(), res.cursorPos());
                    }
                    config.setGradientStartColor(gradStartHexLower);
                    config.setGradientEndColor(gradEndHexLower);
                    config.recordRecentColor(gradEndHexLower);
                    config.recordRecentColor(gradStartHexLower);
                    config.saveAsync();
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
            config.saveAsync();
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
            showToast(TOAST_EMPTY_CONTENT);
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
            showToast(TOAST_EMPTY_CONTENT);
            playUiClick(0.78f);
            return;
        }
        minecraft.keyboardHandler.setClipboard(payload.get());
        stylePanelWidget.triggerCopyAllFeedback();
        playUiClick(1.12f);
    }

    private void handleCenterTextClicked() {
        FormatCodeEngine.MultiLineEditResult res = FormatCodeEngine.centerLinesVertically(
                bridge.signpalette$getMessages(),
                bridge.signpalette$getActiveLine(),
                bridge.signpalette$getCursorPos()
        );
        if (res.allEmpty()) {
            showToast(TOAST_EMPTY_CONTENT);
            playUiClick(0.78f);
            return;
        }
        if (!res.changed()) {
            showToast(TOAST_ALREADY_CENTERED);
            playUiClick(0.92f);
            return;
        }
        bridge.signpalette$applyAllLinesEdit(res.lines(), res.activeLine(), res.activeCursorPos());
        stylePanelWidget.triggerCenterFeedback();
        playUiClick(1.10f);
    }

    private void handleClearLineClicked() {
        String currentLine = getSafeCurrentLine();
        FormatCodeEngine.InsertResult res = FormatCodeEngine.clearLineFormatting(currentLine);
        if (res.changed()) {
            bridge.signpalette$applyLineEdit(res.text(), res.cursorPos());
            playUiClick(0.92f);
        }
    }

    private void handleToggleFormatMemory() {
        boolean next = !config.isRememberFormat();
        config.setRememberFormat(next);
        config.saveAsync();
        if (next && rememberedFormat.isEmpty()) {
            rememberedFormat = FormatCodeEngine.findNearestSignFormat(
                    bridge.signpalette$getMessages(),
                    bridge.signpalette$getActiveLine(),
                    config.isUppercaseHex()
            );
        }
        playUiClick(next ? 1.12f : 0.94f);
    }

    private void initializeRememberedFormat() {
        String[] messages = bridge.signpalette$getMessages();
        int activeLine = bridge.signpalette$getActiveLine();
        this.lastObservedLine = activeLine;
        this.lastObservedLineText = (messages != null && activeLine >= 0 && activeLine < messages.length && messages[activeLine] != null)
                ? messages[activeLine]
                : "";
        this.rememberedFormat = FormatCodeEngine.findNearestSignFormat(messages, activeLine, config.isUppercaseHex());
    }

    private void syncRememberedFormatIfChanged(String[] messages, int activeLine, String currentLine) {
        if (activeLine == lastObservedLine
                && (lastObservedLineText == currentLine
                || (lastObservedLineText != null && lastObservedLineText.equals(currentLine)))) {
            lastObservedLineText = currentLine;
            return;
        }
        boolean lineSwitched = activeLine != lastObservedLine;
        lastObservedLine = activeLine;
        lastObservedLineText = currentLine;

        if (!currentLine.isEmpty()) {
            rememberedFormat = FormatCodeEngine.extractTrailingFormat(currentLine, config.isUppercaseHex());
        } else if (!lineSwitched && areAllLinesEmpty(messages)) {
            rememberedFormat = "";
        }
    }

    private static boolean areAllLinesEmpty(String[] messages) {
        if (messages == null) {
            return true;
        }
        for (int i = 0; i < messages.length; i++) {
            if (messages[i] != null && !messages[i].isEmpty()) {
                return false;
            }
        }
        return true;
    }

    private void handleCollapseClicked() {
        config.setPanelCollapsed(true);
        config.saveAsync();
        updateLayout(screenWidth, screenHeight);
        playUiClick(0.95f);
    }

    private void releaseHexFocusIfOutside(double mx, double my) {
        if (hexInputWidget.isFocused()
                && (!layout.panelsVisible()
                || (layout.isUnifiedPanel() && unifiedStyleTabActive)
                || !scrolledLeftLayout().hexInput().contains(mx, my))) {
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
