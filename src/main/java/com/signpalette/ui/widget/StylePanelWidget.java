package com.signpalette.ui.widget;

import com.mojang.blaze3d.platform.cursor.CursorTypes;
import com.signpalette.logic.ColorUtils;
import com.signpalette.logic.FormatCodeEngine;
import com.signpalette.logic.SignTextParser;
import com.signpalette.ui.PaletteLayout;
import com.signpalette.ui.render.GlassRenderer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.Util;

import java.util.List;
import java.util.function.Consumer;

/**
 * Refactored right-side liquid-frosted-glass panel organized into 3 airy 2-column sections:
 * <ol>
 *   <li><b>文本样式</b>: 2×2 grid ({@code 加粗 | 斜体}, {@code 下划线 | 删除线}) + 2-column row ({@code 乱码特效 | 重置样式}).</li>
 *   <li><b>内容复制</b>: 2-column row ({@code 复制本行 | 复制全文}) with 1.5s {@code 已复制 ✓} highlight feedback.</li>
 *   <li><b>快捷操作</b>: 2-column row ({@code 文字居中 | 清除格式}) + full-width frosted glass toggle ({@code 格式记忆}).</li>
 * </ol>
 */
public final class StylePanelWidget {

    private static final long COPY_FEEDBACK_MS = 1500L;
    private static final long CENTER_FEEDBACK_MS = 1200L;
    private static final long COPY_FADE_OUT_MS = 280L;

    private static final Component HEADER_STYLES = Component.translatable("signpalette.panel.styles");
    private static final Component HEADER_COPY = Component.translatable("signpalette.section.copy");
    private static final Component HEADER_ACTIONS = Component.translatable("signpalette.section.actions");
    private static final Component BTN_COPIED = Component.translatable("signpalette.button.copied");
    private static final Component BTN_COPY_LINE = Component.translatable("signpalette.button.copy_line");
    private static final Component BTN_COPY_ALL = Component.translatable("signpalette.button.copy_all");
    private static final Component BTN_CENTER_TEXT = Component.translatable("signpalette.button.center_text");
    private static final Component BTN_CENTERED = Component.translatable("signpalette.button.centered");
    private static final Component BTN_CLEAR_LINE = Component.translatable("signpalette.button.clear_line");
    private static final Component BTN_FORMAT_MEMORY = Component.translatable("signpalette.button.format_memory");
    private static final Component TIP_COPY_LINE = Component.translatable("signpalette.tooltip.copy_line");
    private static final Component TIP_COPY_ALL = Component.translatable("signpalette.tooltip.copy_all");
    private static final Component TIP_CENTER_TEXT = Component.translatable("signpalette.tooltip.center_text");
    private static final Component TIP_CENTER_TEXT_EMPTY = Component.translatable("signpalette.tooltip.center_text_empty");
    private static final Component TIP_CLEAR_LINE = Component.translatable("signpalette.tooltip.clear_line");
    private static final Component TIP_CLEAR_LINE_EMPTY = Component.translatable("signpalette.tooltip.clear_line_empty");
    private static final Component TIP_MEMORY_OFF = Component.translatable("signpalette.tooltip.format_memory_off");
    private static final Component TIP_MEMORY_WAITING = Component.translatable("signpalette.tooltip.format_memory_waiting");

    private static final ActiveStyles EMPTY_STYLES = new ActiveStyles(null, false, false, false, false, false);

    public record StyleEntry(char code, Component label, Component tooltip) {
        private static StyleEntry of(char code, String labelKey, String tooltipKey, Style labelStyle) {
            return new StyleEntry(
                    code,
                    Component.translatable(labelKey).withStyle(labelStyle),
                    Component.translatable(tooltipKey)
            );
        }
    }

