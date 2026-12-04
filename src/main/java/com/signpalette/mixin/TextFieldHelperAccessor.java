package com.signpalette.mixin;

import net.minecraft.client.gui.font.TextFieldHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.function.Predicate;

/**
 * Exposes {@link TextFieldHelper}'s line-validation predicate so SignPalette can measure
 * visible sign line width after stripping format codes without altering sent packet payloads.
 */
@Mixin(TextFieldHelper.class)
public interface TextFieldHelperAccessor {

    @Accessor("stringValidator")
    Predicate<String> signpalette$getStringValidator();

    @Mutable
    @Accessor("stringValidator")
    void signpalette$setStringValidator(Predicate<String> validator);
}
