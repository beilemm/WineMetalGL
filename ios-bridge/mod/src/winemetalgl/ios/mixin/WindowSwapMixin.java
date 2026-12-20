package winemetalgl.ios.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import winemetalgl.ios.Native;

/**
 * The game's own end-of-frame call. It also reports the game's framebuffer size, which the
 * bridge uses to keep the Metal drawable the same size (no cropped GUI at low resolution).
 */
@Mixin(targets = "com.mojang.blaze3d.platform.Window", remap = false)
public abstract class WindowSwapMixin {
    /** Framebuffer width in pixels. */
    @Shadow(remap = false) public abstract int getWidth();

    /** Framebuffer height in pixels. */
    @Shadow(remap = false) public abstract int getHeight();

    @Inject(method = "updateDisplay", at = @At("HEAD"), remap = false, require = 0)
    private void winemetalglios$swap(CallbackInfo ci) {
        Native.hook("Window.updateDisplay", getWidth(), getHeight());
    }
}
