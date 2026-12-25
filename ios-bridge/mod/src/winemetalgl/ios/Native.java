package winemetalgl.ios;

import java.lang.reflect.Method;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Native entry points of libwinemetalgl_gl.dylib. */
public final class Native {
    private static final Set<String> SEEN = ConcurrentHashMap.newKeySet();
    private static Method getInstance, getWindow, getWidth, getHeight;
    private static boolean lookupFailed = false;
    private static boolean sizeLogged = false;

    private Native() {}

    /**
     * Presents the current frame; call on the render thread. The size is the game's
     * framebuffer in pixels (0 if unknown); the native side fits the Metal drawable to it.
     */
    public static native void swap(int framebufferWidth, int framebufferHeight);

    /**
     * Creates the WineMetalGL context on the calling thread now (it is otherwise created lazily
     * on the first GL call). Returns 1 if a context exists afterwards.
     */
    public static native int ensureContext();

    /** Applies WINEMETALGL_NAME=value lines; call before the context exists. */
    public static native void applyConfig(String text);

    private static final boolean BLOCK_LAUNCHER_SWAP =
            !"false".equals(System.getProperty("winemetalgl.blockLauncherSwap"));
    private static boolean blockLogged = false;

    /**
     * Called by the GLFW/SDL hooks after presenting. True when the launcher's own swap must be
     * skipped so that its renderer does not draw over ours. Render thread only.
     */
    public static boolean blockLauncherSwap(String name) {
        if (!BLOCK_LAUNCHER_SWAP || !Loader.bridgeLoaded || ensureContext() != 1) return false;
        if (!blockLogged) {
            blockLogged = true;
            System.out.println("[winemetalgl] launcher swap blocked at " + name);
        }
        return true;
    }

    /** Called by the hooks: logs each hook once, then presents. */
    public static void hook(String name) {
        if (!Loader.bridgeLoaded) return;
        if (SEEN.add(name)) System.out.println("[winemetalgl] swap hook active: " + name);
        int w = 0, h = 0;
        int[] size = gameFramebufferSize();
        if (size != null) {
            w = size[0];
            h = size[1];
        }
        swap(w, h);
    }

    /** Minecraft.getInstance().getWindow().getWidth()/getHeight(), found by reflection. */
    private static int[] gameFramebufferSize() {
        if (lookupFailed) return null;
        try {
            if (getWindow == null) {
                Class<?> mc = Class.forName("net.minecraft.client.Minecraft");
                getInstance = mc.getMethod("getInstance");
                getWindow = mc.getMethod("getWindow");
                Class<?> win = getWindow.getReturnType();
                getWidth = win.getMethod("getWidth");
                getHeight = win.getMethod("getHeight");
            }
            Object game = getInstance.invoke(null);
            if (game == null) return null;
            Object window = getWindow.invoke(game);
            if (window == null) return null;
            int w = ((Number) getWidth.invoke(window)).intValue();
            int h = ((Number) getHeight.invoke(window)).intValue();
            if (!sizeLogged) {
                sizeLogged = true;
                System.out.println("[winemetalgl] game framebuffer size source OK: " + w + "x" + h);
            }
            return new int[] {w, h};
        } catch (Throwable t) {
            lookupFailed = true;
            System.out.println("[winemetalgl] cannot read the game framebuffer size: " + t);
            return null;
        }
    }
}
