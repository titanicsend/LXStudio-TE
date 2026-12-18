package titanicsend.ui.text3d;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.lwjgl.bgfx.BGFX.BGFX_ATTRIB_POSITION;
import static org.lwjgl.bgfx.BGFX.BGFX_ATTRIB_TYPE_FLOAT;
import static org.lwjgl.bgfx.BGFX.BGFX_INVALID_HANDLE;
import static org.lwjgl.bgfx.BGFX.BGFX_RENDERER_TYPE_METAL;
import static org.lwjgl.bgfx.BGFX.BGFX_RENDERER_TYPE_NOOP;
import static org.lwjgl.bgfx.BGFX.BGFX_TEXTURE_FORMAT_R8;
import static org.lwjgl.bgfx.BGFX.BGFX_UNIFORM_TYPE_VEC4;
import static org.lwjgl.bgfx.BGFX.bgfx_create_texture_2d;
import static org.lwjgl.bgfx.BGFX.bgfx_create_uniform;
import static org.lwjgl.bgfx.BGFX.bgfx_create_vertex_layout;
import static org.lwjgl.bgfx.BGFX.bgfx_destroy_texture;
import static org.lwjgl.bgfx.BGFX.bgfx_destroy_uniform;
import static org.lwjgl.bgfx.BGFX.bgfx_destroy_vertex_layout;
import static org.lwjgl.bgfx.BGFX.bgfx_frame;
import static org.lwjgl.bgfx.BGFX.bgfx_get_caps;
import static org.lwjgl.bgfx.BGFX.bgfx_get_stats;
import static org.lwjgl.bgfx.BGFX.bgfx_init;
import static org.lwjgl.bgfx.BGFX.bgfx_init_ctor;
import static org.lwjgl.bgfx.BGFX.bgfx_shutdown;
import static org.lwjgl.bgfx.BGFX.bgfx_vertex_layout_add;
import static org.lwjgl.bgfx.BGFX.bgfx_vertex_layout_begin;
import static org.lwjgl.bgfx.BGFX.bgfx_vertex_layout_end;

import heronarts.glx.BGFXEngine;
import java.io.DataInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.joml.Vector3f;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.lwjgl.bgfx.BGFXAllocatorInterface;
import org.lwjgl.bgfx.BGFXAllocatorVtbl;
import org.lwjgl.bgfx.BGFXInit;
import org.lwjgl.bgfx.BGFXMemory;
import org.lwjgl.bgfx.BGFXReallocCallback;
import org.lwjgl.bgfx.BGFXVertexLayout;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

/** Opt in with -Dte.test.bgfx=true and matching LWJGL core/BGFX natives on the library path. */
@EnabledIfSystemProperty(named = "te.test.bgfx", matches = "true")
class TextRenderer3dNativeTest {
  private static final String FONT = "resources/fonts/Inconsolata.font3d";
  private final Map<Long, Long> allocations = new HashMap<>();
  private BGFXReallocCallback realloc;
  private BGFXAllocatorVtbl allocatorVtbl;
  private BGFXAllocatorInterface allocator;

  // Count actual BGFX allocations: handle statistics alone miss leaked upload memory.
  private synchronized long reallocate(long ptr, long size, long align) {
    long oldSize = ptr == 0 ? 0 : allocations.remove(ptr);
    long result = 0;
    if (size != 0) {
      long alignment = Math.max(16, align);
      long rounded = (size + alignment - 1) & -alignment;
      result = MemoryUtil.nmemAlignedAlloc(alignment, rounded);
      if (ptr != 0) {
        MemoryUtil.memCopy(ptr, result, Math.min(size, oldSize));
      }
      allocations.put(result, size);
    }
    if (ptr != 0) {
      MemoryUtil.nmemAlignedFree(ptr);
    }
    return result;
  }

  private synchronized long atlasUploads() throws Exception {
    try (DataInputStream in = new DataInputStream(Files.newInputStream(Path.of(FONT)))) {
      in.readInt();
      long size = (long) in.readInt() * in.readInt() + BGFXMemory.SIZEOF;
      return allocations.values().stream().filter(n -> n == size).count();
    }
  }

  @BeforeEach
  void initialize() {
    realloc =
        BGFXReallocCallback.create(
            (self, ptr, size, align, file, line) -> reallocate(ptr, size, align));
    allocatorVtbl = BGFXAllocatorVtbl.calloc().realloc(realloc);
    allocator = BGFXAllocatorInterface.calloc().vtbl(allocatorVtbl);
    try (MemoryStack stack = MemoryStack.stackPush()) {
      BGFXInit init = BGFXInit.calloc(stack);
      bgfx_init_ctor(init);
      init.type(BGFX_RENDERER_TYPE_NOOP).allocator(allocator);
      init.resolution().width(1).height(1);
      assertTrue(bgfx_init(init));
    }
    drain();
  }

  @AfterEach
  void shutdown() {
    bgfx_shutdown();
    allocator.free();
    allocatorVtbl.free();
    realloc.free();
    assertTrue(allocations.isEmpty(), "BGFX allocations remain after shutdown: " + allocations);
  }

  private static void drain() {
    for (int i = 0; i < 4; i++) {
      bgfx_frame(false);
    }
  }

  private static TextRenderer3d renderer() {
    // Noop accepts the checked-in Metal binaries without creating a window or GPU context.
    return new TextRenderer3d(BGFX_RENDERER_TYPE_METAL, FONT);
  }

