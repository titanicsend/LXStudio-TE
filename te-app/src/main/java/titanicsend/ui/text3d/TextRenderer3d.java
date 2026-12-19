package titanicsend.ui.text3d;

import static org.lwjgl.bgfx.BGFX.BGFX_ATTRIB_COLOR0;
import static org.lwjgl.bgfx.BGFX.BGFX_ATTRIB_POSITION;
import static org.lwjgl.bgfx.BGFX.BGFX_ATTRIB_TEXCOORD0;
import static org.lwjgl.bgfx.BGFX.BGFX_ATTRIB_TYPE_FLOAT;
import static org.lwjgl.bgfx.BGFX.BGFX_ATTRIB_TYPE_UINT8;
import static org.lwjgl.bgfx.BGFX.BGFX_BUFFER_NONE;
import static org.lwjgl.bgfx.BGFX.BGFX_DISCARD_ALL;
import static org.lwjgl.bgfx.BGFX.BGFX_INVALID_HANDLE;
import static org.lwjgl.bgfx.BGFX.BGFX_SAMPLER_NONE;
import static org.lwjgl.bgfx.BGFX.BGFX_STATE_BLEND_ALPHA;
import static org.lwjgl.bgfx.BGFX.BGFX_STATE_DEPTH_TEST_LESS;
import static org.lwjgl.bgfx.BGFX.BGFX_STATE_WRITE_A;
import static org.lwjgl.bgfx.BGFX.BGFX_STATE_WRITE_RGB;
import static org.lwjgl.bgfx.BGFX.BGFX_STATE_WRITE_Z;
import static org.lwjgl.bgfx.BGFX.BGFX_TEXTURE_FORMAT_R8;
import static org.lwjgl.bgfx.BGFX.BGFX_UNIFORM_TYPE_SAMPLER;
import static org.lwjgl.bgfx.BGFX.BGFX_UNIFORM_TYPE_VEC4;
import static org.lwjgl.bgfx.BGFX.bgfx_copy;
import static org.lwjgl.bgfx.BGFX.bgfx_create_program;
import static org.lwjgl.bgfx.BGFX.bgfx_create_shader;
import static org.lwjgl.bgfx.BGFX.bgfx_create_texture_2d;
import static org.lwjgl.bgfx.BGFX.bgfx_create_uniform;
import static org.lwjgl.bgfx.BGFX.bgfx_create_vertex_buffer;
import static org.lwjgl.bgfx.BGFX.bgfx_create_vertex_layout;
import static org.lwjgl.bgfx.BGFX.bgfx_destroy_program;
import static org.lwjgl.bgfx.BGFX.bgfx_destroy_shader;
import static org.lwjgl.bgfx.BGFX.bgfx_destroy_texture;
import static org.lwjgl.bgfx.BGFX.bgfx_destroy_uniform;
import static org.lwjgl.bgfx.BGFX.bgfx_destroy_vertex_buffer;
import static org.lwjgl.bgfx.BGFX.bgfx_destroy_vertex_layout;
import static org.lwjgl.bgfx.BGFX.bgfx_get_renderer_name;
import static org.lwjgl.bgfx.BGFX.bgfx_set_state;
import static org.lwjgl.bgfx.BGFX.bgfx_set_texture;
import static org.lwjgl.bgfx.BGFX.bgfx_set_transform;
import static org.lwjgl.bgfx.BGFX.bgfx_set_vertex_buffer;
import static org.lwjgl.bgfx.BGFX.bgfx_submit;
import static org.lwjgl.bgfx.BGFX.bgfx_update_texture_2d;
import static org.lwjgl.bgfx.BGFX.bgfx_vertex_layout_add;
import static org.lwjgl.bgfx.BGFX.bgfx_vertex_layout_begin;
import static org.lwjgl.bgfx.BGFX.bgfx_vertex_layout_end;

import heronarts.glx.BGFXEngine;
import heronarts.glx.GLX;
import heronarts.glx.View;
import java.io.DataInputStream;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import org.lwjgl.bgfx.BGFX;
import org.lwjgl.bgfx.BGFXVertexLayout;
import org.lwjgl.system.MemoryUtil;

