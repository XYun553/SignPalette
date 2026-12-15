package com.signpalette.mixin;

import com.signpalette.SignPaletteClient;
import com.signpalette.logic.FormatCodeEngine;
import com.signpalette.logic.SignTextParser;
import com.signpalette.ui.PaletteLayout;
import com.signpalette.ui.SignPaletteController;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.font.TextFieldHelper;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractSignEditScreen;
import net.minecraft.client.gui.screens.inventory.HangingSignEditScreen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.PreeditEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;
import java.util.function.Predicate;

/**
 * Lightweight hook into {@link AbstractSignEditScreen}, covering both {@code SignEditScreen}
 * and {@code HangingSignEditScreen}. All rendering and interaction logic lives in {@link SignPaletteController}.
 */
@Mixin(AbstractSignEditScreen.class)
public abstract class AbstractSignEditScreenMixin extends Screen implements SignPaletteController.SignScreenBridge {

    @Shadow
    @Final
    protected SignBlockEntity sign;

    @Shadow
    @Final
    private String[] messages;

    @Shadow
    private int line;

    @Shadow
    private long cursorBlinkStartTime;

    @Shadow
    @Final
    private TextFieldHelper signField;

    @Shadow
    private void setMessage(String message) {
        throw new AssertionError();
    }

    @Unique
    private SignPaletteController signpalette$controller;

    @Unique
    private boolean signpalette$validatorWrapped;

    @Unique
    private PaletteLayout.Rect signpalette$cachedBottomBounds;

    @Unique
    private boolean signpalette$suppressStateSync;

    protected AbstractSignEditScreenMixin(Component title) {
        super(title);
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void signpalette$onInit(CallbackInfo ci) {
        if (this.signField != null && !this.signpalette$validatorWrapped) {
            TextFieldHelperAccessor accessor = (TextFieldHelperAccessor) this.signField;
            Predicate<String> vanillaValidator = accessor.signpalette$getStringValidator();
            accessor.signpalette$setStringValidator(candidate -> signpalette$validateLine(candidate, vanillaValidator));
            this.signpalette$validatorWrapped = true;
        }

        if (this.signpalette$controller == null) {
            this.signpalette$controller = new SignPaletteController(
                    this.minecraft,
                    SignPaletteClient.getConfig(),
                    this
            );
        }
        this.signpalette$controller.updateLayout(this.width, this.height);
    }

    @ModifyArg(
            method = "extractRenderState",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;centeredText(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;III)V"
            ),
            index = 3
    )
    private int signpalette$adjustTitleY(int originalY) {
        return SignPaletteClient.getConfig().isLivePreviewBar()
                ? PaletteLayout.TITLE_Y_WITH_PREVIEW
                : originalY;
    }

    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void signpalette$onExtractRenderState(
            GuiGraphicsExtractor graphics,
            int mouseX,
            int mouseY,
            float partialTick,
            CallbackInfo ci
    ) {
        if (this.signpalette$controller != null) {
            this.signpalette$controller.render(graphics, mouseX, mouseY);
        }
    }

    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
    private void signpalette$onKeyPressed(KeyEvent event, CallbackInfoReturnable<Boolean> cir) {
        if (this.signpalette$controller != null && this.signpalette$controller.keyPressed(event)) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "keyPressed", at = @At("TAIL"))
    private void signpalette$afterKeyPressed(KeyEvent event, CallbackInfoReturnable<Boolean> cir) {
        if (this.signpalette$controller != null && !this.signpalette$suppressStateSync) {
            this.signpalette$controller.onSignStateChanged();
        }
    }

    @Inject(method = "charTyped", at = @At("HEAD"), cancellable = true)
    private void signpalette$onCharTyped(CharacterEvent event, CallbackInfoReturnable<Boolean> cir) {
        if (this.signpalette$controller != null && this.signpalette$controller.charTyped(event)) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "charTyped", at = @At("TAIL"))
    private void signpalette$afterCharTyped(CharacterEvent event, CallbackInfoReturnable<Boolean> cir) {
        if (this.signpalette$controller != null && !this.signpalette$suppressStateSync) {
            this.signpalette$controller.onSignStateChanged();
        }
    }

    @Inject(method = "setMessage", at = @At("TAIL"))
    private void signpalette$afterSetMessage(String message, CallbackInfo ci) {
        if (this.signpalette$controller != null && !this.signpalette$suppressStateSync) {
            this.signpalette$controller.onSignStateChanged();
        }
    }

