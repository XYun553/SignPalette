package com.signpalette.ui.widget;

import com.signpalette.logic.PreviewLineCache;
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
import java.util.function.Function;

/**
 * Top frosted-glass live rich-text preview bar rendered between the vanilla title and the sign board.
 * Hovering displays a full 4-line colored preview tooltip.
 * <p>
 * Backed by {@link PreviewLineCache} so steady-state rendering performs zero regex/parser scans and zero
 * {@link Component} allocations unless a sign line's raw text actually changes.
 */
public final class LivePreviewBar {

    private static final int DEFAULT_PREVIEW_COLOR = 0xF2FFFFFF;
    private static final String ELLIPSIS = "…";
    private static final Function<List<SignTextParser.TextSpan>, Component> COMPONENT_BUILDER = LivePreviewBar::buildRichComponent;

    private static final Component[] EMPTY_LINE_LABELS = {
            Component.translatable("signpalette.preview.empty", 1),
            Component.translatable("signpalette.preview.empty", 2),
            Component.translatable("signpalette.preview.empty", 3),
            Component.translatable("signpalette.preview.empty", 4)
    };
    private static final Component TIP_HEADER = Component.translatable("signpalette.tooltip.preview_header")
            .withStyle(Style.EMPTY.withColor(0xCCCCCC));
    private static final Component TIP_LINE_EMPTY = Component.translatable("signpalette.tooltip.preview_line_empty")
            .withStyle(Style.EMPTY.withColor(0x555A62).withItalic(true));
    private static final Style ACTIVE_MARKER_STYLE = Style.EMPTY.withColor(0xFFFFFF);
    private static final Style INACTIVE_MARKER_STYLE = Style.EMPTY.withColor(0x777777);
    private static final Style ACTIVE_PREFIX_STYLE = Style.EMPTY.withColor(0xB8C2CC);
    private static final Style INACTIVE_PREFIX_STYLE = Style.EMPTY.withColor(0x666E78);

    private final PreviewLineCache<Component> lineCache = new PreviewLineCache<>();

    // Cached pending-style placeholder for lines containing only format codes (no visible text yet)
    private String cachedPendingRaw;
    private Component cachedPendingComponent;

    // Cached 4-line hover tooltip (rebuilt only when lineCache revision or activeLine changes)
    private int cachedTooltipRevision = -1;
    private int cachedTooltipActiveLine = -1;
    private int cachedTooltipLineCount = -1;
    private List<Component> cachedTooltip;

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

        PreviewLineCache.Entry<Component> activeEntry = lineCache.getOrParse(safeLine, activeRaw, COMPONENT_BUILDER);

        graphics.enableScissor(clipLeft, rect.y() + 1, Math.max(clipLeft, clipRight), rect.bottom() - 1);
        if (!activeEntry.isEmpty()) {
            Component rich = activeEntry.value();
            int textW = font.width(rich);
            int availW = Math.max(1, clipRight - clipLeft);
            if (textW <= availW) {
                graphics.centeredText(font, rich, rect.centerX(), textY, DEFAULT_PREVIEW_COLOR);
            } else {
                // Show a soft leading ellipsis and keep the active trailing end visible with full rich styling
                int ellipsisW = font.width(ELLIPSIS);
                if (availW > ellipsisW + 10) {
                    graphics.text(font, ELLIPSIS, clipLeft, textY, 0x99FFFFFF, false);
                    int tailLeft = clipLeft + ellipsisW + 1;
                    graphics.enableScissor(tailLeft, rect.y() + 1, Math.max(tailLeft, clipRight), rect.bottom() - 1);
                    graphics.text(font, rich, clipRight - textW, textY, DEFAULT_PREVIEW_COLOR, true);
                    graphics.disableScissor();
                } else {
                    graphics.text(font, rich, clipRight - textW, textY, DEFAULT_PREVIEW_COLOR, true);
                }
            }
        } else {
            Component pending = getOrBuildPendingPlaceholder(activeRaw);
            if (pending != null) {
                graphics.centeredText(font, pending, rect.centerX(), textY, 0xCCFFFFFF);
            } else {
                Component empty = safeLine < EMPTY_LINE_LABELS.length
                        ? EMPTY_LINE_LABELS[safeLine]
                        : Component.translatable("signpalette.preview.empty", safeLine + 1);
                graphics.centeredText(font, empty, rect.centerX(), textY, 0x6EFFFFFF);
            }
        }
        graphics.disableScissor();

