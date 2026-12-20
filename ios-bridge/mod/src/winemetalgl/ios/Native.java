package winemetalgl.ios;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Native entry points of libwinemetalgl_gl.dylib. */
public final class Native {
    private static final Set<String> SEEN = ConcurrentHashMap.newKeySet();
    private static volatile int lastWidth = 0, lastHeight = 0;

    private Native() {}

    /**
     * Presents the current frame; call on the render thread. The size is the game's
     * framebuffer in pixels (0 if unknown); the native side fits the Metal drawable to it.
     */
    public static native void swap(int framebufferWidth, int framebufferHeight);

    /** Called by hooks that do not know the framebuffer size: reuses the last known one. */
    public static void hook(String name) {
        hook(name, 0, 0);
    }

    /** Called by the hooks: logs each hook once, then presents. */
    public static void hook(String name, int framebufferWidth, int framebufferHeight) {
        if (!Loader.bridgeLoaded) return;
        if (SEEN.add(name)) System.out.println("[winemetalgl] swap hook active: " + name);
        if (framebufferWidth > 0 && framebufferHeight > 0) {
            lastWidth = framebufferWidth;
            lastHeight = framebufferHeight;
        }
        swap(lastWidth, lastHeight);
    }
}
