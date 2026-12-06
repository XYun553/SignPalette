package com.signpalette.ui.widget;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import com.signpalette.logic.ColorUtils;
import com.signpalette.ui.PaletteLayout;
import com.signpalette.ui.render.GlassRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.Util;

import java.util.Locale;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Row containing the active color preview swatch (hidden automatically in ultra-compact gradient mode),
 * editable 6-digit Hex box (with fixed {@code &#} prefix), and primary action button ("插入" / "应用渐变").
 */
public final class HexInputWidget {

    private static final String PREFIX = "&#";
    private static final int MAX_HEX_CHARS = 6;

    private static final Component BTN_INSERT = Component.translatable("signpalette.button.insert");
    private static final Component BTN_APPLY_GRADIENT = Component.translatable("signpalette.button.apply_gradient");
    private static final Component TIP_HEX_INPUT = Component.translatable("signpalette.tooltip.hex_input");
    private static final Component TIP_APPLY_GRADIENT = Component.translatable("signpalette.tooltip.apply_gradient");

    private String syncedHex = "eeaa6b";
    private String syncedHexUpper = "EEAA6B";
    private String buffer = "eeaa6b";
    private int cursorPos = 6;
    private int selectionAnchor = 6;
    private boolean focused;
    private boolean selectingWithMouse;
    private long blinkStartMillis = Util.getMillis();

    private float previewHoverAnim;
    private float inputHoverAnim;
    private float inputFocusAnim;
    private float actionHoverAnim;
    private float actionPressAnim;
    private boolean actionPressed;

    // Hover tooltip caches
    private int cachedPreviewTipRgb = -1;
    private boolean cachedPreviewTipGradient;
    private boolean cachedPreviewTipUpper;
    private Component cachedPreviewTip;

    private int cachedInsertTipRgb = -1;
    private boolean cachedInsertTipUpper;
    private Component cachedInsertTip;

    public boolean isFocused() {
        return focused;
    }

    public boolean isSelectingWithMouse() {
        return selectingWithMouse;
    }

    public void setFocused(boolean focus, boolean uppercaseHex) {
        if (this.focused == focus) {
            return;
        }
        this.focused = focus;
        this.selectingWithMouse = false;
        this.blinkStartMillis = Util.getMillis();
        if (!focus) {
            Optional<String> valid = ColorUtils.normalizeHex(buffer, uppercaseHex);
            if (valid.isPresent()) {
                setSyncedHexLower(valid.get().toLowerCase(Locale.ROOT));
                this.buffer = valid.get();
            } else {
                this.buffer = uppercaseHex ? syncedHexUpper : syncedHex;
            }
            this.cursorPos = buffer.length();
            this.selectionAnchor = cursorPos;
        }
    }

    /**
     * Synchronizes displayed text from the color picker when the user picks/drags a color externally.
     */
    public void syncFromRgb(int rgb, boolean uppercaseHex) {
        setSyncedHexLower(ColorUtils.rgbToHex(rgb, false));
        this.buffer = uppercaseHex ? syncedHexUpper : syncedHex;
        this.cursorPos = buffer.length();
        this.selectionAnchor = cursorPos;
    }

    public boolean mouseClicked(
            Font font,
            PaletteLayout.Rect previewRect,
            PaletteLayout.Rect inputRect,
            PaletteLayout.Rect actionRect,
            double mouseX,
            double mouseY,
            boolean doubleClick,
            boolean uppercaseHex,
            Runnable onAction
    ) {
        if (!previewRect.isEmpty() && previewRect.contains(mouseX, mouseY)) {
            setFocused(false, uppercaseHex);
            onAction.run();
            return true;
        }
        if (actionRect.contains(mouseX, mouseY)) {
            actionPressed = true;
            setFocused(false, uppercaseHex);
            onAction.run();
            return true;
        }
        if (inputRect.contains(mouseX, mouseY)) {
            this.focused = true;
            this.blinkStartMillis = Util.getMillis();
            if (doubleClick) {
                this.selectionAnchor = 0;
                this.cursorPos = buffer.length();
                this.selectingWithMouse = false;
            } else {
                int idx = indexAtMouseX(font, inputRect, mouseX);
                this.cursorPos = idx;
                this.selectionAnchor = idx;
                this.selectingWithMouse = true;
            }
            return true;
        }
        if (this.focused) {
            setFocused(false, uppercaseHex);
        }
        return false;
    }

    public void mouseDragged(Font font, PaletteLayout.Rect inputRect, double mouseX) {
        if (focused && selectingWithMouse) {
            this.cursorPos = indexAtMouseX(font, inputRect, mouseX);
            this.blinkStartMillis = Util.getMillis();
        }
    }

    public void mouseReleased() {
        this.selectingWithMouse = false;
        this.actionPressed = false;
    }

    public boolean keyPressed(
            Minecraft minecraft,
            KeyEvent event,
            boolean uppercaseHex,
            Consumer<Integer> onValidRgbEdited,
            Runnable onConfirmAction
    ) {
        if (!focused) {
            return false;
        }
        this.blinkStartMillis = Util.getMillis();

        if (event.isEscape()) {
            this.buffer = uppercaseHex ? syncedHexUpper : syncedHex;
            setFocused(false, uppercaseHex);
            return true;
        }
        if (event.isConfirmation()) {
            Optional<String> valid = ColorUtils.normalizeHex(buffer, uppercaseHex);
            if (valid.isPresent()) {
                setSyncedHexLower(valid.get().toLowerCase(Locale.ROOT));
                this.buffer = valid.get();
                onValidRgbEdited.accept(ColorUtils.hexToRgb(syncedHex));
                setFocused(false, uppercaseHex);
                onConfirmAction.run();
            } else {
                setFocused(false, uppercaseHex);
            }
            return true;
        }
        if (event.isSelectAll()) {
            selectionAnchor = 0;
            cursorPos = buffer.length();
            return true;
        }
        if (event.isCopy()) {
            String selected = getSelectedText();
            if (!selected.isEmpty()) {
                String copyText = selected.length() == MAX_HEX_CHARS ? PREFIX + selected : selected;
                minecraft.keyboardHandler.setClipboard(copyText);
            } else if (ColorUtils.isValidHex6(buffer)) {
                minecraft.keyboardHandler.setClipboard(PREFIX + formatCase(buffer, uppercaseHex));
            }
            return true;
        }
        if (event.isCut()) {
            String selected = getSelectedText();
            if (!selected.isEmpty()) {
                minecraft.keyboardHandler.setClipboard(selected);
                deleteSelection();
                notifyIfValid(onValidRgbEdited);
            }
            return true;
        }
        if (event.isPaste()) {
            String clip = minecraft.keyboardHandler.getClipboard();
            String cleaned = formatCase(ColorUtils.sanitizeHexInput(clip), uppercaseHex);
            if (!cleaned.isEmpty()) {
                if (cleaned.length() == MAX_HEX_CHARS && !hasSelection()) {
                    buffer = cleaned;
                    cursorPos = buffer.length();
                    selectionAnchor = cursorPos;
                } else {
                    replaceSelection(cleaned);
                }
                notifyIfValid(onValidRgbEdited);
            }
            return true;
        }

        int keycode = event.shortcutKey();
        boolean shift = event.hasShiftDown();
        if (event.isLeft()) {
            if (hasSelection() && !shift) {
                cursorPos = Math.min(cursorPos, selectionAnchor);
                selectionAnchor = cursorPos;
            } else {
                cursorPos = Math.max(0, cursorPos - 1);
                if (!shift) {
                    selectionAnchor = cursorPos;
                }
            }
            return true;
        }
        if (event.isRight()) {
            if (hasSelection() && !shift) {
                cursorPos = Math.max(cursorPos, selectionAnchor);
                selectionAnchor = cursorPos;
            } else {
                cursorPos = Math.min(buffer.length(), cursorPos + 1);
                if (!shift) {
                    selectionAnchor = cursorPos;
                }
            }
            return true;
        }
        if (keycode == InputConstants.KEYCODE_HOME) {
            cursorPos = 0;
            if (!shift) {
                selectionAnchor = 0;
            }
            return true;
        }
        if (keycode == InputConstants.KEYCODE_END) {
            cursorPos = buffer.length();
            if (!shift) {
                selectionAnchor = cursorPos;
            }
            return true;
        }
        if (keycode == InputConstants.KEYCODE_BACKSPACE) {
            if (hasSelection()) {
                deleteSelection();
            } else if (cursorPos > 0) {
                buffer = buffer.substring(0, cursorPos - 1) + buffer.substring(cursorPos);
                cursorPos--;
                selectionAnchor = cursorPos;
            }
            notifyIfValid(onValidRgbEdited);
            return true;
        }
        if (keycode == InputConstants.KEYCODE_DELETE) {
            if (hasSelection()) {
                deleteSelection();
            } else if (cursorPos < buffer.length()) {
                buffer = buffer.substring(0, cursorPos) + buffer.substring(cursorPos + 1);
            }
            notifyIfValid(onValidRgbEdited);
            return true;
        }

        // Consume all keyboard inputs while Hex box has focus so nothing leaks to the sign line
        return true;
    }

    public boolean charTyped(CharacterEvent event, boolean uppercaseHex, Consumer<Integer> onValidRgbEdited) {
        if (!focused) {
            return false;
        }
        int cp = event.codepoint();
        if (cp <= 0x7F) {
            char c = (char) cp;
            if (ColorUtils.isHexDigit(c)) {
                String ch = formatCase(String.valueOf(c), uppercaseHex);
                replaceSelection(ch);
                this.blinkStartMillis = Util.getMillis();
                notifyIfValid(onValidRgbEdited);
            }
        }
        return true;
    }

    public void render(
            GuiGraphicsExtractor graphics,
            Font font,
            GlassRenderer glass,
            PaletteLayout.Rect previewRect,
            PaletteLayout.Rect inputRect,
            PaletteLayout.Rect actionRect,
            int currentRgb,
            boolean gradientMode,
            boolean uppercaseHex,
            int mouseX,
            int mouseY,
            float dtSeconds
    ) {
        boolean previewHovered = !previewRect.isEmpty() && previewRect.contains(mouseX, mouseY);
        boolean inputHovered = inputRect.contains(mouseX, mouseY);
        boolean actionHovered = actionRect.contains(mouseX, mouseY);

        if (previewHovered || actionHovered) {
            graphics.requestCursor(CursorTypes.POINTING_HAND);
        } else if (inputHovered) {
            graphics.requestCursor(CursorTypes.IBEAM);
        }

        previewHoverAnim = GlassRenderer.approach(previewHoverAnim, previewHovered ? 1.0f : 0.0f, dtSeconds, 0.042f);
        inputHoverAnim = GlassRenderer.approach(inputHoverAnim, inputHovered ? 1.0f : 0.0f, dtSeconds, 0.042f);
        inputFocusAnim = GlassRenderer.approach(inputFocusAnim, focused ? 1.0f : 0.0f, dtSeconds, 0.038f);
        actionHoverAnim = GlassRenderer.approach(actionHoverAnim, actionHovered ? 1.0f : 0.0f, dtSeconds, 0.042f);
        actionPressAnim = GlassRenderer.approach(actionPressAnim, actionPressed ? 1.0f : 0.0f, dtSeconds, 0.03f);

        // 1. Optional active color preview swatch
        if (!previewRect.isEmpty()) {
            glass.drawSwatch(graphics, previewRect, GlassRenderer.RADIUS_SWATCH, currentRgb, previewHoverAnim, 0.0f, false);
            if (previewHovered) {
                graphics.setTooltipForNextFrame(font, getOrBuildPreviewTooltip(currentRgb, gradientMode, uppercaseHex), mouseX, mouseY);
            }
        }

        // 2. Editable recessed translucent glass Hex input
        boolean invalidPartial = focused && !ColorUtils.isValidHex6(buffer);
        int inputFill = ColorUtils.lerpArgb(0x2806080C, 0x420B0E14, Math.max(inputHoverAnim * 0.45f, inputFocusAnim));
        int idleBorder = ColorUtils.lerpArgb(0x24FFFFFF, 0x4EFFFFFF, inputHoverAnim);
        int activeBorder = invalidPartial ? 0xBAFF8A80 : 0xDCFFFFFF;
        int inputBorder = ColorUtils.lerpArgb(idleBorder, activeBorder, inputFocusAnim);
        glass.drawRoundedCard(graphics, inputRect, GlassRenderer.RADIUS_CONTROL, inputFill, inputBorder);

        int padX = inputRect.width() < 60 ? 3 : 4;
        int textX = inputRect.x() + padX;
        int textY = inputRect.y() + (inputRect.height() - font.lineHeight) / 2 + 1;
        int prefixW = font.width(PREFIX);
        int hexX = textX + prefixW;

        graphics.enableScissor(inputRect.x() + 2, inputRect.y() + 1, Math.max(inputRect.x() + 2, inputRect.right() - 2), inputRect.bottom() - 1);
        graphics.text(font, PREFIX, textX, textY, focused ? 0xA0FFFFFF : 0x70FFFFFF, false);

        if (focused && hasSelection()) {
            int s0 = Math.min(cursorPos, selectionAnchor);
            int s1 = Math.max(cursorPos, selectionAnchor);
            int x0 = hexX + font.width(buffer.substring(0, s0));
            int x1 = hexX + font.width(buffer.substring(0, s1));
            graphics.fill(x0, textY - 1, x1, textY + font.lineHeight, 0x4CFFFFFF);
        }

        String displayHex = focused ? buffer : (uppercaseHex ? syncedHexUpper : syncedHex);
        graphics.text(font, displayHex, hexX, textY, 0xF2FFFFFF, false);

        if (focused && ((Util.getMillis() - blinkStartMillis) / 500L) % 2L == 0L) {
            int caretX = hexX + font.width(buffer.substring(0, Math.min(cursorPos, buffer.length())));
            graphics.fill(caretX, textY - 1, caretX + 1, textY + font.lineHeight - 1, 0xF4FFFFFF);
        }
        graphics.disableScissor();

        if (inputHovered && !focused) {
            graphics.setTooltipForNextFrame(font, TIP_HEX_INPUT, mouseX, mouseY);
        }

        // 3. Primary pure-Chinese action button ("插入" in solid mode / "应用渐变" in gradient mode)
        glass.drawGlassButton(
                graphics,
                actionRect,
                GlassRenderer.RADIUS_CONTROL,
                actionHoverAnim,
                actionPressAnim,
                false,
                false,
                true,
                0.28f + actionHoverAnim * 0.14f
        );

        Component actionLabel = gradientMode ? BTN_APPLY_GRADIENT : BTN_INSERT;
        int labelY = actionRect.y() + (actionRect.height() - font.lineHeight) / 2 + 1;
        graphics.enableScissor(actionRect.x() + 1, actionRect.y() + 1, Math.max(actionRect.x() + 1, actionRect.right() - 1), actionRect.bottom() - 1);
        graphics.centeredText(font, actionLabel, actionRect.centerX(), labelY, 0xF7FFFFFF);
        graphics.disableScissor();

        if (actionHovered) {
            Component tip = gradientMode ? TIP_APPLY_GRADIENT : getOrBuildInsertTooltip(currentRgb, uppercaseHex);
            graphics.setTooltipForNextFrame(font, tip, mouseX, mouseY);
        }
    }

    private int indexAtMouseX(Font font, PaletteLayout.Rect inputRect, double mouseX) {
        int padX = inputRect.width() < 60 ? 3 : 4;
        int hexX = inputRect.x() + padX + font.width(PREFIX);
        double rel = mouseX - hexX;
        if (rel <= 0) {
            return 0;
        }
        for (int i = 0; i < buffer.length(); i++) {
            int wBefore = font.width(buffer.substring(0, i));
            int wAfter = font.width(buffer.substring(0, i + 1));
            if (rel < (wBefore + wAfter) * 0.5) {
                return i;
            }
        }
        return buffer.length();
    }

    private boolean hasSelection() {
        return cursorPos != selectionAnchor;
    }

    private String getSelectedText() {
        if (!hasSelection()) {
            return "";
        }
        int s0 = Math.min(cursorPos, selectionAnchor);
        int s1 = Math.max(cursorPos, selectionAnchor);
        return buffer.substring(s0, s1);
    }

    private void deleteSelection() {
        if (!hasSelection()) {
            return;
        }
        int s0 = Math.min(cursorPos, selectionAnchor);
        int s1 = Math.max(cursorPos, selectionAnchor);
        buffer = buffer.substring(0, s0) + buffer.substring(s1);
        cursorPos = s0;
        selectionAnchor = s0;
    }

    private void replaceSelection(String insert) {
        int s0 = Math.min(cursorPos, selectionAnchor);
        int s1 = Math.max(cursorPos, selectionAnchor);
        int available = MAX_HEX_CHARS - (buffer.length() - (s1 - s0));
        if (available <= 0) {
            return;
        }
        String clipped = insert.length() > available ? insert.substring(0, available) : insert;
        buffer = buffer.substring(0, s0) + clipped + buffer.substring(s1);
        cursorPos = s0 + clipped.length();
        selectionAnchor = cursorPos;
    }

    private void notifyIfValid(Consumer<Integer> onValidRgbEdited) {
        Optional<String> valid = ColorUtils.normalizeHex(buffer, false);
        if (valid.isPresent()) {
            setSyncedHexLower(valid.get());
            onValidRgbEdited.accept(ColorUtils.hexToRgb(syncedHex));
        }
    }

    private void setSyncedHexLower(String lower) {
        if (!lower.equals(this.syncedHex)) {
            this.syncedHex = lower;
            this.syncedHexUpper = lower.toUpperCase(Locale.ROOT);
        }
    }

    private Component getOrBuildPreviewTooltip(int rgb, boolean gradientMode, boolean uppercaseHex) {
        int masked = rgb & 0x00FFFFFF;
        if (cachedPreviewTip != null
                && cachedPreviewTipRgb == masked
                && cachedPreviewTipGradient == gradientMode
                && cachedPreviewTipUpper == uppercaseHex) {
            return cachedPreviewTip;
        }
        String code = PREFIX + ColorUtils.rgbToHex(masked, uppercaseHex);
        Component styled = Component.literal(code).withStyle(Style.EMPTY.withColor(PresetColorGrid.readableTooltipRgb(masked)));
        cachedPreviewTip = Component.translatable(
                gradientMode ? "signpalette.tooltip.current_gradient_slot" : "signpalette.tooltip.current_color",
                styled
        );
        cachedPreviewTipRgb = masked;
        cachedPreviewTipGradient = gradientMode;
        cachedPreviewTipUpper = uppercaseHex;
        return cachedPreviewTip;
    }

    private Component getOrBuildInsertTooltip(int rgb, boolean uppercaseHex) {
        int masked = rgb & 0x00FFFFFF;
        if (cachedInsertTip != null && cachedInsertTipRgb == masked && cachedInsertTipUpper == uppercaseHex) {
            return cachedInsertTip;
        }
        cachedInsertTip = Component.translatable("signpalette.tooltip.insert_color", PREFIX + ColorUtils.rgbToHex(masked, uppercaseHex));
        cachedInsertTipRgb = masked;
        cachedInsertTipUpper = uppercaseHex;
        return cachedInsertTip;
    }

    private static String formatCase(String hex, boolean uppercase) {
        return uppercase ? hex.toUpperCase(Locale.ROOT) : hex.toLowerCase(Locale.ROOT);
    }
}
