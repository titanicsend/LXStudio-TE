package titanicsend.pattern.ian;

import heronarts.lx.LX;
import heronarts.lx.LXCategory;
import heronarts.lx.color.LXColor;
import heronarts.lx.model.LXPoint;
import java.util.Random;
import java.util.Set;
import titanicsend.model.TEEdgeModel;
import titanicsend.model.TEPanelModel;
import titanicsend.pattern.TEPerformancePattern;
import titanicsend.pattern.jon.TEControlTag;
import titanicsend.pattern.yoffa.framework.TEShaderView;
import titanicsend.util.TEColor;

/**
 * Peak Eruption: a sound-reactive pattern that lights only the peak of the car, the region just
 * below its highest vertex (30). Everything else is left transparent, so other channels show
 * through.
 *
 * <ul>
 *   <li>Volume: a glowing ember at the summit that grows down the peak as the music gets louder.
 *   <li>Bass hits: shockwaves erupt from the summit and roll down the peak.
 *   <li>Treble: sparks crackle across the peak.
 *   <li>Wow Trigger: fires a shockwave by hand.
 * </ul>
 *
 * With no audio input, it runs on the beat instead: a shockwave every beat at the current BPM, a
 * breathing ember, and steady sparks.
 *
 * Controls: Size = how far down from the summit counts as the peak. Speed = shockwave speed.
 * Quantity = spark density. Wow1 = ember glow amount. Wow2 = shockwave width. Level reactivity
 * scales the ember and waves, frequency reactivity scales the sparks.
 */
@LXCategory("Combo FG")
public class PeakEruption extends TEPerformancePattern {

  /** Highest vertex on the car: the summit of the peak. */
  private static final int SUMMIT_VERTEX = 30;

  private static final int MAX_WAVES = 8;

  /** Edges below the peak that are always included. Shockwaves roll on down into them. */
  private static final Set<String> EXTRA_EDGES = Set.of("119-121");

  // How far below the peak (in peak-lengths) the lowest lit point is, so waves live long enough
  // to reach the extra edges.
  private double frameMaxD = 1;
  private double lastMaxD = 1;

  // Shockwave state. Position is 0 at the summit and 1 at the bottom of the peak region.
  private final double[] wavePos = new double[MAX_WAVES];
  private final double[] waveStrength = new double[MAX_WAVES];
  private int nextWave = 0;

  // Per-point spark brightness, 0..1, decaying every frame.
  private float[] spark = new float[0];
  private final Random random = new Random();

  /** Below this volume we treat the input as silent and run on the beat instead. */
  private static final double SILENCE_LEVEL = 0.02;

  private double beatPhase = 0;
  private double ember = 0;
  private boolean manualTrigger = false;

  public PeakEruption(LX lx) {
    super(lx, TEShaderView.ALL_POINTS);

    controls.setRange(TEControlTag.SIZE, 0.35, 0.05, 1.0).setLabel(TEControlTag.SIZE, "Peak");
    controls.setRange(TEControlTag.SPEED, 0.6, 0.05, 2.0);
    controls.setRange(TEControlTag.QUANTITY, 0.5, 0.0, 1.0).setLabel(TEControlTag.QUANTITY, "Sparks");
    controls.setRange(TEControlTag.WOW1, 0.6, 0.0, 1.0).setLabel(TEControlTag.WOW1, "Ember");
    controls.setRange(TEControlTag.WOW2, 0.12, 0.02, 0.5).setLabel(TEControlTag.WOW2, "WaveWid");
    controls.setValue(TEControlTag.LEVELREACTIVITY, 1.0);
    controls.setValue(TEControlTag.FREQREACTIVITY, 1.0);

    controls.markUnused(controls.getLXControl(TEControlTag.XPOS));
    controls.markUnused(controls.getLXControl(TEControlTag.YPOS));
    controls.markUnused(controls.getLXControl(TEControlTag.ANGLE));
    controls.markUnused(controls.getLXControl(TEControlTag.SPIN));
    controls.markUnused(controls.getLXControl(TEControlTag.TWIST));

    addCommonControls();
  }

  @Override
  protected void onWowTrigger(boolean on) {
    if (on) {
      manualTrigger = true;
    }
  }

  private void launchWave(double strength) {
    wavePos[nextWave] = 0;
    waveStrength[nextWave] = strength;
    nextWave = (nextWave + 1) % MAX_WAVES;
  }