public class TextRenderer3d {
  private ByteBuffer fontTexture;
  private FloatBuffer colorBuffer;
  private FloatBuffer backgroundBuffer;
  private short textureHandle = BGFX_INVALID_HANDLE;
  private BGFXVertexLayout vertexLayout;
  private short vertexLayoutHandle = BGFX_INVALID_HANDLE;
  private short program = BGFX_INVALID_HANDLE;
  private short uniformTexture = BGFX_INVALID_HANDLE;
  private short uniformColor = BGFX_INVALID_HANDLE;
  private short uniformBackground = BGFX_INVALID_HANDLE;
  private ByteBuffer vsCode;
  private ByteBuffer fsCode;
  public float atlasWidth;
  public float atlasHeight;
  private final Map<Character, GlyphInfo> glyphs;

  public TextRenderer3d(GLX glx, String fontPath) {
    this(glx.bgfx.getRenderer(), fontPath);
  }

  TextRenderer3d(int renderer, String fontPath) {
    glyphs = new HashMap<>();
    try {
      fontTexture = readFontAtlas(fontPath, glyphs);
      this.textureHandle =
          requireHandle(
              bgfx_create_texture_2d(
                  (int) atlasWidth,
                  (int) atlasHeight,
                  false,
                  1,
                  BGFX_TEXTURE_FORMAT_R8,
                  BGFX_SAMPLER_NONE,
                  null),
              "font texture");
      // API 129 does not release initial pixel data when texture handle allocation
      // fails. Upload only after a valid mutable texture owns the update command.
      bgfx_update_texture_2d(
          this.textureHandle,
          0,
          0,
          0,
          0,
          (int) atlasWidth,
          (int) atlasHeight,
          bgfx_copy(this.fontTexture),
          0xffff);

      colorBuffer = MemoryUtil.memAllocFloat(4);
      backgroundBuffer = MemoryUtil.memAllocFloat(4);

      // 3 position floats, 2 texture coordinates, and 4 bytes of color per vertex.
      this.vertexLayout = BGFXVertexLayout.calloc();
      bgfx_vertex_layout_begin(this.vertexLayout, renderer);
      bgfx_vertex_layout_add(
          this.vertexLayout, BGFX_ATTRIB_POSITION, 3, BGFX_ATTRIB_TYPE_FLOAT, false, false);
      bgfx_vertex_layout_add(
          this.vertexLayout, BGFX_ATTRIB_TEXCOORD0, 2, BGFX_ATTRIB_TYPE_FLOAT, true, false);
      bgfx_vertex_layout_add(
          this.vertexLayout, BGFX_ATTRIB_COLOR0, 4, BGFX_ATTRIB_TYPE_UINT8, false, false);
      bgfx_vertex_layout_end(this.vertexLayout);
      // Reserve a layout before copying any vertex data. API 129 can return an
      // invalid vertex buffer without releasing its upload if layout allocation fails.
      this.vertexLayoutHandle =
          requireHandle(bgfx_create_vertex_layout(this.vertexLayout), "vertex layout");

      // Shader parsing acquires references to these same uniforms. Reserve them
      // first so uniform exhaustion cannot leave invalid handles inside a shader.
      this.uniformColor =
          requireHandle(bgfx_create_uniform("u_color", BGFX_UNIFORM_TYPE_VEC4, 1), "color uniform");
      this.uniformBackground =
          requireHandle(
              bgfx_create_uniform("u_background", BGFX_UNIFORM_TYPE_VEC4, 1), "background uniform");
      this.uniformTexture =
          requireHandle(
              bgfx_create_uniform("s_texFont", BGFX_UNIFORM_TYPE_SAMPLER, 1), "font sampler");

      this.vsCode = loadCustomBGFXShader(renderer, "vs_font3d");
      this.fsCode = loadCustomBGFXShader(renderer, "fs_font3d");
      short vertexShader = BGFX_INVALID_HANDLE;
      short fragmentShader = BGFX_INVALID_HANDLE;
      try {
        vertexShader =
            requireHandle(bgfx_create_shader(bgfx_copy(this.vsCode)), "font vertex shader");
        fragmentShader =
            requireHandle(bgfx_create_shader(bgfx_copy(this.fsCode)), "font fragment shader");
        this.program =
            requireHandle(bgfx_create_program(vertexShader, fragmentShader, false), "font program");
      } finally {
        // Retain explicit ownership even when shader/program creation fails partway through.
        if (vertexShader != BGFX_INVALID_HANDLE) {
          bgfx_destroy_shader(vertexShader);
        }
        if (fragmentShader != BGFX_INVALID_HANDLE) {
          bgfx_destroy_shader(fragmentShader);
        }
      }
    } catch (IOException x) {
      dispose();
      throw new RuntimeException("Unable to load 3D text shaders", x);
    } catch (RuntimeException | Error x) {
      dispose();
      throw x;
    }
  }

