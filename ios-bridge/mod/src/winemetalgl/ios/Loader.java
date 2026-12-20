package winemetalgl.ios;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;

/** Extracts and loads the WineMetalGL libraries before the game starts. */
public final class Loader implements PreLaunchEntrypoint {
    /** True once the bridge is loaded; the swap mixin does nothing before that. */
    public static volatile boolean bridgeLoaded = false;

    @Override
    public void onPreLaunch() {
        try {
            Path dir = Files.createTempDirectory("winemetalgl");
            dir.toFile().deleteOnExit();
            Path core = extract("/natives/libwinemetalgl.dylib", dir);
            Path bridge = extract("/natives/libwinemetalgl_gl.dylib", dir);
            System.load(core.toString());
            System.load(bridge.toString());
            System.setProperty("org.lwjgl.opengl.libname", bridge.toString());
            bridgeLoaded = true;
            System.out.println("[winemetalgl] bridge loaded: " + bridge);
        } catch (Throwable t) {
            System.out.println("[winemetalgl] failed to load the libraries: " + t);
            t.printStackTrace();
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
