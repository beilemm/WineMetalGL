package winemetalgl.ios;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;

/** Extracts and loads the WineMetalGL libraries before the game starts. */
public final class Loader implements PreLaunchEntrypoint {
    /** True once the bridge is loaded; the swap mixin does nothing before that. */
    public static volatile boolean bridgeLoaded = false;

    /** Absolute path of the extracted bridge dylib; GlCreateMixin loads LWJGL's GL from it. */
    public static volatile String bridgePath = null;

    @Override
    public void onPreLaunch() {
        try {
            Path dir = Files.createTempDirectory("winemetalgl");
            dir.toFile().deleteOnExit();
            Path core = extract("/natives/libwinemetalgl.dylib", dir);
            Path bridge = extract("/natives/libwinemetalgl_gl.dylib", dir);
            System.load(core.toString());
            System.load(bridge.toString());
            applyConfigFile();

            // The launcher may already have set org.lwjgl.opengl.libname (for example to its own
            // libtglmt.dylib). Log it, then take it over.
            System.out.println("[winemetalgl] org.lwjgl.opengl.libname was: "
                    + System.getProperty("org.lwjgl.opengl.libname"));
            System.setProperty("org.lwjgl.opengl.libname", bridge.toString());
            bridgePath = bridge.toString();
            setLwjglConfiguration(bridgePath);

            bridgeLoaded = true;
            System.out.println("[winemetalgl] bridge loaded: " + bridge);
            startHangDiagnostics();
        } catch (Throwable t) {
            System.out.println("[winemetalgl] failed to load the libraries: " + t);
            t.printStackTrace();
        }
    }

    /**
     * Diagnostics for "stuck on the Mojang logo": 30 s and 90 s after launch, print what the
     * render thread and the loader/worker threads are doing, so latestlog.txt shows the blocker.
     */
    private static void startHangDiagnostics() {
        Thread t = new Thread(() -> {
            long[] delaysMs = {30_000L, 60_000L};
            for (long delay : delaysMs) {
                try {
                    Thread.sleep(delay);
                } catch (InterruptedException e) {
                    return;
                }
                dumpThreads();
            }
        }, "winemetalgl-diagnostics");
        t.setDaemon(true);
        t.start();
    }

    private static final String DEFAULT_CONFIG = String.join("\n",
            "# WineMetalGL iOS settings. Add a leading # to turn a line off, then restart.",
            "#",
            "# Automatic MetalFX: set any resolution in the launcher and the picture",
            "# is upscaled to the screen. 0 turns it off.",
            "WINEMETALGL_IOS_UPSCALE=1",
            "#",
            "# Frame rate limit",
            "#WINEMETALGL_MAX_FRAME_RATE=60",
            "#",
            "# Apple's Metal performance HUD",
            "WINEMETALGL_IOS_HUD=0",
            "#",
            "# Draw into the mod's own layer. Set to 0 if a launcher shows a wrong picture.",
            "WINEMETALGL_IOS_OWN_LAYER=1",
            "");

    /** Reads config/winemetalgl.conf, writing a commented template on first launch. */
    private static void applyConfigFile() {
        try {
            Path file = FabricLoader.getInstance().getConfigDir().resolve("winemetalgl.conf");
            if (!Files.exists(file)) {
                Files.createDirectories(file.getParent());
                Files.write(file, DEFAULT_CONFIG.getBytes(StandardCharsets.UTF_8));
            }
            Native.applyConfig(new String(Files.readAllBytes(file), StandardCharsets.UTF_8));
            System.out.println("[winemetalgl] config read: " + file);
        } catch (Throwable t) {
            System.out.println("[winemetalgl] could not apply the config: " + t);
        }
    }

    private static void dumpThreads() {
        StringBuilder sb = new StringBuilder("[winemetalgl] thread dump (hang diagnostics)\n");
        for (java.util.Map.Entry<Thread, StackTraceElement[]> e : Thread.getAllStackTraces().entrySet()) {
            String name = e.getKey().getName();
            if (!(name.startsWith("Render") || name.startsWith("Worker") || name.startsWith("Sound")
                    || name.startsWith("Download") || name.startsWith("Server") || name.equals("main"))) continue;
            StackTraceElement[] st = e.getValue();
            sb.append("  \"").append(name).append("\" state=").append(e.getKey().getState()).append('\n');
            for (int i = 0; i < Math.min(st.length, 14); i++) sb.append("      at ").append(st[i]).append('\n');
        }
        System.out.println(sb);
    }

    /**
     * LWJGL caches a Configuration value after its first read. Set it explicitly as well, so a
     * value read before this entrypoint cannot win. Reflection: LWJGL is not a compile dependency.
     */
    private static void setLwjglConfiguration(String path) {
        try {
            Class<?> cfg = Class.forName("org.lwjgl.system.Configuration");
            Object option = cfg.getField("OPENGL_LIBRARY_NAME").get(null);
            Method set = cfg.getMethod("set", Object.class);
            set.invoke(option, path);
            System.out.println("[winemetalgl] LWJGL Configuration.OPENGL_LIBRARY_NAME set");
        } catch (Throwable t) {
            System.out.println("[winemetalgl] could not set LWJGL Configuration (property is still set): " + t);
        }
    }

    private static Path extract(String resource, Path dir) throws IOException {
        try (InputStream in = Loader.class.getResourceAsStream(resource)) {
            if (in == null) throw new IllegalStateException(resource + " is missing from the jar");
            Path target = dir.resolve(resource.substring(resource.lastIndexOf('/') + 1));
            Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
            target.toFile().deleteOnExit();
            return target;
        }
    }
}