  private static short requireHandle(short handle, String resource) {
    if (handle == BGFX_INVALID_HANDLE) {
      throw new BGFXEngine.ResourceException("Could not create 3D text " + resource);
    }
    return handle;
  }

  // Reads the font atlas data file, builds the glyph map and returns a ByteBuffer
  // containing the font atlas texture data.
  public ByteBuffer readFontAtlas(String path, Map<Character, GlyphInfo> glyphs) {
    try (DataInputStream inStream = new DataInputStream(new FileInputStream(path))) {
      int glyphCount = inStream.readInt();
      atlasWidth = (float) inStream.readInt();
      atlasHeight = (float) inStream.readInt();

      // read glyph info and build glyph map
      for (int i = 0; i < glyphCount; i++) {
        int charWidth = inStream.readInt();
        int charHeight = inStream.readInt();
        int x = inStream.readInt();
        int y = inStream.readInt();
        char c = (char) (i + 32);
        GlyphInfo g = new GlyphInfo(charWidth, charHeight, x, y);
        glyphs.put(c, g);
      }
      // read image alpha texture data
      int imageSize = (int) (atlasWidth * atlasHeight);
      byte[] imageData = new byte[imageSize];
      inStream.readFully(imageData);
      return MemoryUtil.memAlloc(imageSize).put(imageData).flip();
    } catch (Exception e) {
      throw new IllegalArgumentException("Unable to read 3D font atlas: " + path, e);
    }
  }

  public ByteBuffer loadCustomBGFXShader(GLX glx, String name) throws IOException {
    return loadCustomBGFXShader(glx.bgfx.getRenderer(), name);
  }

  private ByteBuffer loadCustomBGFXShader(int rendererIdx, String name) throws IOException {

    // get the shader path for the current renderer
    // we support dx11, opengl, and metal

    String path = "resources/shaders/bgfx/";

    // TODO - be sure this stays correct if Chromatik updates bgfx
    // I'm paranoid now -- make sure the index is valid in case something
    // gets changed in BGFX again, and convert to enum value.
    if (rendererIdx >= 0 && rendererIdx < BGFXRendererType.values().length) {
      BGFXRendererType renderer = BGFXRendererType.values()[rendererIdx];

      switch (renderer) {
        case Direct3D11:
        case Direct3D12:
          path = path + "dx11/";
          break;
        case Metal:
          path = path + "metal/";
          break;
        case OpenGL:
          path = path + "glsl/";
          break;
        default:
          throw new IOException(
              "Custom shaders are not currently supported on "
                  + bgfx_get_renderer_name(rendererIdx));
      }
    } else {
      throw new IOException("Unknown renderer index: " + rendererIdx);
    }

    try {
      path = path + name + ".bin";

      // read file into a native buffer
      byte[] fileData = Files.readAllBytes(Path.of(path));
      ByteBuffer outBuf = MemoryUtil.memAlloc(fileData.length);
      outBuf.put(fileData);
      outBuf.flip();
      return outBuf;

    } catch (IOException e) {
      throw new IOException("Unable to load shader " + name + " from " + path, e);
    }
  }

