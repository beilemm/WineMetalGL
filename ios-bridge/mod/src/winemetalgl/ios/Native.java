package winemetalgl.ios;

import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Native entry points of libwinemetalgl_gl.dylib. */
public final class Native {
    private static final Set<String> SEEN = ConcurrentHashMap.newKeySet();

    // Game framebuffer size, source 1: Minecraft.getInstance().getWindow() (Mojang names, 26.x).
    private static Method getInstance, getWindow, getWidth, getHeight;
    private static boolean mcLookupFailed = false;

    // Source 2: GLFW.glfwGetFramebufferSize(window, ...). Works on every version that uses GLFW,
    // including 1.17 where the game classes have intermediary names at runtime.
    private static Method glfwSizeArrays, glfwSizeBuffers;
    private static boolean glfwLookupDone = false;
    private static IntBuffer bufW, bufH;
    private static boolean sizeLogged = false;
    private static boolean noSizeLogged = false;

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
    public static void hook(String name, long window) {
        if (!Loader.bridgeLoaded) return;
        if (SEEN.add(name)) System.out.println("[winemetalgl] swap hook active: " + name);
        int w = 0, h = 0;
        int[] size = gameFramebufferSize(window);
        if (size != null) {
            w = size[0];
            h = size[1];
        } else if (!noSizeLogged) {
            noSizeLogged = true;
            System.out.println("[winemetalgl] game framebuffer size unknown: the picture may be stretched");
        }
        swap(w, h);
    }

    private static int[] gameFramebufferSize(long window) {
        int[] size = fromMinecraft();
        if (size == null && window != 0L) size = fromGlfw(window);
        if (size != null && size[0] > 0 && size[1] > 0) {
            if (!sizeLogged) {
                sizeLogged = true;
                System.out.println("[winemetalgl] game framebuffer size source OK: " + size[0] + "x" + size[1]);
            }
            return size;
        }
        return null;
    }

    /** Minecraft.getInstance().getWindow().getWidth()/getHeight(), found by reflection. */
    private static int[] fromMinecraft() {
        if (mcLookupFailed) return null;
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
            return new int[] {((Number) getWidth.invoke(window)).intValue(),
                    ((Number) getHeight.invoke(window)).intValue()};
        } catch (Throwable t) {
            mcLookupFailed = true;
            System.out.println("[winemetalgl] Minecraft classes not reachable by name (" + t.getClass().getSimpleName()
                    + "), using glfwGetFramebufferSize instead");
            return null;
        }
    }

    /** GLFW.glfwGetFramebufferSize: the same value the game itself uses for its viewport. */
    private static int[] fromGlfw(long window) {
        try {
            if (!glfwLookupDone) {
                glfwLookupDone = true;
                Class<?> glfw = Class.forName("org.lwjgl.glfw.GLFW");
                try {
                    glfwSizeArrays = glfw.getMethod("glfwGetFramebufferSize", long.class, int[].class, int[].class);
                } catch (NoSuchMethodException e) {
                    glfwSizeArrays = null;
                }
                try {
                    glfwSizeBuffers = glfw.getMethod("glfwGetFramebufferSize", long.class, IntBuffer.class, IntBuffer.class);
                    bufW = ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder()).asIntBuffer();
                    bufH = ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder()).asIntBuffer();
                } catch (NoSuchMethodException e) {
                    glfwSizeBuffers = null;
                }
                System.out.println("[winemetalgl] glfwGetFramebufferSize: arrays=" + (glfwSizeArrays != null)
                        + " buffers=" + (glfwSizeBuffers != null));
            }
            if (glfwSizeArrays != null) {
                int[] w = new int[1], h = new int[1];
                glfwSizeArrays.invoke(null, window, w, h);
                return new int[] {w[0], h[0]};
            }
            if (glfwSizeBuffers != null) {
                bufW.put(0, 0);
                bufH.put(0, 0);
                glfwSizeBuffers.invoke(null, window, bufW, bufH);
                return new int[] {bufW.get(0), bufH.get(0)};
            }
        } catch (Throwable t) {
            glfwSizeArrays = null;
            glfwSizeBuffers = null;
            System.out.println("[winemetalgl] glfwGetFramebufferSize failed: " + t);
        }
        return null;
    }
}
