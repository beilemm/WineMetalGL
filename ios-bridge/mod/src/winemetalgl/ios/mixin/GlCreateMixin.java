package winemetalgl.ios.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import winemetalgl.ios.Loader;

/**
 * LWJGL's GL.create() loads the OpenGL library named by org.lwjgl.opengl.libname. The launcher
 * sets that to its own libtglmt.dylib, so LWJGL never called into the WineMetalGL bridge. Load GL
 * from the bridge explicitly instead (reflection: LWJGL is not a compile dependency).
 */
@Mixin(targets = "org.lwjgl.opengl.GL", remap = false)
public abstract class GlCreateMixin {
    @Inject(method = "create()V", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private static void winemetalglios$create(CallbackInfo ci) {
        String path = Loader.bridgePath;
        if (path == null) return;
        try {
            Class<?> gl = Class.forName("org.lwjgl.opengl.GL", false, GlCreateMixin.class.getClassLoader());
            gl.getMethod("create", String.class).invoke(null, path);
            System.out.println("[winemetalgl] GL.create() redirected to the bridge: " + path);
            ci.cancel();
        } catch (Throwable t) {
            System.out.println("[winemetalgl] GL.create() redirect failed, using the default library: " + t);
            Throwable c = t.getCause();
            if (c != null) System.out.println("[winemetalgl]   cause: " + c);
        }
    }
}