  public void buildRenderBuffers(TextManager3d t, Label l) {

    int lineWidth = getWidth(l.text);

    float drawX = t.getFontScale() * -lineWidth / 2f;
    float drawY = t.getFontScale() * -getHeight(l.text) / 2f;
    float drawZ = 0;

    // Uploads use BGFX-owned copies so rebuilding or disposing a label cannot
    // free data that the native render thread is still reading.
    if (l.vbh != BGFX_INVALID_HANDLE) {
      bgfx_destroy_vertex_buffer(l.vbh);
      l.vbh = BGFX_INVALID_HANDLE;
    }
    if (l.vertexBuffer != null) {
      MemoryUtil.memFree(l.vertexBuffer);
      l.vertexBuffer = null;
    }

    // vertex layout - 3 position coords, 2 texture coords, 4 bytes of color
    int bytesPerVertex = 5 * Float.BYTES + 4 * Byte.BYTES;
    l.vertexBuffer = MemoryUtil.memAlloc(l.vertexCount * bytesPerVertex);

    // generate quads and triangle strip data for the entire
    // string centered at origin (0,0,0).  Then translate and rotate
    // to the correct position at frame generation time.
    for (int i = 0; i < l.text.length(); i++) {
      GlyphInfo g = glyphs.get(l.text.charAt(i));
      float glyphHeight = g.height * t.getFontScale();
      float glyphWidth = g.width * t.getFontScale();

      //
      // Glyph vertex layout:
      // TODO - glyphs may be upside down on OpenGL.  No way to test this ATM.
      // 0 --- 1
      // |  /  |
      // 3 --- 2
      // the two triangles are [0,1,3] and [3,1,2]

      // glyph vertex 0
      l.vertexBuffer.putFloat(drawX);
      l.vertexBuffer.putFloat(drawY);
      l.vertexBuffer.putFloat(drawZ);
      l.vertexBuffer.putFloat(g.x / atlasWidth);
      l.vertexBuffer.putFloat((g.y + g.height) / atlasHeight);
      l.vertexBuffer.putInt(l.color);

      // vertex 1
      l.vertexBuffer.putFloat(drawX + glyphWidth);
      l.vertexBuffer.putFloat(drawY);
      l.vertexBuffer.putFloat(drawZ);
      l.vertexBuffer.putFloat((g.x + g.width) / atlasWidth);
      l.vertexBuffer.putFloat((g.y + g.height) / atlasHeight);
      l.vertexBuffer.putInt(l.color);

      // vertex 3
      l.vertexBuffer.putFloat(drawX);
      l.vertexBuffer.putFloat(drawY + glyphHeight);
      l.vertexBuffer.putFloat(drawZ);
      l.vertexBuffer.putFloat(g.x / atlasWidth);
      l.vertexBuffer.putFloat(g.y / atlasHeight);
      l.vertexBuffer.putInt(l.color);

      // vertex 3
      l.vertexBuffer.putFloat(drawX);
      l.vertexBuffer.putFloat(drawY + glyphHeight);
      l.vertexBuffer.putFloat(drawZ);
      l.vertexBuffer.putFloat(g.x / atlasWidth);
      l.vertexBuffer.putFloat(g.y / atlasHeight);
      l.vertexBuffer.putInt(l.color);

      // vertex 1
      l.vertexBuffer.putFloat(drawX + glyphWidth);
      l.vertexBuffer.putFloat(drawY);
      l.vertexBuffer.putFloat(drawZ);
      l.vertexBuffer.putFloat((g.x + g.width) / atlasWidth);
      l.vertexBuffer.putFloat((g.y + g.height) / atlasHeight);
      l.vertexBuffer.putInt(l.color);

      // vertex 2
      l.vertexBuffer.putFloat(drawX + glyphWidth);
      l.vertexBuffer.putFloat(drawY + glyphHeight);
      l.vertexBuffer.putFloat(drawZ);
      l.vertexBuffer.putFloat((g.x + g.width) / atlasWidth);
      l.vertexBuffer.putFloat(g.y / atlasHeight);
      l.vertexBuffer.putInt(l.color);

      drawX += glyphWidth;
    }

    l.vertexBuffer.flip();
    l.vbh =
        requireHandle(
            bgfx_create_vertex_buffer(bgfx_copy(l.vertexBuffer), vertexLayout, BGFX_BUFFER_NONE),
            "label vertex buffer");
  }