  private record Resources(
      int textures, int layouts, int uniforms, int shaders, int programs, int vertexBuffers) {
    static Resources capture() {
      drain();
      return new Resources(
          Short.toUnsignedInt(bgfx_get_stats().numTextures()),
          Short.toUnsignedInt(bgfx_get_stats().numVertexLayouts()),
          Short.toUnsignedInt(bgfx_get_stats().numUniforms()),
          Short.toUnsignedInt(bgfx_get_stats().numShaders()),
          Short.toUnsignedInt(bgfx_get_stats().numPrograms()),
          Short.toUnsignedInt(bgfx_get_stats().numVertexBuffers()));
    }
  }

  @Test
  void textureExhaustionDoesNotLeakAtlasUpload() throws Exception {
    List<Short> handles = new ArrayList<>();
    try {
      for (int i = 0; i <= bgfx_get_caps().limits().maxTextures(); i++) {
        short handle = bgfx_create_texture_2d(1, 1, false, 1, BGFX_TEXTURE_FORMAT_R8, 0, null);
        if (handle == BGFX_INVALID_HANDLE) break;
        handles.add(handle);
      }
      drain();
      long uploads = atlasUploads();
      BGFXEngine.ResourceException error =
          assertThrows(BGFXEngine.ResourceException.class, TextRenderer3dNativeTest::renderer);
      assertTrue(error.getMessage().contains("font texture"));
      drain();
      assertEquals(uploads, atlasUploads(), "failed texture creation leaked copied pixels");
    } finally {
      handles.forEach(h -> bgfx_destroy_texture(h));
    }
  }

  @Test
  void layoutExhaustionFailsBeforeAnyVertexUpload() {
    List<Short> handles = new ArrayList<>();
    try (BGFXVertexLayout layout = BGFXVertexLayout.calloc()) {
      bgfx_vertex_layout_begin(layout, BGFX_RENDERER_TYPE_NOOP);
      bgfx_vertex_layout_add(layout, BGFX_ATTRIB_POSITION, 3, BGFX_ATTRIB_TYPE_FLOAT, false, false);
      bgfx_vertex_layout_end(layout);
      for (int i = 0; i <= bgfx_get_caps().limits().maxVertexLayouts(); i++) {
        // Distinct layout hashes fill the native layout table without allocating vertex buffers.
        layout.hash(0x10000000 + i);
        short handle = bgfx_create_vertex_layout(layout);
        if (handle == BGFX_INVALID_HANDLE) break;
        handles.add(handle);
      }
      drain();
      Resources baseline = Resources.capture();
      BGFXEngine.ResourceException error =
          assertThrows(BGFXEngine.ResourceException.class, TextRenderer3dNativeTest::renderer);
      assertTrue(error.getMessage().contains("vertex layout"));
      assertEquals(baseline, Resources.capture());
    } finally {
      handles.forEach(h -> bgfx_destroy_vertex_layout(h));
    }
  }

  @Test
  void uniformExhaustionCleansEveryPartialReservationBeforeParsingShaders() {
    List<Short> handles = new ArrayList<>();
    try {
      for (int i = 0; i <= bgfx_get_caps().limits().maxUniforms(); i++) {
        short handle = bgfx_create_uniform("exhaust_" + i, BGFX_UNIFORM_TYPE_VEC4, 1);
        if (handle == BGFX_INVALID_HANDLE) break;
        handles.add(handle);
      }
      for (String resource : List.of("color uniform", "background uniform", "font sampler")) {
        Resources baseline = Resources.capture();
        BGFXEngine.ResourceException error =
            assertThrows(BGFXEngine.ResourceException.class, TextRenderer3dNativeTest::renderer);
        assertTrue(error.getMessage().contains(resource));
        assertEquals(baseline, Resources.capture());
        bgfx_destroy_uniform(handles.removeLast());
      }
    } finally {
      handles.forEach(h -> bgfx_destroy_uniform(h));
    }
  }

  @Test
  void vertexBufferExhaustionCleansFailedLabels() {
    Resources baseline = Resources.capture();
    TextRenderer3d renderer = renderer();
    List<Label> labels = new ArrayList<>();
    try {
      TextManager3d manager = new TextManager3d(renderer);
      BGFXEngine.ResourceException error =
          assertThrows(
              BGFXEngine.ResourceException.class,
              () -> {
                for (int i = 0; i <= bgfx_get_caps().limits().maxVertexBuffers(); i++) {
                  labels.add(manager.labelMaker("1", new Vector3f(), new Vector3f()));
                }
              });
      assertTrue(error.getMessage().contains("label vertex buffer"));
    } finally {
      labels.forEach(Label::dispose);
      renderer.dispose();
    }
    assertEquals(baseline, Resources.capture());
  }

  @Test
  void sharedShadersAndLayoutsSurviveDisposingAnotherRenderer() {
    Resources baseline = Resources.capture();
    TextRenderer3d first = renderer();
    TextRenderer3d second = renderer();
    try {
      first.dispose();
      TextManager3d manager = new TextManager3d(second);
      int buffers = Short.toUnsignedInt(bgfx_get_stats().numVertexBuffers());
      for (int cycle = 0; cycle < 100; cycle++) {
        List<Label> labels = new ArrayList<>();
        try {
          for (int i = 0; i < 205; i++) {
            labels.add(manager.labelMaker("11-22", new Vector3f(), new Vector3f()));
          }
        } finally {
          labels.forEach(Label::dispose);
          labels.forEach(Label::dispose);
        }
        drain();
        assertEquals(buffers, Short.toUnsignedInt(bgfx_get_stats().numVertexBuffers()));
      }
    } finally {
      first.dispose();
      second.dispose();
    }
    assertEquals(baseline, Resources.capture());
  }
}
