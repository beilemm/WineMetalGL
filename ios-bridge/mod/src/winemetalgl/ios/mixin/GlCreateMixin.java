package winemetalgl.ios.mixin;

import java.lang.reflect.Method;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import winemetalgl.ios.Loader;
import winemetalgl.ios.Native;

/**
 * Makes LWJGL's OpenGL function provider the WineMetalGL bridge, whatever the launcher does.
 * LWJGL is reached by reflection: it is not a compile dependency.
 */
@Mixin(targets = "org.lwjgl.opengl.GL", remap = false)
public abstract class GlCreateMixin {
    private static int winemetalglios$logs = 0;
    private static boolean winemetalglios$contextTried = false;

    /** GL.create(): load GL from the bridge instead of the library the launcher names. */
    @Inject(method = "create()V", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private static void winemetalglios$create(CallbackInfo ci) {
        String path = Loader.bridgePath;
        if (path == null) return;
        try {
            glClass().getMethod("create", String.class).invoke(null, path);
            System.out.println("[winemetalgl] GL.create() redirected to the bridge: " + path);
            ci.cancel();
        } catch (Throwable t) {
            System.out.println("[winemetalgl] GL.create() redirect failed: " + t + " cause=" + t.getCause());
        }
    }

    /**
     * Before every GL.createCapabilities overload: log which library supplies the GL functions,
     * swap it for the bridge if the launcher replaced it, and create the context right now on
     * this (render) thread.
     */
    @Inject(method = "createCapabilities", at = @At("HEAD"), remap = false, require = 0)
    private static void winemetalglios$beforeCapabilities(CallbackInfoReturnable<Object> cir) {
        String path = Loader.bridgePath;
        if (path == null) return;
        try {
            Class<?> gl = glClass();
            Object provider = gl.getMethod("getFunctionProvider").invoke(null);
            String name = describe(provider);
            if (winemetalglios$logs++ < 4) {
                System.out.println("[winemetalgl] GL function provider: " + name);
            }
            if (provider == null || !name.contains("libwinemetalgl_gl")) {
                System.out.println("[winemetalgl] GL provider is not the bridge, replacing it");
                try {
                    gl.getMethod("destroy").invoke(null);
                } catch (Throwable ignored) {
                    // nothing to destroy
                }
                gl.getMethod("create", String.class).invoke(null, path);
                System.out.println("[winemetalgl] GL function provider now: "
                        + describe(gl.getMethod("getFunctionProvider").invoke(null)));
            }
        } catch (Throwable t) {
            System.out.println("[winemetalgl] provider check failed: " + t + " cause=" + t.getCause());
        }
        if (!winemetalglios$contextTried) {
            winemetalglios$contextTried = true;
            try {
                System.out.println("[winemetalgl] ensureContext -> " + Native.ensureContext());
            } catch (Throwable t) {
                System.out.println("[winemetalgl] ensureContext failed: " + t);
            }
        }
    }

    private static Class<?> glClass() throws ClassNotFoundException {
        return Class.forName("org.lwjgl.opengl.GL", false, GlCreateMixin.class.getClassLoader());
    }

    private static String describe(Object provider) {
        if (provider == null) return "null";
        String cls = provider.getClass().getName();
        try {
            Method getName = Class.forName("org.lwjgl.system.SharedLibrary", false,
                    GlCreateMixin.class.getClassLoader()).getMethod("getName");
            return cls + " name=" + getName.invoke(provider);
        } catch (Throwable t) {
            return cls;
        }
    }
}
