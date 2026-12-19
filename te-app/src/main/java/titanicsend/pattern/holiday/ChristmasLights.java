package titanicsend.pattern.holiday;

import heronarts.lx.LX;
import heronarts.lx.LXCategory;
import heronarts.lx.color.LXColor;
import heronarts.lx.parameter.CompoundParameter;
import heronarts.lx.parameter.DiscreteParameter;
import heronarts.lx.parameter.EnumParameter;
import titanicsend.model.TEEdgeModel;
import titanicsend.model.TEPanelModel;
import titanicsend.pattern.TEPattern;

/**
 * Old-fashioned string of Christmas lights wrapped around every edge: evenly spaced "bulbs" in
 * classic C9 colors, with a dim green wire between them. Panels can stay dark, fall gently with
 * twinkling snow, or glow warm like a window.
 */
@LXCategory("Holiday")
public class ChristmasLights extends TEPattern {

  public enum Mode {
    TWINKLE("Twinkle"),
    CHASE("Chase"),
    STEADY("Steady"),
    FADE("Color Fade");

    private final String label;

    Mode(String label) {
      this.label = label;
    }

    @Override
    public String toString() {
      return label;
    }
  }

  public enum Palette {
    CLASSIC("Classic", 0xFFFF1A10, 0xFF10E030, 0xFFFFB000, 0xFF1040FF, 0xFFFF5A00),
    RED_GREEN("Red/Green", 0xFFFF1A10, 0xFF10E030),
    WARM_WHITE("Warm White", 0xFFFFB060),
    CANDY_CANE("Candy Cane", 0xFFFF1A10, 0xFFFFF0E0),
    ICY("Icy", 0xFFE0F0FF, 0xFF60A0FF, 0xFF2050FF);

    private final String label;
    final int[] colors;

    Palette(String label, int... colors) {
      this.label = label;
      this.colors = colors;
    }

    @Override
    public String toString() {
      return label;
    }
  }

  public enum PanelMode {
    OFF("Off"),
    SNOW("Snow"),
    GLOW("Warm Glow");

    private final String label;

    PanelMode(String label) {
      this.label = label;
    }

    @Override
    public String toString() {
      return label;
    }
  }

  public final EnumParameter<Mode> mode =
      new EnumParameter<>("Mode", Mode.TWINKLE).setDescription("How the bulbs animate");

  public final EnumParameter<Palette> palette =
      new EnumParameter<>("Palette", Palette.CLASSIC).setDescription("Bulb colors");

  public final EnumParameter<PanelMode> panelMode =
      new EnumParameter<>("Panels", PanelMode.SNOW).setDescription("What the panels do");

  public final DiscreteParameter spacing =
      new DiscreteParameter("Spacing", 12, 4, 61).setDescription("LEDs from one bulb to the next");

  public final CompoundParameter bulbSize =
      new CompoundParameter("Bulb", 0.35, 0.1, 1).setDescription("Bulb width, relative to spacing");

  public final CompoundParameter speed =
      new CompoundParameter("Speed", 0.5, 0, 1).setDescription("Animation speed");

  public final CompoundParameter wire =
      new CompoundParameter("Wire", 0.06, 0, 0.3).setDescription("Brightness of the green wire");

  public final CompoundParameter snow =
      new CompoundParameter("Snow", 0.5, 0, 1).setDescription("Amount of snow / glow on panels");

  private static final int WIRE_COLOR = 0xFF0A5A14;
  private static final int SNOW_COLOR = 0xFFE8F0FF;
  private static final int GLOW_COLOR = 0xFFFF9A40;

  private double time = 0;

  public ChristmasLights(LX lx) {
    super(lx);
    addParameter("mode", this.mode);
    addParameter("palette", this.palette);
    addParameter("panels", this.panelMode);
    addParameter("spacing", this.spacing);
    addParameter("bulbSize", this.bulbSize);
    addParameter("speed", this.speed);
    addParameter("wire", this.wire);
    addParameter("snow", this.snow);
  }

  @Override
  protected void run(double deltaMs) {
    clearPixels();

    // Speed 0..1 maps to 0.1x..3x
    double rate = 0.1 + 2.9 * this.speed.getValue() * this.speed.getValue();
    this.time += deltaMs / 1000.0 * rate;

    renderEdges();
    renderPanels();

    updateVirtualColors(deltaMs);
  }

  private void renderEdges() {
    final int[] pal = this.palette.getEnum().colors;
    final Mode m = this.mode.getEnum();
    final int space = this.spacing.getValuei();
    final double halfBulb = Math.max(0.5, this.bulbSize.getValue() * space * 0.5);
    final double wireLevel = this.wire.getValue();

    int edgeOrdinal = 0;
    for (TEEdgeModel edge : this.modelTE.getEdges()) {
      // Offset bulbs on each edge so bulbs on short edges don't all start the same color
      final int edgeOffset = edgeOrdinal * 7;
      // Center the string of bulbs on the edge
      final double start = ((edge.size - 1) % space) * 0.5;

      for (TEEdgeModel.Point ep : edge.edgePoints) {
        double pos = (ep.i - start) / space;
        int bulb = (int) Math.round(pos);
        double dist = Math.abs(pos - bulb) * space; // LEDs from bulb center

        int globalBulb = bulb + edgeOffset;
        int bulbColor = pal[Math.floorMod(globalBulb, pal.length)];

        double shape = 0;
        if (dist < halfBulb) {
          // Soft round falloff: bright center, glowing rim
          double x = dist / halfBulb;
          shape = 1 - x * x;
        }

        double level = shape * bulbLevel(m, globalBulb);
        if (m == Mode.FADE) {
          bulbColor = fadeColor(pal, globalBulb);
        }

        int c = LXColor.BLACK;
        if (wireLevel > 0) {
          c = scale(WIRE_COLOR, wireLevel);
        }
        if (level > 0) {
          c = LXColor.add(c, scale(bulbColor, level));
        }
        this.colors[ep.point.index] = c;
      }
      edgeOrdinal++;
    }
  }

