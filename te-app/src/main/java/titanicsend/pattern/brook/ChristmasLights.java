package titanicsend.pattern.brook;

import heronarts.lx.LX;
import heronarts.lx.LXCategory;
import heronarts.lx.color.LXColor;
import heronarts.lx.model.LXPoint;
import heronarts.lx.parameter.CompoundParameter;
import heronarts.lx.parameter.DiscreteParameter;
import titanicsend.pattern.TEPattern;

/**
 * Christmas Lights: repeating sections of white, green and red along every strip on the car.
 *
 * <p>Controls: Section = LEDs per color section. Speed = how fast the sections crawl along the
 * strips (LEDs per second, starts at 10, negative runs the other way, 0 holds still).
 */
@LXCategory("Brook Experiments")
public class ChristmasLights extends TEPattern {

  private static final int[] COLORS = {
    LXColor.rgb(255, 255, 255), // white
    LXColor.rgb(0, 255, 0), // green
    LXColor.rgb(255, 0, 0), // red
  };

  public final DiscreteParameter sectionSize =
      new DiscreteParameter("Section", 10, 1, 101)
          .setDescription("Number of LEDs in each color section");

  public final CompoundParameter speed =
      new CompoundParameter("Speed", 10, -30, 30)
          .setDescription("LEDs per second the sections move along the strips; 0 holds still");

  private double offset = 0;

  public ChristmasLights(LX lx) {
    super(lx);
    addParameter("sectionSize", this.sectionSize);
    addParameter("speed", this.speed);
  }

  @Override
  protected void run(double deltaMs) {
    int size = this.sectionSize.getValuei();
    int period = size * COLORS.length;
    this.offset = (this.offset + this.speed.getValue() * deltaMs / 1000.0) % period;
    if (this.offset < 0) {
      this.offset += period;
    }
    int shift = (int) this.offset;

    for (LXPoint p : model.points) {
      if (this.modelTE.isGapPoint(p)) {
        continue;
      }
      int pos = Math.floorMod(p.index - shift, period);
      colors[p.index] = COLORS[pos / size];
    }

    this.updateVirtualColors(deltaMs);
  }
}
