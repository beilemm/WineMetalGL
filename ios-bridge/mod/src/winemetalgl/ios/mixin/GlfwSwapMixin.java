package winemetalgl.ios.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import winemetalgl.ios.Loader;
import winemetalgl.ios.Native;

/** Presents the WineMetalGL frame right before the game swaps buffers. */
@Mixin(targets = "org.lwjgl.glfw.GLFW", remap = false)
public abstract class GlfwSwapMixin {
    @Inject(method = "glfwSwapBuffers(J)V", at = @At("HEAD"), remap = false, require = 0)
    private static void winemetalglios$swap(long window, CallbackInfo ci) {
        if (Loader.bridgeLoaded) Native.swap();
    }
}
