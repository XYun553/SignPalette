package com.signpalette.ui.widget;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import com.signpalette.logic.ColorUtils;
import com.signpalette.ui.PaletteLayout;
import com.signpalette.ui.render.GlassRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.font.TextFieldHelper;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.Util;

import java.util.Locale;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Row containing the active color preview swatch, editable 6-digit Hex box (with fixed {@code &#} prefix),
 * and pure-Chinese "插入" button.
 */
public final class HexInputWidget {

    private static final String PREFIX = "&#";
    private static final int MAX_HEX_CHARS = 6;

    private String syncedHex = "eeaa6b";
    private String buffer = "eeaa6b";
    private int cursorPos = 6;
    private int selectionAnchor = 6;
    private boolean focused;
    private boolean selectingWithMouse;
    private long blinkStartMillis = Util.getMillis();

    private float previewHoverAnim;
    private float inputHoverAnim;
    private float inputFocusAnim;
    private float insertHoverAnim;
    private float insertPressAnim;
    private boolean insertPressed;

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
            // Revert incomplete input back to the current valid picker hex
            Optional<String> valid = ColorUtils.normalizeHex(buffer, uppercaseHex);
            if (valid.isPresent()) {
                this.syncedHex = valid.get().toLowerCase(Locale.ROOT);
                this.buffer = valid.get();
            } else {
                this.buffer = formatCase(syncedHex, uppercaseHex);
            }
            this.cursorPos = buffer.length();
            this.selectionAnchor = cursorPos;
        }
    }

    /**
     * Synchronizes displayed text from the color picker when the user picks/drags a color externally.
     */
    public void syncFromRgb(int rgb, boolean uppercaseHex) {
        this.syncedHex = ColorUtils.rgbToHex(rgb, false);
        this.buffer = formatCase(syncedHex, uppercaseHex);
        this.cursorPos = buffer.length();
        this.selectionAnchor = cursorPos;
    }

    public boolean mouseClicked(
            Font font,
            PaletteLayout.Rect previewRect,
            PaletteLayout.Rect inputRect,
            PaletteLayout.Rect insertRect,
            double mouseX,
            double mouseY,
            boolean doubleClick,
            boolean uppercaseHex,
            Runnable onInsert
    ) {
        if (previewRect.contains(mouseX, mouseY)) {
            setFocused(false, uppercaseHex);
            onInsert.run();
            return true;
        }
        if (insertRect.contains(mouseX, mouseY)) {
            insertPressed = true;
            setFocused(false, uppercaseHex);
            onInsert.run();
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
        this.insertPressed = false;
    }

    public boolean keyPressed(
            Minecraft minecraft,
            KeyEvent event,
            boolean uppercaseHex,
            Consumer<Integer> onValidRgbEdited,
            Runnable onConfirmInsert
    ) {
        if (!focused) {
            return false;
        }
        this.blinkStartMillis = Util.getMillis();

        if (event.isEscape()) {
            this.buffer = formatCase(syncedHex, uppercaseHex);
            setFocused(false, uppercaseHex);
            return true;
        }
        if (event.isConfirmation()) {
            Optional<String> valid = ColorUtils.normalizeHex(buffer, uppercaseHex);
            if (valid.isPresent()) {
                this.syncedHex = valid.get().toLowerCase(Locale.ROOT);
                this.buffer = valid.get();
                onValidRgbEdited.accept(ColorUtils.hexToRgb(syncedHex));
                setFocused(false, uppercaseHex);
                onConfirmInsert.run();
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
                TextFieldHelper.setClipboardContents(minecraft, copyText);
            } else if (ColorUtils.isValidHex6(buffer)) {
                TextFieldHelper.setClipboardContents(minecraft, PREFIX + formatCase(buffer, uppercaseHex));
            }
            return true;
        }
        if (event.isCut()) {
            String selected = getSelectedText();
            if (!selected.isEmpty()) {
                TextFieldHelper.setClipboardContents(minecraft, selected);
                deleteSelection();
                notifyIfValid(onValidRgbEdited);
            }
            return true;
        }
        if (event.isPaste()) {
            String clip = TextFieldHelper.getClipboardContents(minecraft);
            String cleaned = formatCase(ColorUtils.sanitizeHexInput(clip), uppercaseHex);
            if (!cleaned.isEmpty()) {
                if (cleaned.length() == MAX_HEX_CHARS && !hasSelection()) {
                    // Pasting a full 6-digit color replaces the whole box cleanly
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

        int key = event.key();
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
        if (key == InputConstants.KEY_HOME) {
            cursorPos = 0;
            if (!shift) {
                selectionAnchor = 0;
            }
            return true;
        }
        if (key == InputConstants.KEY_END) {
            cursorPos = buffer.length();
            if (!shift) {
                selectionAnchor = cursorPos;
            }
            return true;
        }
        if (key == InputConstants.KEY_BACKSPACE) {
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
        if (key == InputConstants.KEY_DELETE) {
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
            // Silently ignore '&' and '#' so users typing "&#eeaa6b" directly get seamless input
        }
        return true;
    }

    public void render(
            GuiGraphicsExtractor graphics,
            Font font,
            GlassRenderer glass,
            PaletteLayout.Rect previewRect,
            PaletteLayout.Rect inputRect,
            PaletteLayout.Rect insertRect,
            int currentRgb,
            boolean uppercaseHex,
            int mouseX,
            int mouseY,
            float dtSeconds
    ) {
        boolean previewHovered = previewRect.contains(mouseX, mouseY);
        boolean inputHovered = inputRect.contains(mouseX, mouseY);
        boolean insertHovered = insertRect.contains(mouseX, mouseY);

        if (previewHovered || insertHovered) {
            graphics.requestCursor(CursorTypes.POINTING_HAND);
        } else if (inputHovered) {
            graphics.requestCursor(CursorTypes.IBEAM);
        }

        previewHoverAnim = GlassRenderer.approach(previewHoverAnim, previewHovered ? 1.0f : 0.0f, dtSeconds, 0.042f);
        inputHoverAnim = GlassRenderer.approach(inputHoverAnim, inputHovered ? 1.0f : 0.0f, dtSeconds, 0.042f);
        inputFocusAnim = GlassRenderer.approach(inputFocusAnim, focused ? 1.0f : 0.0f, dtSeconds, 0.038f);
        insertHoverAnim = GlassRenderer.approach(insertHoverAnim, insertHovered ? 1.0f : 0.0f, dtSeconds, 0.042f);
        insertPressAnim = GlassRenderer.approach(insertPressAnim, insertPressed ? 1.0f : 0.0f, dtSeconds, 0.03f);

        // 1. Current color preview swatch
        glass.drawSwatch(graphics, previewRect, GlassRenderer.RADIUS_SWATCH, currentRgb, previewHoverAnim, 0.0f, false);
        if (previewHovered) {
            String code = PREFIX + ColorUtils.rgbToHex(currentRgb, uppercaseHex);
            Component tip = Component.translatable(
                    "signpalette.tooltip.current_color",
                    Component.literal(code).withStyle(Style.EMPTY.withColor(PresetColorGrid.readableTooltipRgb(currentRgb)))
            );
            graphics.setTooltipForNextFrame(font, tip, mouseX, mouseY);
        }

        // 2. Editable Hex box
        boolean invalidPartial = focused && !ColorUtils.isValidHex6(buffer);
        int inputFill = ColorUtils.lerpArgb(0x1E0A0C10, 0x36101319, Math.max(inputHoverAnim * 0.5f, inputFocusAnim));
        int idleBorder = ColorUtils.lerpArgb(0x26FFFFFF, 0x4CFFFFFF, inputHoverAnim);
        int activeBorder = invalidPartial ? 0xB8FF7675 : 0xD2FFFFFF;
        int inputBorder = ColorUtils.lerpArgb(idleBorder, activeBorder, inputFocusAnim);
        glass.drawRoundedCard(graphics, inputRect, GlassRenderer.RADIUS_CONTROL, inputFill, inputBorder);

        int padX = 4;
        int textX = inputRect.x() + padX;
        int textY = inputRect.y() + (inputRect.height() - font.lineHeight) / 2 + 1;
        int prefixW = font.width(PREFIX);
        int hexX = textX + prefixW;

        graphics.enableScissor(inputRect.x() + 2, inputRect.y() + 1, inputRect.right() - 2, inputRect.bottom() - 1);
        graphics.text(font, PREFIX, textX, textY, focused ? 0x99FFFFFF : 0x72FFFFFF, false);

        if (focused && hasSelection()) {
            int s0 = Math.min(cursorPos, selectionAnchor);
            int s1 = Math.max(cursorPos, selectionAnchor);
            int x0 = hexX + font.width(buffer.substring(0, s0));
            int x1 = hexX + font.width(buffer.substring(0, s1));
            graphics.fill(x0, textY - 1, x1, textY + font.lineHeight, 0x5588B4FF);
        }

        String displayHex = focused ? buffer : formatCase(syncedHex, uppercaseHex);
        graphics.text(font, displayHex, hexX, textY, 0xF2FFFFFF, false);

        if (focused && ((Util.getMillis() - blinkStartMillis) / 500L) % 2L == 0L) {
            int caretX = hexX + font.width(buffer.substring(0, Math.min(cursorPos, buffer.length())));
            graphics.fill(caretX, textY - 1, caretX + 1, textY + font.lineHeight - 1, 0xF2FFFFFF);
        }
        graphics.disableScissor();

        if (inputHovered && !focused) {
            graphics.setTooltipForNextFrame(font, Component.translatable("signpalette.tooltip.hex_input"), mouseX, mouseY);
        }

        // 3. Pure-Chinese "插入" button
        int btnFill = ColorUtils.lerpArgb(0x28FFFFFF, 0x44FFFFFF, insertHoverAnim);
        btnFill = ColorUtils.lerpArgb(btnFill, 0x18FFFFFF, insertPressAnim);
        int btnBorder = ColorUtils.lerpArgb(0x3DFFFFFF, 0x8AFFFFFF, insertHoverAnim);
        glass.drawRoundedCard(graphics, insertRect, GlassRenderer.RADIUS_CONTROL, btnFill, btnBorder);

        Component insertLabel = Component.translatable("signpalette.button.insert");
        int labelY = insertRect.y() + (insertRect.height() - font.lineHeight) / 2 + 1;
        graphics.centeredText(font, insertLabel, insertRect.centerX(), labelY, 0xF5FFFFFF);

        if (insertHovered) {
            String code = PREFIX + ColorUtils.rgbToHex(currentRgb, uppercaseHex);
            graphics.setTooltipForNextFrame(
                    font,
                    Component.translatable("signpalette.tooltip.insert_color", code),
                    mouseX,
                    mouseY
            );
        }
    }

    private int indexAtMouseX(Font font, PaletteLayout.Rect inputRect, double mouseX) {
        int hexX = inputRect.x() + 4 + font.width(PREFIX);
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
            this.syncedHex = valid.get();
            onValidRgbEdited.accept(ColorUtils.hexToRgb(syncedHex));
        }
    }

    private static String formatCase(String hex, boolean uppercase) {
        return uppercase ? hex.toUpperCase(Locale.ROOT) : hex.toLowerCase(Locale.ROOT);
    }
}
