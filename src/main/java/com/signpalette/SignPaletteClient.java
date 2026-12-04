package com.signpalette;

import com.signpalette.config.SignPaletteConfig;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;

/**
 * Client-only Fabric entrypoint for SignPalette.
 */
public final class SignPaletteClient implements ClientModInitializer {

    public static final String MOD_ID = "signpalette";
    public static final Logger LOGGER = LoggerFactory.getLogger("SignPalette");

    private static SignPaletteConfig config;

    @Override
    public void onInitializeClient() {
        Path configPath = FabricLoader.getInstance().getConfigDir().resolve(SignPaletteConfig.FILE_NAME);
        config = SignPaletteConfig.load(configPath);
        LOGGER.info("SignPalette initialized (config: {}).", configPath.getFileName());
    }

    /**
     * Returns the active client configuration, loading lazily if accessed before entrypoint completion.
     */
    public static SignPaletteConfig getConfig() {
        if (config == null) {
            Path configPath = FabricLoader.getInstance().getConfigDir().resolve(SignPaletteConfig.FILE_NAME);
            config = SignPaletteConfig.load(configPath);
        }
        return config;
    }
}
