# Changelog

## 0.5.0 — Procedural Shader Nodes

- Added an editable node graph workspace under the new **Nodes** tab.
- Added Noise (smooth value noise), Voronoi, Gradient, Checker, Stripes, Marble, Wood and Value source nodes.
- Added Add, Subtract, Multiply, Divide, Minimum, Maximum and Mix math nodes.
- Added Material Output node with selectable source connections.
- Added node selection, parameter editing (scale/value/seed), input linking and node removal.
- Added asynchronous 1024×1024 CPU graph evaluation and baking into the currently selected PBR texture channel.
- Baked graph output participates in the existing texture undo/redo history and GLB PBR export pipeline.
- This is a procedural scalar graph with CPU baking, not a live GPU shader or real-time viewport material graph.


## 0.4.0
- Added a GLB 2.0 topology reader for triangle primitives, vertex positions and TEXCOORD_0.
- Added UV island grouping from shared UV edges and a UV atlas view with tap-to-select triangle faces.
- Added a planar UV projection fallback for inspection of meshes that do not have TEXCOORD_0. This is a preview-only projection and does not rewrite mesh data.
- Expanded procedural raster generators with marble, wood-grain, Voronoi-cell and gradient patterns.
- Added mesh statistics for vertices, triangles, UV islands and primitives.
- Kept export of edited PBR maps to GLB 2.0.
- Explicitly documented features that still require a deeper mesh/render-engine integration.


## 0.3.0
- Added GLB 2.0 export that embeds edited PBR maps into the source binary GLB.
- Added Base Color, Normal, AO, Emissive and packed Metallic/Roughness texture assignment to the first glTF material.
- Added a dedicated Export GLB action in the workspace and Materials panel.
- Documented current limits around live 3D painting, UV unwrap, FBX, mesh selection, layers and procedural node shaders.

## 0.2.0
- Initial Android texture authoring workspace and Filament GLB viewer.
