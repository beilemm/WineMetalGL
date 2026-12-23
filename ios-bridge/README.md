# WineMetalGL iOS bridge

Fabric mod that runs Minecraft's OpenGL on WineMetalGL (iOS, Metal).

1. Copy `ios-bridge/` and `.github/workflows/ios-bridge.yml` into the root of the WineMetalGL repo.
2. Run the "iOS bridge (Fabric mod)" workflow, download the `winemetalgl-ios-bridge` artifact.
3. Put `winemetalgl-ios-0_3_0.jar` in the mods folder. Set the launcher Renderer to `metal`.
4. Look for `[winemetalgl-bridge]` lines in latestlog.txt.

## Settings

The first launch writes `config/winemetalgl.conf` in the game folder. Edit it and restart.

## Shader packs (optional)

Copy `wmgl-shader-os.jar` to the device and add the JVM argument
`-javaagent:/full/path/wmgl-shader-os.jar`.
