package titanicsend.pattern.brook;

import heronarts.lx.LX;
import heronarts.lx.LXCategory;
import heronarts.lx.color.LXColor;
import heronarts.lx.model.LXPoint;
import heronarts.lx.parameter.BooleanParameter;
import heronarts.lx.parameter.CompoundParameter;
import heronarts.lx.structure.JsonFixture;
import heronarts.lx.structure.LXFixture;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import titanicsend.model.TEEdgeModel;
import titanicsend.pattern.TEPattern;

/**
 * Green Rain: small lights run down every edge of the car, from the edge's higher end to its lower
 * end, each leaving a trail that fades out behind it. The color shifts along each edge, from green
 * where the drop starts, to white in the middle, to red where it finishes. Each edge starts a new drop after a short random
 * wait. Panels stay dark.
 *
 * <p>Controls: Speed = how fast drops run, in LEDs per second. Trail = tail length in LEDs.
 * Interval = average wait in seconds before an edge drops again.
 *
 * <p>Test: a mapping check. Every edge drops at the same moment and the same speed, starting from
 * the LED where data enters the bar (the fixture's first LED on its controller output, taking its
 * Reverse setting into account). On a correctly mapped bar the white head appears right at the
 * bar's data-in end. If it appears a few LEDs in, or on the neighboring bar, the LED counts or
 * offsets in that chain are off.
 */
@LXCategory("Brook Experiments")
public class GreenRain extends TEPattern {


  public final CompoundParameter speed =
      new CompoundParameter("Speed", 60, 5, 300)
          .setDescription("How fast the drops run along the edges, in LEDs per second");

  public final CompoundParameter trail =
      new CompoundParameter("Trail", 100, 2, 200)
          .setDescription("Length of the fading tail, in LEDs");

  public final CompoundParameter interval =
      new CompoundParameter("Interval", 0.25, 0, 6)
          .setDescription("Average wait in seconds before an edge drops again");

  public final BooleanParameter test =
      new BooleanParameter("Test", false)
          .setDescription(
              "Mapping check: all edges drop together at the same speed from their data-in LED");

  private static final int TEST_HEAD_COLOR = LXColor.WHITE;

  private final Random random = new Random();

  // Test mode: one shared drop for every edge.
  private double testHead = Double.MAX_VALUE;
  private double testWait = 0;

  // Per edge: head position in LEDs from the edge's top end, speed multiplier, and wait time left.
  // A head below zero (or past the end with its tail) means the edge is between drops.
  private double[] head = new double[0];
  private double[] rate = new double[0];
  private double[] wait = new double[0];

  public GreenRain(LX lx) {
    super(lx);
    addParameter("speed", this.speed);
    addParameter("trail", this.trail);
    addParameter("interval", this.interval);
    addParameter("test", this.test);
  }

  /**
   * For each fixture, keyed by the index of its first point: true if its Reverse setting is on, which
   * means data enters the bar at its last point instead of its first.
   */
  private Map<Integer, Boolean> reversedByFirstPoint() {
    Map<Integer, Boolean> map = new HashMap<>();
    for (LXFixture fixture : lx.structure.fixtures) {
      if (!(fixture instanceof JsonFixture json) || fixture.points.isEmpty()) {
        continue;
      }
      for (JsonFixture.ParameterDefinition def : json.getJsonParameters()) {
        if ("reverse".equals(def.name) && def.booleanParameter != null) {
          map.put(fixture.points.get(0).index, def.booleanParameter.isOn());
        }
      }
    }
    return map;
  }

  private double randomRate() {
    return 0.6 + this.random.nextDouble() * 0.8;
  }

  /** Make room for every edge, starting each one at a random wait so they don't all drop at once. */
  private void resize(int numEdges) {
    this.head = new double[numEdges];
    this.rate = new double[numEdges];
    this.wait = new double[numEdges];
    for (int i = 0; i < numEdges; i++) {
      this.head[i] = Double.MAX_VALUE;
      this.rate[i] = randomRate();
      this.wait[i] = this.random.nextDouble() * 3;
    }
  }