    private static final List<StyleEntry> ENTRIES = List.of(
            StyleEntry.of('l', "signpalette.style.bold", "signpalette.tooltip.style.bold",
                    Style.EMPTY.withBold(true)),
            StyleEntry.of('o', "signpalette.style.italic", "signpalette.tooltip.style.italic",
                    Style.EMPTY.withItalic(true)),
            StyleEntry.of('n', "signpalette.style.underline", "signpalette.tooltip.style.underline",
                    Style.EMPTY.withUnderlined(true)),
            StyleEntry.of('m', "signpalette.style.strikethrough", "signpalette.tooltip.style.strikethrough",
                    Style.EMPTY.withStrikethrough(true)),
            StyleEntry.of('k', "signpalette.style.obfuscated", "signpalette.tooltip.style.obfuscated",
                    Style.EMPTY),
            StyleEntry.of('r', "signpalette.style.reset", "signpalette.tooltip.style.reset",
                    Style.EMPTY)
    );

    // Cached active-style and format-code presence per (line, cursorPos)
    private String cachedLineForStyles;
    private int cachedCursorForStyles = Integer.MIN_VALUE;
    private ActiveStyles cachedActiveStyles = EMPTY_STYLES;
    private String cachedLineForHasCodes;
    private boolean cachedHasCodes;

    private final float[] styleHover = new float[ENTRIES.size()];
    private final float[] stylePress = new float[ENTRIES.size()];

    private float copyLineHover;
    private float copyLinePress;
    private float copyLineGlow;
    private long copyLineUntilMs;

    private float copyAllHover;
    private float copyAllPress;
    private float copyAllGlow;
    private long copyAllUntilMs;

    private float centerHover;
    private float centerPress;
    private float centerGlow;
    private long centerUntilMs;

    private float clearHover;
    private float clearPress;

    private float memoryHover;
    private float memoryPress;
    private float memorySwitchAnim;
    private boolean memoryAnimInitialized;

    private int pressedStyleIndex = -1;
    private boolean copyLinePressed;
    private boolean copyAllPressed;
    private boolean centerPressed;
    private boolean clearPressed;
    private boolean memoryPressed;

    // Cached dynamic tooltip for active format memory (zero allocation per frame)
    private String cachedMemoryTipFormat;
    private Component cachedMemoryTipActive;

    public void triggerCopyLineFeedback() {
        this.copyLineUntilMs = Util.getMillis() + COPY_FEEDBACK_MS;
    }

    public void triggerCopyAllFeedback() {
        this.copyAllUntilMs = Util.getMillis() + COPY_FEEDBACK_MS;
    }

    public void triggerCenterFeedback() {
        this.centerUntilMs = Util.getMillis() + CENTER_FEEDBACK_MS;
    }

    public boolean mouseClicked(
            PaletteLayout layout,
            double mouseX,
            double mouseY,
            Consumer<Character> onStyleClicked,
            Runnable onCopyLine,
            Runnable onCopyAll,
            Runnable onCenterText,
            Runnable onClearLine,
            Runnable onToggleMemory
    ) {
        PaletteLayout.Rect[] buttons = layout.styleButtons();
        for (int i = 0; i < ENTRIES.size() && i < buttons.length; i++) {
            if (buttons[i].contains(mouseX, mouseY)) {
                pressedStyleIndex = i;
                onStyleClicked.accept(ENTRIES.get(i).code());
                return true;
            }
        }
        if (layout.copyLineButton().contains(mouseX, mouseY)) {
            copyLinePressed = true;
            onCopyLine.run();
            return true;
        }
        if (layout.copyAllButton().contains(mouseX, mouseY)) {
            copyAllPressed = true;
            onCopyAll.run();
            return true;
        }
        if (layout.centerTextButton().contains(mouseX, mouseY)) {
            centerPressed = true;
            onCenterText.run();
            return true;
        }
        if (layout.clearLineButton().contains(mouseX, mouseY)) {
            clearPressed = true;
            onClearLine.run();
            return true;
        }
        if (layout.formatMemoryButton().contains(mouseX, mouseY)) {
            memoryPressed = true;
            onToggleMemory.run();
            return true;
        }
        return false;
    }

