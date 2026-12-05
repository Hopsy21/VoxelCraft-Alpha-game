# android/ – the Android app (planned)

The phone app of VC Addon Studio. It will be a separate app (own app id, e.g. `cz.voxelsoftworks.vcstudio`),
so it installs next to VoxelCraft.

Plan:
- Gradle project with a NativeActivity, like VoxelCraft, and the same OpenGL ES 3 UI style.
- Links the `vcstudio_core` library from `../core` through CMake (`add_subdirectory(..)`).
- Projects live in the app's own folder; **Build** writes a `.vcaddon` and opens the Android share sheet,
  so it can go straight into VoxelCraft (**Add-on Manager → + Import**).
- Same languages as the game: English first, then Čeština, Español, Русский, Deutsch.
