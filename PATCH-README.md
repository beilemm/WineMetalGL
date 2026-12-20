# WineMetalGL iOS bridge 0.2.1 patch (fixes "There is no OpenGL context current")

Copy these files over the same paths in the WineMetalGL repo, then run the workflow
"iOS bridge (Fabric mod)". The artifact `winemetalgl-ios-bridge` now holds `winemetalgl-ios-0_2_1.jar`.

| Action | Path |
|---|---|
| replace | ios-bridge/mod/src/winemetalgl/ios/Loader.java |
| add     | ios-bridge/mod/src/winemetalgl/ios/mixin/GlCreateMixin.java |
| replace | ios-bridge/mod/winemetalgl_ios.mixins.json |
| replace | ios-bridge/mod/fabric.mod.json |
| replace | ios-bridge/src/bridge.mm |
| replace | ios-bridge/scripts/build.sh |

Why: in the 0.2.0 logs the bridge never printed a single `[winemetalgl-bridge]` line, so LWJGL
never called its GL stubs (it kept using the launcher's libtglmt). 0.2.1 forces LWJGL's GL.create()
to load the bridge, and logs what it did.

Expected lines in latestlog.txt:
  [winemetalgl] org.lwjgl.opengl.libname was: ...
  [winemetalgl-bridge] bridge dylib loaded
  [winemetalgl] GL.create() redirected to the bridge: ...
  [winemetalgl-bridge] first GL call: glGetError   (or similar)
  [winemetalgl-bridge] found CAMetalLayer WxH / make current: 1, renderer: ...
Not compiled or run by the author of this patch (no JDK / Apple toolchain was available).
