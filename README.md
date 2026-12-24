# Legacy GUI Blur for Fabric 1.8.9

Legacy GUI Blur adds configurable blur, gradients, and fade animations behind Minecraft screens.

![Image showing the Minecraft inventory with a blur effect in the background](https://cdn.modrinth.com/data/NK39zBp2/images/213f18fcf3d6c55cad164077d569e2f0339551da.webp)

## Configuration

Use Mod Menu's **Configure** button to open OneConfig, or edit `config/blur.json`. The file uses the same keys and formats as Blur+, so one file works with both. The 1.8.9 port also stores each gradient color's `Chroma` and `ChromaSpeed`; Blur+ ignores these and drops them when it saves.

The blur radius is newer versions' **Menu Background Blurriness**: `menuBackgroundBlurriness` in `options.txt`, default 5, up to 20 as in Blur+. With a shared game folder, 1.8.9 and newer versions use the same radius. Like newer versions it blurs in 3 rounds, at half or quarter resolution from radius 3 or 12.

## Build

```sh
./gradlew build
```

The release JAR is written to `versions/1.8.9-ornithe/build/libs/`.
