package com.signpalette;

import com.signpalette.config.SignPaletteConfig;
import com.signpalette.ui.render.PaletteTextureCache;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;

/**
 * Client-only Fabric entrypoint for SignPalette.
 * Loads {@code signpalette.json} once into memory on startup and tears down global
 * persistent GPU textures + flushes pending async config writes cleanly on client exit.
 */
public final class SignPaletteClient implements ClientModInitializer {

    public static final String MOD_ID = "signpalette";
    public static final Logger LOGGER = LoggerFactory.getLogger("SignPalette");

    private static SignPaletteConfig config;

    @Override
    public void onInitializeClient() {
        Path configPath = FabricLoader.getInstance().getConfigDir().resolve(SignPaletteConfig.FILE_NAME);
        config = SignPaletteConfig.load(configPath);
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
            PaletteTextureCache.getInstance().releaseAll();
            if (config != null) {
                config.flushSync();
            }
        });
        LOGGER.info("SignPalette initialized (config: {}).", configPath.getFileName());
    }

    /**
     * Returns the in-memory cached client configuration (loaded once during {@link #onInitializeClient()}).
     */
    public static SignPaletteConfig getConfig() {
        if (config == null) {
            Path configPath = FabricLoader.getInstance().getConfigDir().resolve(SignPaletteConfig.FILE_NAME);
            config = SignPaletteConfig.load(configPath);
        }
        return config;
    }
}
