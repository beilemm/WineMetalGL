package winemetalgl.ios.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import winemetalgl.ios.Native;

/** Second hook: the game's own end-of-frame call, in case GLFW itself cannot be patched. */
@Mixin(targets = "com.mojang.blaze3d.platform.Window", remap = false)
public abstract class WindowSwapMixin {
    @Inject(method = "updateDisplay", at = @At("HEAD"), remap = false, require = 0)
    private void winemetalglios$swap(CallbackInfo ci) {
        Native.hook("Window.updateDisplay");
    }
}