    public void mouseReleased() {
        pressedStyleIndex = -1;
        copyLinePressed = false;
        copyAllPressed = false;
        centerPressed = false;
        clearPressed = false;
        memoryPressed = false;
    }

    public void render(
            GuiGraphicsExtractor graphics,
            Font font,
            GlassRenderer glass,
            PaletteLayout layout,
            String[] messages,
            String currentLine,
            int cursorPos,
            boolean memoryEnabled,
            String rememberedFormat,
            int mouseX,
            int mouseY,
            float dtSeconds
    ) {
        if (layout.styleButtons().length == 0 || layout.styleButtons()[0].isEmpty()) {
            return;
        }
        int headerX = layout.styleButtons()[0].x() + 1;
        int divX = layout.styleButtons()[0].x();
        int divW = layout.styleButtons()[1].right() - divX;
        long nowMs = Util.getMillis();

        // --- Section 1: 文本样式 ---
        graphics.text(font, HEADER_STYLES, headerX, layout.styleHeaderY(), 0x99FFFFFF, false);

        ActiveStyles active = getCachedActiveStyles(currentLine, cursorPos);
        PaletteLayout.Rect[] buttons = layout.styleButtons();
        for (int i = 0; i < ENTRIES.size() && i < buttons.length; i++) {
            StyleEntry entry = ENTRIES.get(i);
            PaletteLayout.Rect rect = buttons[i];
            boolean hovered = rect.contains(mouseX, mouseY);
            if (hovered) {
                graphics.requestCursor(CursorTypes.POINTING_HAND);
            }

            styleHover[i] = GlassRenderer.approach(styleHover[i], hovered ? 1.0f : 0.0f, dtSeconds, 0.042f);
            stylePress[i] = GlassRenderer.approach(stylePress[i], pressedStyleIndex == i ? 1.0f : 0.0f, dtSeconds, 0.03f);

            boolean isActive = switch (entry.code()) {
                case 'l' -> active.bold();
                case 'o' -> active.italic();
                case 'n' -> active.underlined();
                case 'm' -> active.strikethrough();
                case 'k' -> active.obfuscated();
                default -> false;
            };

            // Unified pure translucent glass (zero muddy brown-red bg or red dots on Reset)
            glass.drawGlassButton(
                    graphics,
                    rect,
                    GlassRenderer.RADIUS_CONTROL,
                    styleHover[i],
                    stylePress[i],
                    isActive,
                    false,
                    true,
                    0.0f
            );

            int textColor = isActive ? 0xFFFFFFFF : (hovered ? 0xFAFFFFFF : 0xEBFFFFFF);
            drawCenteredClipped(graphics, font, rect, entry.label(), textColor);

            if (hovered) {
                graphics.setTooltipForNextFrame(font, entry.tooltip(), mouseX, mouseY);
            }
        }

        glass.drawHairlineDivider(graphics, divX, layout.divider1Y(), divW, 0x24);

        // --- Section 2: 内容复制 ---
        graphics.text(font, HEADER_COPY, headerX, layout.copyHeaderY(), 0x99FFFFFF, false);

        PaletteLayout.Rect copyLineRect = layout.copyLineButton();
        boolean copyLineHovered = copyLineRect.contains(mouseX, mouseY);
        if (copyLineHovered) {
            graphics.requestCursor(CursorTypes.POINTING_HAND);
        }
        boolean lineCopied = nowMs < copyLineUntilMs;
        float lineGlowTarget = computeFeedbackTarget(nowMs, copyLineUntilMs);
        copyLineHover = GlassRenderer.approach(copyLineHover, copyLineHovered ? 1.0f : 0.0f, dtSeconds, 0.042f);
        copyLinePress = GlassRenderer.approach(copyLinePress, copyLinePressed ? 1.0f : 0.0f, dtSeconds, 0.03f);
        copyLineGlow = GlassRenderer.approach(copyLineGlow, lineGlowTarget, dtSeconds, 0.038f);

        glass.drawGlassButton(
                graphics,
                copyLineRect,
                GlassRenderer.RADIUS_CONTROL,
                copyLineHover,
                copyLinePress,
                false,
                false,
                true,
                copyLineGlow
        );
        drawCenteredClipped(graphics, font, copyLineRect, lineCopied ? BTN_COPIED : BTN_COPY_LINE, lineCopied ? 0xFFFFFFFF : 0xEBFFFFFF);
        if (copyLineHovered) {
            graphics.setTooltipForNextFrame(font, TIP_COPY_LINE, mouseX, mouseY);
        }

        PaletteLayout.Rect copyAllRect = layout.copyAllButton();
        boolean copyAllHovered = copyAllRect.contains(mouseX, mouseY);
        if (copyAllHovered) {
            graphics.requestCursor(CursorTypes.POINTING_HAND);
        }
        boolean allCopied = nowMs < copyAllUntilMs;
        float allGlowTarget = computeFeedbackTarget(nowMs, copyAllUntilMs);
        copyAllHover = GlassRenderer.approach(copyAllHover, copyAllHovered ? 1.0f : 0.0f, dtSeconds, 0.042f);
        copyAllPress = GlassRenderer.approach(copyAllPress, copyAllPressed ? 1.0f : 0.0f, dtSeconds, 0.03f);
        copyAllGlow = GlassRenderer.approach(copyAllGlow, allGlowTarget, dtSeconds, 0.038f);

        glass.drawGlassButton(
                graphics,
                copyAllRect,
                GlassRenderer.RADIUS_CONTROL,
                copyAllHover,
                copyAllPress,
                false,
                false,
                true,
                copyAllGlow
        );
        drawCenteredClipped(graphics, font, copyAllRect, allCopied ? BTN_COPIED : BTN_COPY_ALL, allCopied ? 0xFFFFFFFF : 0xEBFFFFFF);
        if (copyAllHovered) {
            graphics.setTooltipForNextFrame(font, TIP_COPY_ALL, mouseX, mouseY);
        }

        glass.drawHairlineDivider(graphics, divX, layout.divider2Y(), divW, 0x20);

        // --- Section 3: 快捷操作 (文字居中 | 清除格式, lighter visual weight) ---
        graphics.text(font, HEADER_ACTIONS, headerX, layout.actionHeaderY(), 0x7EFFFFFF, false);

        boolean hasAnyText = hasAnyContent(messages);
        PaletteLayout.Rect centerRect = layout.centerTextButton();
        boolean centerHovered = centerRect.contains(mouseX, mouseY);
        if (centerHovered) {
            graphics.requestCursor(hasAnyText ? CursorTypes.POINTING_HAND : CursorTypes.ARROW);
        }
        boolean centeredNow = nowMs < centerUntilMs;
        float centerGlowTarget = computeFeedbackTarget(nowMs, centerUntilMs);
        centerHover = GlassRenderer.approach(centerHover, (centerHovered && hasAnyText) ? 1.0f : 0.0f, dtSeconds, 0.042f);
        centerPress = GlassRenderer.approach(centerPress, centerPressed ? 1.0f : 0.0f, dtSeconds, 0.03f);
        centerGlow = GlassRenderer.approach(centerGlow, centerGlowTarget, dtSeconds, 0.038f);

        glass.drawGlassButton(
                graphics,
                centerRect,
                GlassRenderer.RADIUS_CONTROL,
                centerHover,
                centerPress,
                false,
                true,
                hasAnyText,
                centerGlow
        );
        drawCenteredClipped(
                graphics,
                font,
                centerRect,
                centeredNow ? BTN_CENTERED : BTN_CENTER_TEXT,
                centeredNow ? 0xFFFFFFFF : (hasAnyText ? (centerHovered ? 0xF5FFFFFF : 0xD4FFFFFF) : 0x5EFFFFFF)
        );
        if (centerHovered) {
            graphics.setTooltipForNextFrame(font, hasAnyText ? TIP_CENTER_TEXT : TIP_CENTER_TEXT_EMPTY, mouseX, mouseY);
        }

        boolean hasCodes = getCachedHasCodes(currentLine);
        PaletteLayout.Rect clearRect = layout.clearLineButton();
        boolean clearHovered = clearRect.contains(mouseX, mouseY);
        if (clearHovered) {
            graphics.requestCursor(hasCodes ? CursorTypes.POINTING_HAND : CursorTypes.ARROW);
        }
        clearHover = GlassRenderer.approach(clearHover, (clearHovered && hasCodes) ? 1.0f : 0.0f, dtSeconds, 0.042f);
        clearPress = GlassRenderer.approach(clearPress, clearPressed ? 1.0f : 0.0f, dtSeconds, 0.03f);

        glass.drawGlassButton(
                graphics,
                clearRect,
                GlassRenderer.RADIUS_CONTROL,
                clearHover,
                clearPress,
                false,
                true,
                hasCodes,
                0.0f
        );
        drawCenteredClipped(
                graphics,
                font,
                clearRect,
                BTN_CLEAR_LINE,
                hasCodes ? (clearHovered ? 0xF5FFFFFF : 0xD4FFFFFF) : 0x5EFFFFFF
        );
        if (clearHovered) {
            graphics.setTooltipForNextFrame(font, hasCodes ? TIP_CLEAR_LINE : TIP_CLEAR_LINE_EMPTY, mouseX, mouseY);
        }

        // Full-width frosted-glass Format Memory toggle row (格式记忆 + active color dot + sliding glass switch)
        PaletteLayout.Rect memRect = layout.formatMemoryButton();
        if (!memRect.isEmpty()) {
            boolean memHovered = memRect.contains(mouseX, mouseY);
            if (memHovered) {
                graphics.requestCursor(CursorTypes.POINTING_HAND);
            }
            float switchTarget = memoryEnabled ? 1.0f : 0.0f;
            if (!memoryAnimInitialized) {
                memorySwitchAnim = switchTarget;
                memoryAnimInitialized = true;
            } else {
                memorySwitchAnim = GlassRenderer.approach(memorySwitchAnim, switchTarget, dtSeconds, 0.04f);
            }
            memoryHover = GlassRenderer.approach(memoryHover, memHovered ? 1.0f : 0.0f, dtSeconds, 0.042f);
            memoryPress = GlassRenderer.approach(memoryPress, memoryPressed ? 1.0f : 0.0f, dtSeconds, 0.03f);

            glass.drawGlassButton(
                    graphics,
                    memRect,
                    GlassRenderer.RADIUS_CONTROL,
                    memoryHover,
                    memoryPress,
                    memoryEnabled,
                    true,
                    true,
                    memorySwitchAnim * 0.22f
            );

            int padX = memRect.width() < 108 ? 4 : 6;
            int dotSize = memRect.height() >= 18 ? 7 : 6;
            int dotX = memRect.x() + padX;
            int dotY = memRect.y() + (memRect.height() - dotSize) / 2;

            String safeFormat = rememberedFormat == null ? "" : rememberedFormat;
            int formatRgb = FormatCodeEngine.extractFormatColorRgb(safeFormat);
            int dotFill;
            int dotBorder;
            if (memoryEnabled && formatRgb >= 0) {
                dotFill = 0xFF000000 | formatRgb;
                dotBorder = 0xA8FFFFFF;
            } else if (memoryEnabled && !safeFormat.isEmpty()) {
                dotFill = 0xCCFFFFFF;
                dotBorder = 0xE8FFFFFF;
            } else if (memoryEnabled) {
                dotFill = 0x26FFFFFF;
                dotBorder = 0x80FFFFFF;
            } else {
                dotFill = 0x16FFFFFF;
                dotBorder = 0x3AFFFFFF;
            }
            glass.drawRoundedFill(graphics, dotX, dotY, dotSize, dotSize, GlassRenderer.RADIUS_SWATCH, dotFill);
            glass.drawRoundedBorder(graphics, dotX, dotY, dotSize, dotSize, GlassRenderer.RADIUS_SWATCH, dotBorder);

            int switchW = memRect.height() >= 18 ? 22 : 18;
            int switchH = memRect.height() >= 18 ? 11 : 9;
            int switchX = memRect.right() - padX - switchW;
            int switchY = memRect.y() + (memRect.height() - switchH) / 2;
            int trackRadius = Math.min(GlassRenderer.RADIUS_CONTROL, Math.max(2, switchH / 2));
            int trackFill = ColorUtils.lerpArgb(0x3406080C, 0x44FFFFFF, memorySwitchAnim);
            int trackBorder = ColorUtils.lerpArgb(0x34FFFFFF, 0xAAFFFFFF, memorySwitchAnim);
            glass.drawRoundedFill(graphics, switchX, switchY, switchW, switchH, trackRadius, trackFill);
            glass.drawRoundedBorder(graphics, switchX, switchY, switchW, switchH, trackRadius, trackBorder);

            int thumbSize = Math.max(4, switchH - 4);
            int thumbTravel = Math.max(0, switchW - 4 - thumbSize);
            int thumbX = switchX + 2 + Math.round(thumbTravel * memorySwitchAnim);
            int thumbY = switchY + 2;
            int thumbFill = ColorUtils.lerpArgb(0x9AFFFFFF, 0xFAFFFFFF, memorySwitchAnim);
            glass.drawRoundedFill(graphics, thumbX, thumbY, thumbSize, thumbSize, GlassRenderer.RADIUS_SWATCH, thumbFill);

            int labelX = dotX + dotSize + (memRect.width() < 108 ? 3 : 5);
            int labelRight = Math.max(labelX, switchX - 3);
            int labelY = memRect.y() + (memRect.height() - font.lineHeight) / 2 + 1;
            int labelColor = memoryEnabled ? 0xFAFFFFFF : (memHovered ? 0xF0FFFFFF : 0xD2FFFFFF);
            graphics.enableScissor(labelX, memRect.y() + 1, labelRight, memRect.bottom() - 1);
            graphics.text(font, BTN_FORMAT_MEMORY, labelX, labelY, labelColor, false);
            graphics.disableScissor();

            if (memHovered) {
                graphics.setTooltipForNextFrame(font, getOrBuildMemoryTooltip(memoryEnabled, safeFormat, formatRgb), mouseX, mouseY);
            }
        }
    }

