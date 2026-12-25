package winemetalgl.ios.mixin;

import java.nio.ByteBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import winemetalgl.ios.Loader;
import winemetalgl.ios.Native;

/**
 * On by default (-Dwinemetalgl.blockLauncherContext=false turns it off): the game's SDL GL context calls never reach
 * the launcher, so its renderer is not initialised, whichever one it is.
 */
@Mixin(targets = "org.lwjgl.sdl.SDLVideo", remap = false)
public abstract class SdlContextMixin {
    private static boolean winemetalglios$on() {
        return Loader.bridgeLoaded && !"false".equals(System.getProperty("winemetalgl.blockLauncherContext"));
    }

    @Inject(method = "SDL_GL_CreateContext(J)J", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private static void winemetalglios$create(long window, CallbackInfoReturnable<Long> cir) {
        if (!winemetalglios$on() || Native.ensureContext() != 1) return;
        System.out.println("[winemetalgl] launcher context creation blocked");
        cir.setReturnValue(Long.valueOf(1L)); // placeholder handle, only passed back to the calls below
    }

    @Inject(method = "SDL_GL_MakeCurrent(JJ)Z", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private static void winemetalglios$current(long window, long context, CallbackInfoReturnable<Boolean> cir) {
        if (winemetalglios$on()) cir.setReturnValue(Boolean.TRUE);
    }

    @Inject(method = "SDL_GL_DestroyContext(J)Z", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private static void winemetalglios$destroy(long context, CallbackInfoReturnable<Boolean> cir) {
        if (winemetalglios$on() && context == 1L) cir.setReturnValue(Boolean.TRUE);
    }

    @Inject(method = "SDL_GL_GetProcAddress(Ljava/lang/CharSequence;)J", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private static void winemetalglios$proc(CharSequence name, CallbackInfoReturnable<Long> cir) {
        if (winemetalglios$on()) winemetalglios$resolve(name.toString(), cir);
    }

    @Inject(method = "SDL_GL_GetProcAddress(Ljava/nio/ByteBuffer;)J", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private static void winemetalglios$procRaw(ByteBuffer name, CallbackInfoReturnable<Long> cir) {
        if (!winemetalglios$on()) return;
        StringBuilder s = new StringBuilder();
        for (int i = name.position(); i < name.limit() && name.get(i) != 0; i++) s.append((char) name.get(i));
        winemetalglios$resolve(s.toString(), cir);
    }

    /** Looks the function up in the bridge through LWJGL's GL provider. */
    private static void winemetalglios$resolve(String name, CallbackInfoReturnable<Long> cir) {
        try {
            ClassLoader cl = SdlContextMixin.class.getClassLoader();
            Object provider = Class.forName("org.lwjgl.opengl.GL", true, cl).getMethod("getFunctionProvider").invoke(null);
            if (provider == null) return;
            Object address = Class.forName("org.lwjgl.system.FunctionProvider", false, cl)
                    .getMethod("getFunctionAddress", CharSequence.class).invoke(provider, name);
            cir.setReturnValue((Long) address);
        } catch (Throwable t) {
            System.out.println("[winemetalgl] could not resolve " + name + ": " + t);
        }
    }
}