  @Override
  protected void runTEAudioPattern(double deltaMs) {
    clearPixels();

    // Find the summit. Fall back to the top of the model if vertex 30 isn't in the current model.
    // Vertices in the dynamic model have no coordinates, so measure from the edges' own end
    // points: the summit is where edges touching vertex 30 end, the floor is the lowest end point.
    float summitY = Float.NEGATIVE_INFINITY;
    float floorY = Float.POSITIVE_INFINITY;
    float topY = Float.NEGATIVE_INFINITY;
    for (TEEdgeModel edge : modelTE.getEdges()) {
      if (edge.points.length == 0) {
        continue;
      }
      LXPoint first = edge.points[0];
      LXPoint last = edge.points[edge.points.length - 1];
      if (edge.v0 != null && edge.v0.id == SUMMIT_VERTEX) {
        summitY = Math.max(summitY, first.y);
      }
      if (edge.v1 != null && edge.v1.id == SUMMIT_VERTEX) {
        summitY = Math.max(summitY, last.y);
      }
      floorY = Math.min(floorY, Math.min(first.y, last.y));
      topY = Math.max(topY, Math.max(first.y, last.y));
    }
    if (topY == Float.NEGATIVE_INFINITY) {
      return; // no edges in the model
    }
    if (summitY == Float.NEGATIVE_INFINITY) {
      summitY = topY; // vertex 30 not in this model: use the highest edge point
    }
    float depth = (float) (getSize() * (summitY - floorY));
    if (depth <= 0) {
      return;
    }
    float bottomY = summitY - depth;

    if (spark.length != colors.length) {
      spark = new float[colors.length];
    }

    double dt = deltaMs / 1000.0;
    double levelReact = getLevelReactivity();
    double freqReact = getFrequencyReactivity();

    double bps = lx.engine.tempo.bpm() / 60.0;

    // No audio coming in? Run on the beat instead: our own clock at the BPM shown in the top bar.
    boolean silent = volumeLevel < SILENCE_LEVEL;
    double prevPhase = beatPhase;
    beatPhase = (beatPhase + bps * dt) % 1.0;
    boolean onBeat = beatPhase < prevPhase;

    // Ember: smoothed volume, quick to rise, slow to fall. Breathes with the beat when silent.
    double targetEmber =
        silent
            ? 0.45 + 0.25 * Math.cos(beatPhase * Math.PI * 2)
            : Math.min(1, volumeLevel * levelReact * 1.5);
    double rate = targetEmber > ember ? 12 : 2;
    ember += (targetEmber - ember) * Math.min(1, rate * dt);

    // Launch shockwaves on bass hits, on the beat when silent, or by the manual trigger.
    if (!silent && bassHit && levelReact > 0) {
      launchWave(Math.min(1, 0.5 + bassLevel * levelReact));
    }
    if (silent && onBeat) {
      launchWave(0.9);
    }
    if (manualTrigger) {
      launchWave(1);
      manualTrigger = false;
    }

    // Advance waves: Speed is in peak-lengths per beat (tempo-synced like other TE patterns).
    double advance = getSpeed() * bps * dt;
    for (int w = 0; w < MAX_WAVES; w++) {
      if (waveStrength[w] > 0) {
        wavePos[w] += advance;
        waveStrength[w] *= Math.pow(0.35, dt); // fade as it rolls down
        if (wavePos[w] > lastMaxD + 0.3 || waveStrength[w] < 0.02) {
          waveStrength[w] = 0;
        }
      }
    }

    // Sparks: chance per point per frame scales with treble and the Sparks control.
    double sparkDrive = silent ? 0.4 : trebleLevel * freqReact;
    double sparkChance = getQuantity() * sparkDrive * 0.02 * (deltaMs / 16.0);
    float sparkDecay = (float) Math.pow(0.02, dt);

    int waveColor = calcColor();
    int sparkColor = calcColor2();
    double emberAmount = getWow1();
    double halfWidth = getWow2();

    lastMaxD = frameMaxD;
    frameMaxD = 1;
    for (TEEdgeModel edge : modelTE.getEdges()) {
      boolean extra = EXTRA_EDGES.contains(edge.getId());
      for (LXPoint p : edge.points) {
        renderPoint(p, summitY, bottomY, depth, emberAmount, halfWidth, sparkChance, sparkDecay,
            waveColor, sparkColor, extra);
      }
    }
    for (TEPanelModel panel : modelTE.getPanels()) {
      for (LXPoint p : panel.points) {
        renderPoint(p, summitY, bottomY, depth, emberAmount, halfWidth, sparkChance, sparkDecay,
            waveColor, sparkColor, false);
      }
    }
  }

  private void renderPoint(
      LXPoint p,
      float summitY,
      float bottomY,
      float depth,
      double emberAmount,
      double halfWidth,
      double sparkChance,
      float sparkDecay,
      int waveColor,
      int sparkColor,
      boolean extra) {
    if (p.y < bottomY && !extra) {
      return; // not part of the peak: leave transparent
    }
    int i = p.index;

    // 0 at the summit, 1 at the bottom of the peak. Extra edges below the peak go past 1, so
    // shockwaves keep rolling down into them.
    double d = Math.max(0, (summitY - p.y) / depth);
    frameMaxD = Math.max(frameMaxD, d);
    // Soft fade over the bottom 15% of the peak so it doesn't end in a hard line. Extra edges
    // are always shown in full.
    double edgeFade = extra ? 1 : Math.min(1, (1 - d) / 0.15);

    // Ember: glows from the summit down, reaching further as the music gets louder.
    double emberReach = 0.15 + 0.85 * ember;
    double emberBri = emberAmount * ember * Math.max(0, 1 - d / emberReach);
    emberBri *= 0.85 + 0.15 * Math.sin(getTime() * 3 + p.x * 0.05 + p.z * 0.05);

    // Shockwaves.
    double waveBri = 0;
    for (int w = 0; w < MAX_WAVES; w++) {
      if (waveStrength[w] > 0) {
        double dist = Math.abs(d - wavePos[w]) / halfWidth;
        if (dist < 1) {
          double shape = 1 - dist;
          waveBri += waveStrength[w] * shape * shape;
        }
      }
    }
    waveBri = Math.min(1, waveBri);

    // Sparks.
    float s = spark[i] * sparkDecay;
    if (random.nextDouble() < sparkChance) {
      s = 1;
    }
    spark[i] = s;

    int c =
        TEColor.setBrightness(
            getGradientColor((float) Math.min(1, d)), (float) (emberBri * edgeFade));
    if (waveBri > 0) {
      c = LXColor.add(c, TEColor.setBrightness(waveColor, (float) (waveBri * edgeFade)));
    }
    if (s > 0.01f) {
      c = LXColor.add(c, TEColor.setBrightness(sparkColor, (float) (s * edgeFade)));
    }
    colors[i] = c;
  }
}
