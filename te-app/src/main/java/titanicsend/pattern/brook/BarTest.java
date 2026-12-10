package titanicsend.pattern.brook;

import heronarts.lx.LX;
import heronarts.lx.LXCategory;
import heronarts.lx.color.LXColor;
import heronarts.lx.model.LXPoint;
import heronarts.lx.parameter.TriggerParameter;
import java.util.List;
import java.util.Random;
import titanicsend.model.TEEdgeModel;
import titanicsend.pattern.TEPattern;

/**
 * Bar Test: lights every edge solid in its own random color, so you can see where one bar ends and
 * the next begins. If a bar shows two colors, part of it is getting another bar's data (its LED
 * count or offset is off). Panels stay dark.
 *
 * <p>Shuffle: pick new random colors.
 */
@LXCategory("Brook Experiments")
public class BarTest extends TEPattern {

  public final TriggerParameter shuffle =
      new TriggerParameter("Shuffle", this::pickColors).setDescription("Pick new random colors");

  private final Random random = new Random();

  private int[] edgeColors = new int[0];

  public BarTest(LX lx) {
    super(lx);
    addParameter("shuffle", this.shuffle);
  }

  /**
   * One bright, fully saturated color per edge. Hues step around the color wheel by the golden
   * ratio from a random start, so edges next to each other in the list don't get similar colors.
   */
  private void pickColors() {
    int n = this.modelTE.getEdges().size();
    this.edgeColors = new int[n];
    double hue = this.random.nextDouble();
    for (int i = 0; i < n; i++) {
      hue = (hue + 0.618033988749895) % 1;
      this.edgeColors[i] = LXColor.hsb(360 * hue, 100, 100);
    }
  }

  @Override
  protected void run(double deltaMs) {
    for (LXPoint p : model.points) {
      colors[p.index] = LXColor.BLACK;
    }

    List<TEEdgeModel> edges = this.modelTE.getEdges();
    if (this.edgeColors.length != edges.size()) {
      pickColors();
    }

    for (int e = 0; e < edges.size(); e++) {
      int color = this.edgeColors[e];
      for (LXPoint p : edges.get(e).points) {
        colors[p.index] = color;
      }
    }

    this.updateVirtualColors(deltaMs);
  }
}