  @Override
  protected void run(double deltaMs) {
    double dt = deltaMs / 1000.0;
    double trailLen = this.trail.getValue();
    double step = this.speed.getValue() * dt;

    for (LXPoint p : model.points) {
      colors[p.index] = LXColor.BLACK;
    }

    List<TEEdgeModel> edges = this.modelTE.getEdges();
    if (this.head.length != edges.size()) {
      resize(edges.size());
    }

    if (this.test.isOn()) {
      runTest(edges, step, trailLen, dt);
      this.updateVirtualColors(deltaMs);
      return;
    }

    for (int e = 0; e < edges.size(); e++) {
      LXPoint[] points = edges.get(e).points;
      int n = points.length;
      if (n == 0) {
        continue;
      }

      // Move this edge's drop. Once its tail has run off the bottom end, wait, then start again.
      if (this.head[e] - trailLen > n) {
        this.wait[e] -= dt;
        if (this.wait[e] <= 0) {
          this.head[e] = 0;
          this.rate[e] = randomRate();
          this.wait[e] = this.interval.getValue() * (0.3 + this.random.nextDouble() * 1.4);
        }
        continue;
      }
      this.head[e] += step * this.rate[e];

      // Run from whichever end of the edge is higher on the car.
      boolean topFirst = points[0].y >= points[n - 1].y;
      int headLed = (int) this.head[e];
      for (int i = 0; i < n; i++) {
        double behind = this.head[e] - i; // LEDs behind the head: 0 at the head, growing up the tail
        if (behind < 0 || behind >= trailLen) {
          continue;
        }
        LXPoint p = points[topFirst ? i : n - 1 - i];
        if (this.modelTE.isGapPoint(p)) {
          continue;
        }
        // Green at the start of the edge, white in the middle, red at the finish.
        double along = n > 1 ? (double) i / (n - 1) : 0;
        double b = 1;
        if (i != headLed) {
          double t = 1 - behind / trailLen;
          b = t * t;
        }
        colors[p.index] = gradient(along, b);
      }
    }

    this.updateVirtualColors(deltaMs);
  }

  /** Green (along = 0) to white (along = 0.5) to red (along = 1), scaled by brightness b. */
  private static int gradient(double along, double b) {
    double r, g, bl;
    if (along < 0.5) {
      // Green to white: red and blue come up.
      double u = along * 2;
      r = u;
      g = 1;
      bl = u;
    } else {
      // White to red: green and blue go down.
      double u = (along - 0.5) * 2;
      r = 1;
      g = 1 - u;
      bl = 1 - u;
    }
    return LXColor.rgb((int) (255 * r * b), (int) (255 * g * b), (int) (255 * bl * b));
  }

  /** Mapping check: one drop on every edge at once, each starting from its data-in LED. */
  private void runTest(List<TEEdgeModel> edges, double step, double trailLen, double dt) {
    int longest = 0;
    for (TEEdgeModel edge : edges) {
      longest = Math.max(longest, edge.points.length);
    }

    // Once the drop has run off the end of the longest edge, wait, then start every edge again.
    if (this.testHead - trailLen > longest) {
      this.testWait -= dt;
      if (this.testWait > 0) {
        return;
      }
      this.testHead = 0;
      this.testWait = this.interval.getValue();
    } else {
      this.testHead += step;
    }

    Map<Integer, Boolean> reversed = reversedByFirstPoint();
    int headLed = (int) this.testHead;
    for (TEEdgeModel edge : edges) {
      LXPoint[] points = edge.points;
      int n = points.length;
      if (n == 0) {
        continue;
      }
      // Data enters at the first point, or the last one if the fixture is reversed.
      boolean dataAtEnd = reversed.getOrDefault(points[0].index, false);
      for (int i = 0; i < n; i++) {
        double behind = this.testHead - i;
        if (behind < 0 || behind >= trailLen) {
          continue;
        }
        LXPoint p = points[dataAtEnd ? n - 1 - i : i];
        if (i == headLed) {
          colors[p.index] = TEST_HEAD_COLOR;
        } else {
          double t = 1 - behind / trailLen;
          double b = t * t;
          colors[p.index] = LXColor.rgb(0, (int) (255 * b), (int) (40 * b));
        }
      }
    }
  }
}
