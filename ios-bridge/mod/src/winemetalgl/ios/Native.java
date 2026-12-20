package winemetalgl.ios;

/** Native entry points of libwinemetalgl_gl.dylib. */
public final class Native {
    private Native() {}

    /** Presents the current frame; call on the render thread. */
    public static native void swap();
}
