package com.signpalette.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.signpalette.logic.ColorUtils;
import com.signpalette.logic.GradientEngine;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Client configuration persisted as UTF-8 JSON at {@code config/signpalette.json}.
 * <p>
 * Loaded once during client initialization and cached in memory — opening a sign never touches disk.
 * Runtime edits persist via {@link #saveAsync()} using a debounced single background daemon thread
 * so color selection, dragging, and panel toggling never block the render thread.
 * Corrupted or partial files safely fall back to default values without crashing the game.
 */
public final class SignPaletteConfig {

    public static final String FILE_NAME = "signpalette.json";
    public static final int MAX_RECENT_COLORS = 8;
    public static final String DEFAULT_PRIMARY_HEX = "eeaa6b";
    public static final long DEFAULT_SAVE_DEBOUNCE_MS = 300L;

    private static final List<String> DEFAULT_RECENT_COLORS = List.of("eeaa6b", "ff6b6b", "54a0ff");
    private static final Logger LOGGER = LoggerFactory.getLogger("SignPalette");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private static final ScheduledExecutorService IO_EXECUTOR = Executors.newSingleThreadScheduledExecutor(runnable -> {
        Thread thread = new Thread(runnable, "SignPalette-Config-IO");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY + 1);
        return thread;
    });

    private boolean uppercaseHex = false;
    private boolean livePreviewBar = true;
    private boolean dragUpdatesExistingColor = true;
    private boolean smartStyleOrder = true;
    private boolean ignoreFormatCodesInLineWidth = true;
    private boolean panelCollapsed = false;
    private boolean rememberFormat = false;
    private String gradientStartColor = GradientEngine.DEFAULT_START_HEX;
    private String gradientEndColor = GradientEngine.DEFAULT_END_HEX;
    private List<String> recentColors = new ArrayList<>(DEFAULT_RECENT_COLORS);
    private transient List<String> unmodifiableRecentColors = Collections.unmodifiableList(recentColors);

    private transient Path backingPath;
    private transient long debounceDelayMs = DEFAULT_SAVE_DEBOUNCE_MS;
    private transient boolean dirty;
    private transient ScheduledFuture<?> pendingSaveTask;
    private transient Future<?> activeFlushFuture;
    private final transient AtomicInteger asyncWriteCount = new AtomicInteger();

    public SignPaletteConfig() {
    }

    /**
     * Creates a fresh default configuration bound to the given path (may be null for in-memory use).
     */
    public static SignPaletteConfig createDefault(Path path) {
        SignPaletteConfig config = new SignPaletteConfig();
        config.backingPath = path;
        return config;
    }

    /**
     * Loads configuration from {@code path}, creating defaults when missing, or falling back safely on error.
     * Should be invoked only once during client startup, never on sign screen open.
     */
    public static SignPaletteConfig load(Path path) {
        if (path == null) {
            return createDefault(null);
        }
        if (!Files.exists(path)) {
            SignPaletteConfig defaults = createDefault(path);
            defaults.save();
            return defaults;
        }
        try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            RawConfig raw = GSON.fromJson(reader, RawConfig.class);
            if (raw == null) {
                LOGGER.warn("SignPalette config at {} was empty; falling back to defaults.", path);
                return createDefault(path);
            }
            SignPaletteConfig config = createDefault(path);
            if (raw.uppercaseHex != null) {
                config.uppercaseHex = raw.uppercaseHex;
            }
            if (raw.livePreviewBar != null) {
                config.livePreviewBar = raw.livePreviewBar;
            }
            if (raw.dragUpdatesExistingColor != null) {
                config.dragUpdatesExistingColor = raw.dragUpdatesExistingColor;
            }
            if (raw.smartStyleOrder != null) {
                config.smartStyleOrder = raw.smartStyleOrder;
            }
            if (raw.ignoreFormatCodesInLineWidth != null) {
                config.ignoreFormatCodesInLineWidth = raw.ignoreFormatCodesInLineWidth;
            }
            if (raw.panelCollapsed != null) {
                config.panelCollapsed = raw.panelCollapsed;
            }
            if (raw.rememberFormat != null) {
                config.rememberFormat = raw.rememberFormat;
            }
            if (raw.gradientStartColor != null) {
                ColorUtils.normalizeHex(raw.gradientStartColor, false)
                        .ifPresent(hex -> config.gradientStartColor = hex);
            }
            if (raw.gradientEndColor != null) {
                ColorUtils.normalizeHex(raw.gradientEndColor, false)
                        .ifPresent(hex -> config.gradientEndColor = hex);
            }
            if (raw.recentColors != null) {
                config.recentColors = sanitizeRecentColors(raw.recentColors);
                config.unmodifiableRecentColors = Collections.unmodifiableList(config.recentColors);
            }
            config.dirty = false;
            return config;
        } catch (IOException | RuntimeException ex) {
            LOGGER.warn("Failed to read SignPalette config at {}; falling back to defaults.", path, ex);
            return createDefault(path);
        }
    }

    /**
     * Configures the debounce window (in milliseconds) used by {@link #saveAsync()}.
     */
    public synchronized void setDebounceDelayMs(long delayMs) {
        this.debounceDelayMs = Math.max(0L, delayMs);
    }

    /**
     * Returns whether in-memory fields have unsaved modifications.
     */
    public synchronized boolean isDirty() {
        return dirty;
    }

    /**
     * Marks this configuration as modified without triggering immediate I/O.
     */
    public synchronized void markDirty() {
        this.dirty = true;
    }

    /**
     * Number of background writes completed by the async I/O worker for this instance.
     */
    public int getAsyncWriteCount() {
        return asyncWriteCount.get();
    }

    /**
     * Synchronously persists this configuration to its backing file if present.
     * Prefer {@link #saveAsync()} on the render thread.
     */
    public void save() {
        Path target;
        RawConfig snapshot;
        synchronized (this) {
            target = this.backingPath;
            if (target == null) {
                this.dirty = false;
                return;
            }
            cancelPendingTaskLocked();
            snapshot = captureSnapshotLocked();
            this.dirty = false;
        }
        writeSnapshot(target, snapshot);
    }

    /**
     * Schedules a debounced asynchronous write on the background daemon thread if {@code dirty} is true.
     * Rapid bursts of updates are coalesced into a single atomic file replacement with zero render-thread blocking.
     */
    public synchronized void saveAsync() {
        if (backingPath == null || !dirty) {
            return;
        }
        cancelPendingTaskLocked();
        pendingSaveTask = IO_EXECUTOR.schedule(this::runBackgroundWriteIfDirty, debounceDelayMs, TimeUnit.MILLISECONDS);
    }

    /**
     * If dirty (e.g. when closing the sign edit screen), cancels any pending debounce timer and submits
     * an immediate non-blocking write on the background daemon thread.
     */
    public synchronized void flushAsyncIfDirty() {
        if (backingPath == null || !dirty) {
            return;
        }
        cancelPendingTaskLocked();
        activeFlushFuture = IO_EXECUTOR.submit(this::runBackgroundWriteIfDirty);
    }

    /**
     * Waits briefly for any dirty changes or in-flight async writes to reach disk (used on client shutdown and tests).
     */
    public void flushSync() {
        Future<?> toWait;
        synchronized (this) {
            if (backingPath == null) {
                dirty = false;
                return;
            }
            if (dirty) {
                cancelPendingTaskLocked();
                activeFlushFuture = IO_EXECUTOR.submit(this::runBackgroundWriteIfDirty);
            }
            toWait = activeFlushFuture != null ? activeFlushFuture : pendingSaveTask;
        }
        if (toWait != null) {
            try {
                toWait.get(3L, TimeUnit.SECONDS);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            } catch (ExecutionException | TimeoutException | RuntimeException ex) {
                LOGGER.warn("Timed out or failed while flushing SignPalette config asynchronously.", ex);
            }
        }
    }

    /**
     * Synchronously persists this configuration to {@code targetPath} using UTF-8 encoding.
     */
    public void saveTo(Path targetPath) {
        if (targetPath == null) {
            return;
        }
        RawConfig snapshot;
        synchronized (this) {
            snapshot = captureSnapshotLocked();
        }
        writeSnapshot(targetPath, snapshot);
    }

    private void runBackgroundWriteIfDirty() {
        Path target;
        RawConfig snapshot;
        synchronized (this) {
            if (backingPath == null || !dirty) {
                return;
            }
            target = this.backingPath;
            snapshot = captureSnapshotLocked();
            this.dirty = false;
        }
        writeSnapshot(target, snapshot);
        asyncWriteCount.incrementAndGet();
    }

    private void cancelPendingTaskLocked() {
        if (pendingSaveTask != null && !pendingSaveTask.isDone()) {
            pendingSaveTask.cancel(false);
        }
        pendingSaveTask = null;
    }

    private RawConfig captureSnapshotLocked() {
        RawConfig raw = new RawConfig();
        raw.uppercaseHex = this.uppercaseHex;
        raw.livePreviewBar = this.livePreviewBar;
        raw.dragUpdatesExistingColor = this.dragUpdatesExistingColor;
        raw.smartStyleOrder = this.smartStyleOrder;
        raw.ignoreFormatCodesInLineWidth = this.ignoreFormatCodesInLineWidth;
        raw.panelCollapsed = this.panelCollapsed;
        raw.rememberFormat = this.rememberFormat;
        raw.gradientStartColor = this.gradientStartColor;
        raw.gradientEndColor = this.gradientEndColor;
        raw.recentColors = new ArrayList<>(this.recentColors);
        return raw;
    }

    private static void writeSnapshot(Path targetPath, RawConfig raw) {
        try {
            Path parent = targetPath.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Path temp = targetPath.resolveSibling(targetPath.getFileName() + ".tmp");
            try (Writer writer = Files.newBufferedWriter(temp, StandardCharsets.UTF_8)) {
                GSON.toJson(raw, writer);
            }
            try {
                Files.move(temp, targetPath, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException atomicUnsupported) {
                Files.move(temp, targetPath, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException ex) {
            LOGGER.warn("Failed to save SignPalette config to {}.", targetPath, ex);
        }
    }

    /**
     * Records a hex color at the front of the LRU recent-colors list (deduplicated, capped at {@value #MAX_RECENT_COLORS}).
     *
     * @return {@code true} if the list changed
     */
    public synchronized boolean recordRecentColor(String rawHex) {
        Optional<String> normalizedOpt = ColorUtils.normalizeHex(rawHex, false);
        if (normalizedOpt.isEmpty()) {
            return false;
        }
        String normalized = normalizedOpt.get();
        if (!recentColors.isEmpty() && recentColors.getFirst().equals(normalized)) {
            return false;
        }
        recentColors.remove(normalized);
        recentColors.addFirst(normalized);
        while (recentColors.size() > MAX_RECENT_COLORS) {
            recentColors.removeLast();
        }
        dirty = true;
        return true;
    }

    /**
     * Returns the most recently used valid hex color, or {@value #DEFAULT_PRIMARY_HEX} if empty.
     */
    public synchronized String getInitialHex() {
        return recentColors.isEmpty() ? DEFAULT_PRIMARY_HEX : recentColors.getFirst();
    }

    public boolean isUppercaseHex() {
        return uppercaseHex;
    }

    public synchronized void setUppercaseHex(boolean uppercaseHex) {
        if (this.uppercaseHex != uppercaseHex) {
            this.uppercaseHex = uppercaseHex;
            this.dirty = true;
        }
    }

    public boolean isLivePreviewBar() {
        return livePreviewBar;
    }

    public synchronized void setLivePreviewBar(boolean livePreviewBar) {
        if (this.livePreviewBar != livePreviewBar) {
            this.livePreviewBar = livePreviewBar;
            this.dirty = true;
        }
    }

    public boolean isDragUpdatesExistingColor() {
        return dragUpdatesExistingColor;
    }

    public synchronized void setDragUpdatesExistingColor(boolean dragUpdatesExistingColor) {
        if (this.dragUpdatesExistingColor != dragUpdatesExistingColor) {
            this.dragUpdatesExistingColor = dragUpdatesExistingColor;
            this.dirty = true;
        }
    }

    public boolean isSmartStyleOrder() {
        return smartStyleOrder;
    }

    public synchronized void setSmartStyleOrder(boolean smartStyleOrder) {
        if (this.smartStyleOrder != smartStyleOrder) {
            this.smartStyleOrder = smartStyleOrder;
            this.dirty = true;
        }
    }

    public boolean isIgnoreFormatCodesInLineWidth() {
        return ignoreFormatCodesInLineWidth;
    }

    public synchronized void setIgnoreFormatCodesInLineWidth(boolean ignoreFormatCodesInLineWidth) {
        if (this.ignoreFormatCodesInLineWidth != ignoreFormatCodesInLineWidth) {
            this.ignoreFormatCodesInLineWidth = ignoreFormatCodesInLineWidth;
            this.dirty = true;
        }
    }

    public boolean isPanelCollapsed() {
        return panelCollapsed;
    }

    public synchronized void setPanelCollapsed(boolean panelCollapsed) {
        if (this.panelCollapsed != panelCollapsed) {
            this.panelCollapsed = panelCollapsed;
            this.dirty = true;
        }
    }

    public boolean isRememberFormat() {
        return rememberFormat;
    }

    public synchronized void setRememberFormat(boolean rememberFormat) {
        if (this.rememberFormat != rememberFormat) {
            this.rememberFormat = rememberFormat;
            this.dirty = true;
        }
    }

    public String getGradientStartColor() {
        return gradientStartColor;
    }

    public synchronized void setGradientStartColor(String rawHex) {
        ColorUtils.normalizeHex(rawHex, false).ifPresent(hex -> {
            if (!Objects.equals(this.gradientStartColor, hex)) {
                this.gradientStartColor = hex;
                this.dirty = true;
            }
        });
    }

    public String getGradientEndColor() {
        return gradientEndColor;
    }

    public synchronized void setGradientEndColor(String rawHex) {
        ColorUtils.normalizeHex(rawHex, false).ifPresent(hex -> {
            if (!Objects.equals(this.gradientEndColor, hex)) {
                this.gradientEndColor = hex;
                this.dirty = true;
            }
        });
    }

    /**
     * Returns a cached unmodifiable view over the recent colors list (zero allocation per render frame).
     */
    public List<String> getRecentColors() {
        return unmodifiableRecentColors;
    }

    private static List<String> sanitizeRecentColors(List<String> input) {
        List<String> result = new ArrayList<>(MAX_RECENT_COLORS);
        for (String entry : input) {
            Optional<String> normalized = ColorUtils.normalizeHex(entry, false);
            if (normalized.isPresent() && !result.contains(normalized.get())) {
                result.add(normalized.get());
                if (result.size() >= MAX_RECENT_COLORS) {
                    break;
                }
            }
        }
        return result;
    }

    private static final class RawConfig {
        Boolean uppercaseHex;
        Boolean livePreviewBar;
        Boolean dragUpdatesExistingColor;
        Boolean smartStyleOrder;
        Boolean ignoreFormatCodesInLineWidth;
        Boolean panelCollapsed;
        Boolean rememberFormat;
        String gradientStartColor;
        String gradientEndColor;
        List<String> recentColors;
    }
}