        if (rect.contains(mouseX, mouseY)) {
            graphics.setComponentTooltipForNextFrame(font, getOrBuildTooltip(lines, safeLine), mouseX, mouseY);
        }
    }

    private Component getOrBuildPendingPlaceholder(String activeRaw) {
        if (activeRaw.isEmpty()) {
            return null;
        }
        if (cachedPendingRaw == activeRaw || (cachedPendingRaw != null && cachedPendingRaw.equals(activeRaw))) {
            cachedPendingRaw = activeRaw;
            return cachedPendingComponent;
        }
        cachedPendingRaw = activeRaw;
        StylePanelWidget.ActiveStyles pending = StylePanelWidget.computeActiveStylesAtCursor(activeRaw, activeRaw.length());
        if (!pending.hasAny()) {
            cachedPendingComponent = null;
            return null;
        }
        Style pendingStyle = Style.EMPTY
                .withBold(pending.bold())
                .withItalic(pending.italic())
                .withUnderlined(pending.underlined())
                .withStrikethrough(pending.strikethrough());
        if (pending.rgbColor() != null) {
            pendingStyle = pendingStyle.withColor(TextColor.fromRgb(pending.rgbColor()));
        }
        cachedPendingComponent = Component.translatable("signpalette.preview.pending").withStyle(pendingStyle);
        return cachedPendingComponent;
    }

    private List<Component> getOrBuildTooltip(String[] lines, int safeLine) {
        // Ensure all lines are synced in lineCache first (O(1) pointer check on unchanged lines)
        for (int i = 0; i < lines.length; i++) {
            lineCache.getOrParse(i, lines[i], COMPONENT_BUILDER);
        }
        int rev = lineCache.getRevision();
        if (cachedTooltip != null
                && cachedTooltipRevision == rev
                && cachedTooltipActiveLine == safeLine
                && cachedTooltipLineCount == lines.length) {
            return cachedTooltip;
        }

        List<Component> tooltip = new ArrayList<>(lines.length + 1);
        tooltip.add(TIP_HEADER);
        for (int i = 0; i < lines.length; i++) {
            PreviewLineCache.Entry<Component> entry = lineCache.getOrParse(i, lines[i], COMPONENT_BUILDER);
            boolean active = (i == safeLine);
            MutableComponent row = Component.literal(active ? "▸ " : "  ")
                    .withStyle(active ? ACTIVE_MARKER_STYLE : INACTIVE_MARKER_STYLE)
                    .append(Component.translatable("signpalette.tooltip.preview_line_prefix", i + 1)
                            .withStyle(active ? ACTIVE_PREFIX_STYLE : INACTIVE_PREFIX_STYLE));
            if (entry.isEmpty()) {
                row.append(TIP_LINE_EMPTY);
            } else {
                row.append(entry.value());
            }
            tooltip.add(row);
        }
        cachedTooltip = tooltip;
        cachedTooltipRevision = rev;
        cachedTooltipActiveLine = safeLine;
        cachedTooltipLineCount = lines.length;
        return tooltip;
    }

    /**
     * Converts parsed {@link SignTextParser.TextSpan} runs into a Minecraft {@link MutableComponent}.
     */
    public static MutableComponent buildRichComponent(List<SignTextParser.TextSpan> spans) {
        MutableComponent root = Component.empty();
        for (int i = 0, n = spans.size(); i < n; i++) {
            SignTextParser.TextSpan span = spans.get(i);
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