    @Inject(method = "preeditUpdated", at = @At("HEAD"), cancellable = true)
    private void signpalette$onPreeditUpdated(PreeditEvent event, CallbackInfoReturnable<Boolean> cir) {
        if (this.signpalette$controller != null && this.signpalette$controller.isHexInputFocused()) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "removed", at = @At("TAIL"))
    private void signpalette$onRemoved(CallbackInfo ci) {
        if (this.signpalette$controller != null) {
            this.signpalette$controller.close();
            this.signpalette$controller = null;
        }
        this.signpalette$cachedBottomBounds = null;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (this.signpalette$controller != null && this.signpalette$controller.mouseClicked(event, doubleClick)) {
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (this.signpalette$controller != null && this.signpalette$controller.mouseDragged(event, dragX, dragY)) {
            return true;
        }
        return super.mouseDragged(event, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (this.signpalette$controller != null && this.signpalette$controller.mouseReleased(event)) {
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (this.signpalette$controller != null
                && this.signpalette$controller.mouseScrolled(mouseX, mouseY, scrollX, scrollY)) {
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public String[] signpalette$getMessages() {
        return this.messages;
    }

    @Override
    public int signpalette$getActiveLine() {
        return this.line;
    }

    @Override
    public int signpalette$getCursorPos() {
        return this.signField != null ? this.signField.getCursorPos() : 0;
    }

    @Override
    public int signpalette$getSelectionPos() {
        return this.signField != null ? this.signField.getSelectionPos() : 0;
    }

    @Override
    public boolean signpalette$canAcceptLine(String candidate) {
        if (this.signField == null) {
            return false;
        }
        return ((TextFieldHelperAccessor) this.signField).signpalette$getStringValidator().test(candidate);
    }

    @Override
    public void signpalette$applyLineEdit(String newText, int newCursorPos) {
        this.setMessage(newText);
        if (this.signField != null) {
            this.signField.setCursorPos(newCursorPos, false);
        }
        this.cursorBlinkStartTime = Util.getMillis();
    }

    @Override
    public void signpalette$applyAllLinesEdit(String[] newLines, int newActiveLine, int newActiveCursorPos) {
        if (newLines == null || this.messages == null) {
            return;
        }
        int targetLine = Math.max(0, Math.min(newActiveLine, this.messages.length - 1));
        this.signpalette$suppressStateSync = true;
        try {
            int count = Math.min(newLines.length, this.messages.length);
            for (int i = 0; i < count; i++) {
                if (newLines[i] != null && !newLines[i].equals(this.messages[i])) {
                    this.line = i;
                    this.setMessage(newLines[i]);
                }
            }
        } finally {
            this.line = targetLine;
            this.signpalette$suppressStateSync = false;
        }
        if (this.signField != null) {
            int activeLen = (targetLine >= 0 && targetLine < this.messages.length && this.messages[targetLine] != null)
                    ? this.messages[targetLine].length()
                    : 0;
            this.signField.setCursorPos(Math.max(0, Math.min(newActiveCursorPos, activeLen)), false);
        }
        this.cursorBlinkStartTime = Util.getMillis();
        if (this.signpalette$controller != null) {
            this.signpalette$controller.onSignStateChanged();
        }
    }

    @Override
    public void signpalette$clearScreenFocus() {
        this.clearFocus();
    }

    @Override
    public boolean signpalette$isHangingSign() {
        return (Object) this instanceof HangingSignEditScreen;
    }

    @Override
    public PaletteLayout.Rect signpalette$getBottomButtonsBounds() {
        int centerX = this.width / 2;
        int minButtonY = Math.min(this.height / 2, 80);
        int minX = Integer.MAX_VALUE;
        int minY = Integer.MAX_VALUE;
        int maxRight = Integer.MIN_VALUE;
        int maxBottom = Integer.MIN_VALUE;

        List<? extends GuiEventListener> children = this.children();
        for (int i = 0, n = children.size(); i < n; i++) {
            GuiEventListener child = children.get(i);
            if (child instanceof AbstractWidget widget
                    && widget.visible
                    && widget.getWidth() > 0
                    && widget.getHeight() > 0
                    && widget.getY() >= minButtonY
                    && widget.getRight() > centerX - 156
                    && widget.getX() < centerX + 156) {
                minX = Math.min(minX, widget.getX());
                minY = Math.min(minY, widget.getY());
                maxRight = Math.max(maxRight, widget.getRight());
                maxBottom = Math.max(maxBottom, widget.getBottom());
            }
        }
        int bx;
        int by;
        int bw;
        int bh;
        if (minY == Integer.MAX_VALUE) {
            bx = centerX - PaletteLayout.CENTER_BUTTON_HALF_WIDTH;
            by = this.height / 4 + 144;
            bw = PaletteLayout.CENTER_BUTTON_HALF_WIDTH * 2;
            bh = 20;
        } else {
            bx = minX;
            by = minY;
            bw = maxRight - minX;
            bh = maxBottom - minY;
        }
        PaletteLayout.Rect cached = this.signpalette$cachedBottomBounds;
        if (cached != null && cached.x() == bx && cached.y() == by && cached.width() == bw && cached.height() == bh) {
            return cached;
        }
        PaletteLayout.Rect updated = new PaletteLayout.Rect(bx, by, bw, bh);
        this.signpalette$cachedBottomBounds = updated;
        return updated;
    }

    @Unique
    private boolean signpalette$validateLine(String candidate, Predicate<String> vanillaValidator) {
        if (candidate == null) {
            return false;
        }
        if (SignPaletteClient.getConfig().isIgnoreFormatCodesInLineWidth()) {
            if (candidate.length() > FormatCodeEngine.MAX_RAW_LINE_LENGTH) {
                return false;
            }
            String visible = SignTextParser.stripFormatCodes(candidate);
            return this.minecraft.font.width(visible) <= this.sign.getMaxTextLineWidth();
        }
        return vanillaValidator.test(candidate);
    }
}
