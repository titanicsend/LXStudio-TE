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

## Validation

`mvn -o -pl te-app -am test` passes all four existing tests.
`mvn -o -pl te-app spotless:check` and `git diff --check` pass.

A standalone local native smoke harness exercised the actual production label
and renderer classes using LWJGL 3.3.6 with BGFX's Noop backend:

- 100 create/clear cycles of 205 edge labels plus one panel and one vertex label
  returned native vertex-buffer counts to baseline after each cycle.
- Exhausting native vertex-buffer handles through the label factory raised the
  contextual allocation exception; cleanup restored baseline.
- UI disposal returned texture, shader, program and uniform counts to baseline.
- Unsupported-backend initialization exercised cleanup after texture allocation
  and restored baseline.

The harness used reflection and an uninitialized GLX shell to supply renderer
and API-thread fields without starting a window or application engine. It was a
local diagnostic, not an automated repository test. It verifies native resource
ownership and vertex-buffer failure handling, not Metal rendering.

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
