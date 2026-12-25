package winemetalgl.ios.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import winemetalgl.ios.Native;

/** Minecraft 26.x creates its window with SDL3, not GLFW: present before SDL swaps the window. */
@Mixin(targets = "org.lwjgl.sdl.SDLVideo", remap = false)
public abstract class SdlSwapMixin {
    @Inject(method = "SDL_GL_SwapWindow(J)Z", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private static void winemetalglios$swap(long window, CallbackInfoReturnable<Boolean> cir) {
        Native.hook("SDLVideo.SDL_GL_SwapWindow");
        if (Native.blockLauncherSwap("SDLVideo.SDL_GL_SwapWindow")) cir.setReturnValue(true);
    }
}
