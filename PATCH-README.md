# WineMetalGL iOS bridge 0.2.2 patch (cumulative: includes 0.2.1)

Copy these files over the same paths in the WineMetalGL repo, then run the workflow
"iOS bridge (Fabric mod)". The artifact `winemetalgl-ios-bridge` holds `winemetalgl-ios-0_2_2.jar`.

| Action | Path |
|---|---|
| replace | ios-bridge/mod/src/winemetalgl/ios/Loader.java |
| replace | ios-bridge/mod/src/winemetalgl/ios/Native.java |
| add     | ios-bridge/mod/src/winemetalgl/ios/mixin/GlCreateMixin.java |
| replace | ios-bridge/mod/winemetalgl_ios.mixins.json |
| replace | ios-bridge/mod/fabric.mod.json |
| replace | ios-bridge/src/bridge.mm |
| replace | ios-bridge/scripts/build.sh |

What changed in 0.2.2: before every GL.createCapabilities the mod logs which library supplies the
GL functions, replaces it with the bridge if the launcher swapped it back, and creates the
WineMetalGL context immediately on the render thread (Native.ensureContext).

Expected lines in latestlog.txt:
  [winemetalgl] GL function provider: <class> name=<path>
  [winemetalgl-bridge] found CAMetalLayer WxH / make current: 1, renderer: ...
  [winemetalgl] ensureContext -> 1
Not compiled or run by the author of this patch (no JDK / Apple toolchain available).