    private Component getOrBuildMemoryTooltip(boolean enabled, String rememberedFormat, int formatRgb) {
        if (!enabled) {
            return TIP_MEMORY_OFF;
        }
        if (rememberedFormat.isEmpty()) {
            return TIP_MEMORY_WAITING;
        }
        if (cachedMemoryTipActive != null && rememberedFormat.equals(cachedMemoryTipFormat)) {
            return cachedMemoryTipActive;
        }
        int badgeRgb = formatRgb >= 0 ? PresetColorGrid.readableTooltipRgb(formatRgb) : 0xF2F2F2;
        Component styledCode = Component.literal(rememberedFormat).withStyle(Style.EMPTY.withColor(badgeRgb));
        cachedMemoryTipFormat = rememberedFormat;
        cachedMemoryTipActive = Component.translatable("signpalette.tooltip.format_memory_on", styledCode);
        return cachedMemoryTipActive;
    }

    private static boolean hasAnyContent(String[] messages) {
        if (messages == null) {
            return false;
        }
        for (int i = 0; i < messages.length; i++) {
            String line = messages[i];
            if (line != null && !line.isBlank()) {
                return true;
            }
        }
        return false;
    }

    private static float computeFeedbackTarget(long nowMs, long untilMs) {
        if (nowMs >= untilMs) {
            return 0.0f;
        }
        long remaining = untilMs - nowMs;
        if (remaining < COPY_FADE_OUT_MS) {
            return remaining / (float) COPY_FADE_OUT_MS;
        }
        return 1.0f;
    }