  /** Brightness of a bulb, 0..1, for the current mode and time. */
  private double bulbLevel(Mode m, int bulb) {
    switch (m) {
      case TWINKLE:
        {
          // Each bulb breathes at its own rate and phase, and now and then pops bright
          double h1 = hash(bulb);
          double h2 = hash(bulb * 31 + 17);
          double s = 0.5 + 0.5 * Math.sin(this.time * (1.5 + 2.5 * h1) * Math.PI + h2 * 2 * Math.PI);
          double level = 0.25 + 0.75 * s * s;
          // occasional sparkle
          long slot = (long) Math.floor(this.time * 2 + h1 * 10);
          if (hash((int) (slot * 7919 + bulb)) > 0.97) {
            double frac = this.time * 2 + h1 * 10 - slot;
            level = Math.max(level, 1 - frac);
          }
          return level;
        }
      case CHASE:
        {
          // Theater marquee: every third bulb lit, stepping along
          double phase = this.time * 3;
          int step = (int) Math.floor(phase);
          double frac = phase - step;
          int lit = Math.floorMod(step, 3);
          int prev = Math.floorMod(step - 1, 3);
          int which = Math.floorMod(bulb, 3);
          if (which == lit) return 0.15 + 0.85 * Math.min(1, frac * 4);
          if (which == prev) return 0.15 + 0.85 * Math.max(0, 1 - frac * 4);
          return 0.15;
        }
      case FADE:
        return 1;
      case STEADY:
      default:
        return 1;
    }
  }

  /** Slowly cross-fade each bulb through the palette. */
  private int fadeColor(int[] pal, int bulb) {
    if (pal.length == 1) return pal[0];
    double p = this.time * 0.4 + bulb;
    int i = (int) Math.floor(p);
    double f = p - i;
    f = f * f * (3 - 2 * f); // smoothstep
    int a = pal[Math.floorMod(i, pal.length)];
    int b = pal[Math.floorMod(i + 1, pal.length)];
    return LXColor.lerp(a, b, f);
  }

  private void renderPanels() {
    final PanelMode pm = this.panelMode.getEnum();
    if (pm == PanelMode.OFF) return;
    final double amount = this.snow.getValue();
    if (amount <= 0) return;

    if (pm == PanelMode.GLOW) {
      for (TEPanelModel panel : this.modelTE.getPanels()) {
        // Gentle candle flicker, unique per panel
        double h = hash(panel.points.length > 0 ? panel.points[0].index : 0);
        double flicker =
            0.85 + 0.1 * Math.sin(this.time * 3 + h * 20) + 0.05 * Math.sin(this.time * 7.3 + h * 5);
        for (TEPanelModel.Point pp : panel.panelPoints) {
          // brighter toward the middle of the panel
          double v = amount * 0.5 * flicker * (1 - 0.6 * pp.rn);
          this.colors[pp.point.index] = scale(GLOW_COLOR, v);
        }
      }
      return;
    }

    // SNOW: sparse flakes that fade in and out, falling (downward in y) over time
    final double density = 0.02 + 0.13 * amount;
    for (TEPanelModel panel : this.modelTE.getPanels()) {
      for (TEPanelModel.Point pp : panel.panelPoints) {
        int idx = pp.point.index;
        double h = hash(idx);
        // each pixel gets a new chance to be a flake every cycle
        double cyc = this.time * 0.6 + h * 13 - pp.point.yn * 2;
        long slot = (long) Math.floor(cyc);
        double frac = cyc - slot;
        if (hash((int) (slot * 104729 + idx)) < density) {
          double v = Math.sin(frac * Math.PI);
          this.colors[idx] = scale(SNOW_COLOR, v * v);
        }
      }
    }
  }

  private static int scale(int color, double level) {
    if (level >= 1) return color;
    if (level <= 0) return LXColor.BLACK;
    int r = (int) (((color >> 16) & 0xFF) * level);
    int g = (int) (((color >> 8) & 0xFF) * level);
    int b = (int) ((color & 0xFF) * level);
    return 0xFF000000 | (r << 16) | (g << 8) | b;
  }

  /** Deterministic pseudo-random 0..1 for an integer. */
  private static double hash(int n) {
    int x = n * 0x27d4eb2d;
    x ^= x >>> 15;
    x *= 0x85ebca6b;
    x ^= x >>> 13;
    x *= 0xc2b2ae35;
    x ^= x >>> 16;
    return (x & 0x7FFFFFFF) / (double) 0x7FFFFFFF;
  }
}
