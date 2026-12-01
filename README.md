# TextureForge 3D — Android source v0.5.0

TextureForge is an Android texture-authoring foundation built with Kotlin, Jetpack Compose and Google Filament.

## Added in 0.5.0

- Editable procedural node graph workspace with Noise, Voronoi, Gradient, Checker, Stripes, Marble, Wood and Value source nodes.
- Math nodes: Add, Subtract, Multiply, Divide, Minimum, Maximum and Mix.
- Connectable input sockets, node selection/removal, scale/value/seed controls and Material Output.
- Asynchronous CPU evaluation that bakes a 1024×1024 grayscale result into the active PBR channel. Baked results use the existing undo/redo and GLB export flow.
- The graph currently produces scalar/grayscale output; it is not a GPU shader and does not update the Filament viewport live.

## Added in 0.4.0

- GLB 2.0 CPU topology inspection: positions, triangle primitives and TEXCOORD_0.
- UV island grouping based on shared UV edges.
- UV atlas display with tap-to-select triangle faces.
- Planar UV projection fallback for viewing meshes without UV0 (preview only; it does not rewrite mesh geometry or export new UV coordinates).
- Mesh statistics: vertices, triangles, UV islands and primitives.
- Additional procedural raster generators: marble, wood grain, Voronoi cells and gradient, alongside noise/checker/stripes.
- GLB export with embedded PBR texture maps.

## Existing functionality

- Touch-first Compose workspace and Filament viewport.
- SAF model/image import and PNG export.
- GLB 2.0 loading; glTF JSON loading for embedded `data:` resources.
- Independent 1024×1024 Base Color, Normal, Roughness, Metallic, AO, Height and Emissive maps.
- Brush, eraser, mirror, stamp, fill, undo/redo and Height-to-Normal generation.
- GLB PBR export: Base Color, Normal, AO, Emissive and packed Metallic/Roughness (G=Roughness, B=Metallic) are embedded and assigned to the first glTF material.

## Build

Requirements: JDK 17, Android SDK platform 36, Gradle 8.13.

```bash
gradle --no-daemon :app:assembleDebug
```

APK: `app/build/outputs/apk/debug/app-debug.apk`.

## Important implementation limits

This is an incremental source update, **not yet a complete 3D painting/modeling application**.

- **Live 3D surface painting:** not implemented. Brush strokes still edit the 2D texture document; they are not ray-cast/projected onto the live Filament mesh, and the Filament material is not hot-swapped on every stroke.
- **UV unwrap:** existing UV0 can be inspected and its islands selected. The fallback planar projection is for preview only; it does not generate per-corner UVs or modify exported geometry. There is no full seam/unwrap/pack workflow yet.
- **FBX:** neither binary nor ASCII FBX is imported. GLB 2.0 is the supported topology-inspection and export source format.
- **Selection:** triangle selection is available in the UV atlas. There is no 3D viewport object/face picking or editable mesh topology yet.
- **Layers:** a non-destructive multi-layer paint stack is not implemented yet.
- **Procedural shaders:** v0.5.0 adds an editable scalar node graph and CPU baking into the selected texture channel. It is not a GPU shader, does not render live in the Filament viewport, and currently outputs grayscale rather than full RGB/vector sockets.
- **PBR/export:** PBR maps are embedded into the first material in the source GLB. Multi-material assignment and per-primitive material painting are not yet supported.

The topology reader currently targets GLB 2.0 triangle primitives with float32 POSITION/TEXCOORD_0 and standard scalar index accessors. Interleaved/strided attributes, sparse accessors, non-triangle modes, and external glTF resources are outside this inspector's current scope.