    private static void drawCenteredClipped(
            GuiGraphicsExtractor graphics,
            Font font,
            PaletteLayout.Rect rect,
            Component text,
            int color
    ) {
        int textY = rect.y() + (rect.height() - font.lineHeight) / 2 + 1;
        graphics.enableScissor(rect.x() + 1, rect.y() + 1, Math.max(rect.x() + 1, rect.right() - 1), rect.bottom() - 1);
        graphics.centeredText(font, text, rect.centerX(), textY, color);
        graphics.disableScissor();
    }

    public record ActiveStyles(
            Integer rgbColor,
            boolean bold,
            boolean italic,
            boolean underlined,
            boolean strikethrough,
            boolean obfuscated
    ) {
        public boolean hasAny() {
            return rgbColor != null || bold || italic || underlined || strikethrough || obfuscated;
        }
    }

    private ActiveStyles getCachedActiveStyles(String raw, int cursorPos) {
        String safe = raw == null ? "" : raw;
        if (cachedCursorForStyles == cursorPos
                && (cachedLineForStyles == safe || (cachedLineForStyles != null && cachedLineForStyles.equals(safe)))) {
            cachedLineForStyles = safe;
            return cachedActiveStyles;
        }
        cachedLineForStyles = safe;
        cachedCursorForStyles = cursorPos;
        cachedActiveStyles = computeActiveStylesAtCursor(safe, cursorPos);
        return cachedActiveStyles;
    }

