# Legacy branch (Minecraft 1.17 and other GLFW versions)

Branch: `ios-bridge-legacy`. `main` keeps the 26.x (SDL3) build.

What differs from main:
- Only the GLFW swap hook. The SDL3 and `com.mojang.*` mixins are removed: on 1.17 the game
  classes have intermediary names at runtime, so those targets are never found.
- The game framebuffer size is read with `GLFW.glfwGetFramebufferSize`. Before, it came from
  `net.minecraft.client.Minecraft`, which does not exist by that name on 1.17, so the Metal
  drawable was never resized and the picture was stretched/cropped.
- `winemetalgl-diagnostics` thread: prints a thread dump 30 s and 60 s after launch. If the game
  stays on the Mojang logo, the dump in latestlog.txt shows what the render and worker threads
  are blocked on.
- Jar name: `winemetalgl-ios-legacy-<version>.jar`.
