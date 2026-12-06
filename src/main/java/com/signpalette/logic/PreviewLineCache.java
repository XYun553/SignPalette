package com.signpalette.logic;

import java.util.Arrays;
import java.util.List;
import java.util.function.Function;

/**
 * Per-line rich-text preview cache keyed by {@code (lineIndex, rawText)}.
 * <p>
 * Eliminates repeated {@link SignTextParser#parse(String)} scans and rich-component reconstructions
 * on steady render frames. Uses fast pointer equality ({@code ==}) before falling back to
 * {@link String#equals(Object)} so unchanged sign lines incur zero heap allocations.
 *
 * @param <T> rendered value built from parsed spans (e.g. Minecraft {@code Component})
 */
public final class PreviewLineCache<T> {

    public static final class Entry<T> {
        private String rawText;
        private List<SignTextParser.TextSpan> spans = List.of();
        private T value;
        private boolean populated;

        public String rawText() {
            return rawText;
        }

        public List<SignTextParser.TextSpan> spans() {
            return spans;
        }

        public T value() {
            return value;
        }

        public boolean isEmpty() {
            return spans.isEmpty();
        }
    }

    @SuppressWarnings("unchecked")
    private Entry<T>[] slots = new Entry[4];
    private int parseCount;
    private int revision;

    public PreviewLineCache() {
        for (int i = 0; i < slots.length; i++) {
            slots[i] = new Entry<>();
        }
    }

    /**
     * Returns the cached entry for {@code (lineIndex, rawText)}, invoking {@link SignTextParser#parse(String)}
     * and {@code valueBuilder} <strong>only</strong> when the text for that line index changed.
     */
    public Entry<T> getOrParse(int lineIndex, String rawText, Function<List<SignTextParser.TextSpan>, T> valueBuilder) {
        int safeIdx = Math.max(0, lineIndex);
        ensureCapacity(safeIdx + 1);
        String safeRaw = rawText == null ? "" : rawText;

        Entry<T> slot = slots[safeIdx];
        if (slot.populated && (slot.rawText == safeRaw || slot.rawText.equals(safeRaw))) {
            // Refresh string reference so subsequent frames hit the single-instruction == path
            slot.rawText = safeRaw;
            return slot;
        }

        List<SignTextParser.TextSpan> parsed = SignTextParser.parse(safeRaw);
        slot.rawText = safeRaw;
        slot.spans = parsed;
        slot.value = parsed.isEmpty() ? null : valueBuilder.apply(parsed);
        slot.populated = true;
        parseCount++;
        revision++;
        return slot;
    }

    /**
     * Total number of times {@link SignTextParser#parse(String)} was actually invoked due to cache misses.
     */
    public int getParseCount() {
        return parseCount;
    }

    /**
     * Monotonically increasing counter bumped whenever any cached line slot changes.
     */
    public int getRevision() {
        return revision;
    }

    /**
     * Clears all cached slots while keeping existing {@link Entry} objects for reuse.
     */
    public void invalidate() {
        for (Entry<T> slot : slots) {
            slot.populated = false;
            slot.rawText = null;
            slot.spans = List.of();
            slot.value = null;
        }
        revision++;
    }

    private void ensureCapacity(int needed) {
        if (needed <= slots.length) {
            return;
        }
        int oldLen = slots.length;
        slots = Arrays.copyOf(slots, needed);
        for (int i = oldLen; i < needed; i++) {
            slots[i] = new Entry<>();
        }
    }
}
