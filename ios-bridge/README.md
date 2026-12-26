# WineMetalGL iOS bridge (legacy, GLFW)

For Minecraft versions that use GLFW (1.17 and other pre-SDL3 versions), with Fabric.

1. Use the `ios-bridge-legacy` branch of the WineMetalGL repo and copy `ios-bridge/` into its root.
2. Run the "iOS bridge (legacy, Minecraft 1.17 / GLFW)" workflow and download the `winemetalgl-ios-bridge-legacy` artifact.
3. Put `winemetalgl-ios-legacy-0_3_6_legacy_1.jar` in the mods folder. Set the launcher Renderer to `metal`.
4. Look for `[winemetalgl]` and `[winemetalgl-bridge]` lines in latestlog.txt.

## Settings

The first launch writes `config/winemetalgl.conf` in the game folder (automatic MetalFX upscaling,
frame rate limit, Metal HUD, own layer). Edit it and restart.

The launcher's own buffer swap is skipped so its renderer does not draw over WineMetalGL.
To turn that off, add the JVM argument `-Dwinemetalgl.blockLauncherSwap=false`.

## Shader packs (optional)

Copy `wmgl-shader-os.jar` to the device and add the JVM argument
`-javaagent:/full/path/wmgl-shader-os.jar`.
