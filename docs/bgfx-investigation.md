# BGFX crash investigation and mitigation

Related to [#795](https://github.com/titanicsend/LXStudio-TE/issues/795).
The initial source investigation used commit `b7134062`.

## Confirmed defects

`UIModelLabels.rebuild()` calls `clear()` before adding one label per edge.
Previously, `clear()` disposed panel and vertex labels but omitted edge labels.
Each rebuild retained another set of edge-label objects, native memory and BGFX
vertex buffers. Old labels were also drawn when edge-label visibility was on.
Hiding labels did not prevent allocation, because rebuilding precedes visibility
checks. Model-generation changes schedule these rebuilds through `UI3DManager`.

The saved `te-app/Models/TE_car.lxm` contains 205 edge fixtures. With all those
edges instantiated, 100 rebuilds retained 20,500 edge labels instead of 205.
Multiple model changes before a draw can coalesce into one rebuild.

The custom text renderer also failed to check BGFX allocation results before
using handles, and its UI owner never disposed the text manager.

## Implemented changes

- Dispose and clear edge labels alongside panel and vertex labels.
- Release the text manager during UI disposal, using GLX's BGFX-thread disposal
  queue when called from another thread.
- Validate texture, shader, program, uniform and vertex-buffer handles against
  `BGFX_INVALID_HANDLE`, throwing a contextual `BGFXEngine.ResourceException`.
- Clean up partial renderer/label allocations, initialize handles to the invalid
  sentinel, and reset handles and native buffer references after disposal.
- Keep explicit shader ownership through program creation, including failures.
- Propagate font/shader loading failures instead of returning null buffers.
- Use `bgfx_copy` for uploads. BGFX owns the asynchronous upload data, allowing
  Java buffers to be freed safely during rapid rebuilds and failure cleanup.

## Ownership review

Review found three additional exhaustion cases in BGFX API 129 (used by LWJGL
3.3.6):

- Texture creation can release its descriptor on handle exhaustion without
  releasing nested initial pixel data. Font textures are now created without
  initial pixels and updated only after handle validation. The regression test
  reproduced a 132,624-byte outstanding allocation with the previous upload
  path and passes with this change.
- Vertex-buffer creation can reject an exhausted layout table without releasing
  its upload. The renderer now reserves and validates its layout handle before
  accepting any labels, and explicitly releases that reservation during cleanup.
- Shader parsing acquires uniform references but does not reject every invalid
  uniform allocation. All three font uniforms are now reserved and checked before
  parsing shaders, preventing invalid uniform handles inside a shader.

The explicit shader destruction after `createProgram(..., false)` is correct:
programs retain their own shader references, while constructor cleanup releases
only the references it acquired. Shared-renderer tests cover this ownership.

The reviewed API 129 implementation is available in
[bgfx_p.h](https://github.com/bkaradzic/bgfx/blob/336cb9ff6be3d779a6face34a50fb3d8ef9deabf/src/bgfx_p.h)
and [bgfx.cpp](https://github.com/bkaradzic/bgfx/blob/336cb9ff6be3d779a6face34a50fb3d8ef9deabf/src/bgfx.cpp).

## Validation

`mvn -o -pl te-app -am test` passes all four existing tests. Native tests are
opt-in because they require platform-specific LWJGL core and BGFX native
libraries. After extracting the matching native libraries into a directory, run:

```sh
mvn -o -pl te-app -am test -Dte.test.bgfx=true \
  -DargLine=-Dorg.lwjgl.librarypath=/path/to/lwjgl-natives
```

All nine tests pass with natives enabled. `TextRenderer3dNativeTest` uses the
production renderer and label factory with BGFX's Noop backend, without a window,
application engine, reflection or an uninitialized GLX object. A tracking native
allocator catches upload leaks that handle-count statistics miss. Tests cover:

- Texture-handle exhaustion without leaked atlas upload memory.
- Layout-table exhaustion and partial constructor cleanup.
- Uniform exhaustion at each of the three reservation steps, before shader parsing.
- Vertex-buffer exhaustion and failed-label cleanup.
- Shared shader/layout ownership and 100 create/dispose cycles of 205 labels.

Each test verifies BGFX has no outstanding tracked allocations after shutdown.
`mvn -o -pl te-app spotless:check` and `git diff --check` also pass.

The earlier standalone local Noop smoke check additionally exercised
`UIModelLabels.clear()` over 100 cycles of 205 edge labels plus one panel and one
vertex label, verifying native vertex-buffer counts returned to baseline.
These checks do not exercise Metal rendering or reproduce the original SIGSEGV.

## Remaining crash investigation

The report in #795 records a native SIGSEGV in
`bgfx::Context::renderThread(bx::Thread*, void*)+0x1788` after about 8,338 seconds
on Apple Silicon with Temurin 21.0.7. The full JVM crash report, renderer backend
and exact macOS version were unavailable. The bundled GLX TE.6 POM selects
LWJGL 3.3.6, but the crashing process's loaded versions remain unverified.

These fixes address confirmed defects that could contribute to a long mapping
session failure. The original SIGSEGV has not been reproduced or causally linked
to them. Keep #795 open pending the native crash report and a mapping-session
soak test. Compare default and `--opengl` backends with the same model and
workload, record the actual backend from startup logs, and use
`--disable-output` for isolated local reproduction.

The startup SIGTRAP in [#788](https://github.com/titanicsend/LXStudio-TE/issues/788)
has a different recorded symptom; its Jogamp workaround does not establish a
fix for this BGFX crash. This mitigation does not change dependencies.
