package winemetalgl.ios.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import winemetalgl.ios.Native;

/** Presents the WineMetalGL frame right before the game swaps buffers (Minecraft up to 1.21, GLFW). */
@Mixin(targets = "org.lwjgl.glfw.GLFW", remap = false)
public abstract class GlfwSwapMixin {
    @Inject(method = "glfwSwapBuffers(J)V", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private static void winemetalglios$swap(long window, CallbackInfo ci) {
        Native.hook("GLFW.glfwSwapBuffers", window);
        if (Native.blockLauncherSwap("GLFW.glfwSwapBuffers")) ci.cancel();
    }
}
