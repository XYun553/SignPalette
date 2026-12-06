package com.signpalette.ui.widget;

import com.signpalette.logic.SignTextParser;
import com.signpalette.ui.PaletteLayout;
import com.signpalette.ui.render.GlassRenderer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;

import java.util.ArrayList;
import java.util.List;

/**
 * Top frosted-glass live rich-text preview bar rendered between the vanilla title and the sign board.
 * Hovering displays a full 4-line colored preview tooltip.
 */
public final class LivePreviewBar {

    private static final int DEFAULT_PREVIEW_COLOR = 0xF2FFFFFF;

    public void render(
            GuiGraphicsExtractor graphics,
            Font font,
            GlassRenderer glass,
            PaletteLayout.Rect rect,
            String[] lines,
            int activeLineIndex,
            int mouseX,
            int mouseY
    ) {
        if (rect.width() <= 0 || rect.height() <= 0 || lines == null || lines.length == 0) {
            return;
        }
        int safeLine = Math.max(0, Math.min(activeLineIndex, lines.length - 1));
        String activeRaw = lines[safeLine] == null ? "" : lines[safeLine];

        glass.drawGlassPanel(graphics, GlassRenderer.PanelSlot.PREVIEW_BAR, rect, GlassRenderer.RADIUS_SEGMENT);

        int padX = rect.width() < 120 ? 4 : 6;
        int clipLeft = rect.x() + padX;
        int clipRight = rect.right() - padX;
        int textY = rect.y() + (rect.height() - font.lineHeight) / 2 + 1;

        List<SignTextParser.TextSpan> spans = SignTextParser.parse(activeRaw);

        graphics.enableScissor(clipLeft, rect.y() + 1, Math.max(clipLeft, clipRight), rect.bottom() - 1);
        if (!spans.isEmpty()) {
            Component rich = buildRichComponent(spans);
            int textW = font.width(rich);
            int availW = Math.max(1, clipRight - clipLeft);
            if (textW <= availW) {
                graphics.centeredText(font, rich, rect.centerX(), textY, DEFAULT_PREVIEW_COLOR);
            } else {
                // Show a soft leading ellipsis and keep the active trailing end visible with full rich styling
                String ellipsis = "…";
                int ellipsisW = font.width(ellipsis);
                if (availW > ellipsisW + 10) {
                    graphics.text(font, ellipsis, clipLeft, textY, 0x99FFFFFF, false);
                    int tailLeft = clipLeft + ellipsisW + 1;
                    graphics.enableScissor(tailLeft, rect.y() + 1, Math.max(tailLeft, clipRight), rect.bottom() - 1);
                    graphics.text(font, rich, clipRight - textW, textY, DEFAULT_PREVIEW_COLOR, true);
                    graphics.disableScissor();
                } else {
                    graphics.text(font, rich, clipRight - textW, textY, DEFAULT_PREVIEW_COLOR, true);
                }
            }
        } else {
            StylePanelWidget.ActiveStyles pending = StylePanelWidget.computeActiveStylesAtCursor(activeRaw, activeRaw.length());
            if (pending.hasAny()) {
                Style pendingStyle = Style.EMPTY
                        .withBold(pending.bold())
                        .withItalic(pending.italic())
                        .withUnderlined(pending.underlined())
                        .withStrikethrough(pending.strikethrough());
                if (pending.rgbColor() != null) {
                    pendingStyle = pendingStyle.withColor(TextColor.fromRgb(pending.rgbColor()));
                }
                Component placeholder = Component.translatable("signpalette.preview.pending").withStyle(pendingStyle);
                graphics.centeredText(font, placeholder, rect.centerX(), textY, 0xCCFFFFFF);
            } else {
                Component empty = Component.translatable("signpalette.preview.empty", safeLine + 1);
                graphics.centeredText(font, empty, rect.centerX(), textY, 0x6EFFFFFF);
            }
        }
        graphics.disableScissor();

        if (rect.contains(mouseX, mouseY)) {
            List<Component> tooltip = new ArrayList<>(lines.length + 1);
            tooltip.add(Component.translatable("signpalette.tooltip.preview_header")
                    .withStyle(Style.EMPTY.withColor(0xCCCCCC)));
            for (int i = 0; i < lines.length; i++) {
                String lineRaw = lines[i] == null ? "" : lines[i];
                List<SignTextParser.TextSpan> lineSpans = SignTextParser.parse(lineRaw);
                String marker = (i == safeLine) ? "▸ " : "  ";
                MutableComponent row = Component.literal(marker)
                        .withStyle(Style.EMPTY.withColor(i == safeLine ? 0xFFFFFF : 0x777777))
                        .append(Component.translatable("signpalette.tooltip.preview_line_prefix", i + 1)
                                .withStyle(Style.EMPTY.withColor(i == safeLine ? 0xB8C2CC : 0x666E78)));
                if (lineSpans.isEmpty()) {
                    row.append(Component.translatable("signpalette.tooltip.preview_line_empty")
                            .withStyle(Style.EMPTY.withColor(0x555A62).withItalic(true)));
                } else {
                    row.append(buildRichComponent(lineSpans));
                }
                tooltip.add(row);
            }
            graphics.setComponentTooltipForNextFrame(font, tooltip, mouseX, mouseY);
        }
    }

    /**
     * Converts parsed {@link SignTextParser.TextSpan} runs into a Minecraft {@link MutableComponent}.
     */
    public static MutableComponent buildRichComponent(List<SignTextParser.TextSpan> spans) {
        MutableComponent root = Component.empty();
        for (SignTextParser.TextSpan span : spans) {
            Style style = Style.EMPTY
                    .withBold(span.bold())
                    .withItalic(span.italic())
                    .withUnderlined(span.underlined())
                    .withStrikethrough(span.strikethrough())
                    .withObfuscated(span.obfuscated());
            if (span.rgbColor() != null) {
                style = style.withColor(TextColor.fromRgb(span.rgbColor()));
            }
            root.append(Component.literal(span.text()).withStyle(style));
        }
        return root;
    }
}