    private boolean getCachedHasCodes(String raw) {
        String safe = raw == null ? "" : raw;
        if (cachedLineForHasCodes == safe || (cachedLineForHasCodes != null && cachedLineForHasCodes.equals(safe))) {
            cachedLineForHasCodes = safe;
            return cachedHasCodes;
        }
        cachedLineForHasCodes = safe;
        cachedHasCodes = SignTextParser.hasFormatCodes(safe);
        return cachedHasCodes;
    }

    /**
     * Evaluates the effective color and formatting state at {@code cursorPos} following Minecraft rules.
     */
    public static ActiveStyles computeActiveStylesAtCursor(String raw, int cursorPos) {
        if (raw == null || raw.isEmpty()) {
            return EMPTY_STYLES;
        }
        int limit = Math.max(0, Math.min(cursorPos, raw.length()));
        Integer color = null;
        boolean bold = false;
        boolean italic = false;
        boolean underlined = false;
        boolean strikethrough = false;
        boolean obfuscated = false;

        int i = 0;
        while (i < limit) {
            if (i + 8 <= limit && SignTextParser.isHexCodeAt(raw, i)) {
                color = ColorUtils.parseHex6At(raw, i + 2);
                bold = false;
                italic = false;
                underlined = false;
                strikethrough = false;
                obfuscated = false;
                i += 8;
            } else if (i + 2 <= limit && SignTextParser.isLegacyColorCodeAt(raw, i)) {
                color = SignTextParser.legacyColorRgb(raw.charAt(i + 1));
                bold = false;
                italic = false;
                underlined = false;
                strikethrough = false;
                obfuscated = false;
                i += 2;
            } else if (i + 2 <= limit && SignTextParser.isStyleCodeAt(raw, i)) {
                switch (Character.toLowerCase(raw.charAt(i + 1))) {
                    case 'l' -> bold = true;
                    case 'o' -> italic = true;
                    case 'n' -> underlined = true;
                    case 'm' -> strikethrough = true;
                    case 'k' -> obfuscated = true;
                    default -> {
                    }
                }
                i += 2;
            } else if (i + 2 <= limit && SignTextParser.isResetCodeAt(raw, i)) {
                color = null;
                bold = false;
                italic = false;
                underlined = false;
                strikethrough = false;
                obfuscated = false;
                i += 2;
            } else {
                i++;
            }
        }
        return new ActiveStyles(color, bold, italic, underlined, strikethrough, obfuscated);
    }
}