  // convert color to float array and place in uniform buffer
  public void setColorUniform(int color, FloatBuffer buffer) {
    buffer.put(0, (float) (color >>> 16 & 0xFF) / 255.0F);
    buffer.put(1, (float) (color >>> 8 & 0xFF) / 255.0F);
    buffer.put(2, (float) (color & 0xFF) / 255.0F);
    buffer.put(3, (float) (color >>> 24 & 0xFF) / 255.0F);
  }

  /**
   * Gets the width of the specified text.
   *
   * @param text A text string
   * @return The width of the specified text in pixels
   */
  public int getWidth(String text) {
    int lineWidth = 0;
    for (int i = 0; i < text.length(); i++) {
      char c = text.charAt(i);
      GlyphInfo g = glyphs.get(c);
      lineWidth += (int) g.width;
    }
    // just to make sure we don't get any negative width control characters...
    return Math.max(0, lineWidth);
  }

  public int getHeight(String text) {
    int lineHeight = 0;
    for (int i = 0; i < text.length(); i++) {
      char c = text.charAt(i);
      GlyphInfo g = glyphs.get(c);
      lineHeight = Math.max(lineHeight, (int) g.height);
    }
    return lineHeight;
  }

  public void draw(View view, Label l) {
    l.modelMatrix.get(l.modelMatrixBuf);
    bgfx_set_transform(l.modelMatrixBuf);
    setColorUniform(l.color, colorBuffer);
    setColorUniform(l.background, backgroundBuffer);
    BGFX.bgfx_set_uniform(uniformColor, colorBuffer, 1);
    BGFX.bgfx_set_uniform(uniformBackground, backgroundBuffer, 1);
    bgfx_set_texture(0, this.uniformTexture, textureHandle, BGFX_SAMPLER_NONE);
    final long state =
        BGFX_STATE_WRITE_RGB
            | BGFX_STATE_WRITE_A
            | BGFX_STATE_WRITE_Z
            | BGFX_STATE_BLEND_ALPHA
            | BGFX_STATE_DEPTH_TEST_LESS;

    bgfx_set_state(state, 0);
    bgfx_set_vertex_buffer(0, l.vbh, 0, l.vertexCount);
    bgfx_submit(view.getId(), this.program, 0, BGFX_DISCARD_ALL);
  }

  public void dispose() {
    if (this.textureHandle != BGFX_INVALID_HANDLE) {
      bgfx_destroy_texture(this.textureHandle);
      this.textureHandle = BGFX_INVALID_HANDLE;
    }
    if (this.uniformTexture != BGFX_INVALID_HANDLE) {
      bgfx_destroy_uniform(this.uniformTexture);
      this.uniformTexture = BGFX_INVALID_HANDLE;
    }
    if (this.uniformColor != BGFX_INVALID_HANDLE) {
      bgfx_destroy_uniform(this.uniformColor);
      this.uniformColor = BGFX_INVALID_HANDLE;
    }
    if (this.uniformBackground != BGFX_INVALID_HANDLE) {
      bgfx_destroy_uniform(this.uniformBackground);
      this.uniformBackground = BGFX_INVALID_HANDLE;
    }
    if (this.program != BGFX_INVALID_HANDLE) {
      bgfx_destroy_program(this.program);
      this.program = BGFX_INVALID_HANDLE;
    }
    MemoryUtil.memFree(this.fontTexture);
    MemoryUtil.memFree(this.vsCode);
    MemoryUtil.memFree(this.fsCode);
    MemoryUtil.memFree(this.colorBuffer);
    MemoryUtil.memFree(this.backgroundBuffer);
    this.fontTexture = null;
    this.vsCode = null;
    this.fsCode = null;
    this.colorBuffer = null;
    this.backgroundBuffer = null;
    if (this.vertexLayoutHandle != BGFX_INVALID_HANDLE) {
      bgfx_destroy_vertex_layout(this.vertexLayoutHandle);
      this.vertexLayoutHandle = BGFX_INVALID_HANDLE;
    }
    if (this.vertexLayout != null) {
      this.vertexLayout.free();
      this.vertexLayout = null;
    }
  }
}
