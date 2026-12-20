package winemetalgl.ios;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Native entry points of libwinemetalgl_gl.dylib. */
public final class Native {
    private static final Set<String> SEEN = ConcurrentHashMap.newKeySet();

    private Native() {}

    /** Presents the current frame; call on the render thread. */
    public static native void swap();

    /** Called by the hooks: logs each hook once, then presents. */
    public static void hook(String name) {
        if (!Loader.bridgeLoaded) return;
        if (SEEN.add(name)) System.out.println("[winemetalgl] swap hook active: " + name);
        swap();
    }
}
