package heronarts.lx.structure;

import heronarts.lx.LX;
import heronarts.lx.model.LXModel;
import heronarts.lx.model.LXPoint;
import java.io.File;
import java.util.*;

/** Headless integration check against the real LX fixture parser; never starts the engine. */
public class VerifyEdgeChains {
  static void require(boolean condition, String message) {
    if (!condition) throw new AssertionError(message);
  }

  static void collect(LX lx, LXFixture fixture, Map<String, String> edges) {
    if (fixture instanceof JsonFixture json) {
      require(!json.error.isOn() && !json.warning.isOn(), json.errorMessage.getString() + json.warnings);
    }
    LXModel model = fixture.toModel();
    String id = model.meta("edgeId");
    if (id != null) {
      Map<String, String> params = new TreeMap<>();
      for (JsonFixture.ParameterDefinition p : ((JsonFixture) fixture).getJsonParameters()) {
        if (p.name.equals("hasOutput") || p.name.equals("ledOffset")) continue;
        params.put(p.name, p.stringParameter != null ? p.stringParameter.getString() : Double.toString(p.parameter.getValue()));
      }
      StringBuilder value = new StringBuilder(params.toString());
      Map<String, String> metadata = new TreeMap<>(model.metaData);
      metadata.remove("hasOutput");
      metadata.remove("ledOffset");
      value.append(metadata).append(model.tags);
      for (LXPoint p : model.points) value.append('|').append(p.x).append(',').append(p.y).append(',').append(p.z);
      require(edges.put(id, value.toString()) == null, "Duplicate edge " + id);
    }
    for (LXFixture child : fixture.children) collect(lx, child, edges);
  }

  static void outputSnapshot(LXFixture fixture, List<String> result) {
    LXModel model = fixture.toModel();
    for (LXFixture.OutputDefinition output : fixture.outputDefinitions) {
      StringBuilder value = new StringBuilder();
      value.append(output.protocol).append(output.address).append(':').append(output.port);
      if (model.meta("edgeId") != null || model.tags.contains("edgeChain")) {
        // The migration intentionally corrects LED offsets. Check controller port
        // and pixel order here, then check exact new offsets independently.
        value.append(':').append(output.universe / 10);
      } else {
        value.append(':').append(output.universe).append(':').append(output.channel);
      }
      value.append(':').append(output.sequenceEnabled);
      for (LXFixture.Segment segment : output.segments) {
        for (int index : segment.indexBuffer) {
          if (index < 0) { value.append("|padding"); continue; }
          LXPoint p = model.points[index];
          value.append('|').append(p.x).append(',').append(p.y).append(',').append(p.z);
        }
      }
      result.add(value.toString());
    }
    if (model.tags.contains("edgeChain")) {
      int offset = 0;
      boolean hasOutput = parameter((JsonFixture) fixture, "hasOutput").booleanParameter.isOn();
      require(fixture.outputDefinitions.size() == (hasOutput ? fixture.children.size() : 0), "Incorrect chain output count");
      int port = parameter((JsonFixture) fixture, "output").intParameter.getValuei();
      for (int i = 0; i < fixture.children.size(); ++i) {
        JsonFixture child = (JsonFixture) fixture.children.get(i);
        require(parameter(child, "ledOffset").intParameter.getValuei() == offset, "Child offset mismatch");
        if (hasOutput) {
          LXFixture.OutputDefinition output = fixture.outputDefinitions.get(i);
          require(output.universe == port * 10 + offset * 3 / 510 && output.channel == offset * 3 % 510,
              "Output must start immediately after the preceding edge");
        }
        offset += parameter(child, "points").intParameter.getValuei();
      }
    }
    for (LXFixture child : fixture.children) outputSnapshot(child, result);
  }

  static List<String> outputs(Collection<LXFixture> fixtures) {
    List<String> result = new ArrayList<>();
    for (LXFixture fixture : fixtures) outputSnapshot(fixture, result);
    Collections.sort(result);
    return result;
  }

  static Map<String, String> snapshot(LX lx, Collection<LXFixture> fixtures) {
    Map<String, String> result = new TreeMap<>();
    for (LXFixture fixture : fixtures) collect(lx, fixture, result);
    require(result.size() == 199, "Expected 199 edges, got " + result.size());
    return result;
  }

  static void compare(Map<String, String> before, Map<String, String> after) {
    require(before.keySet().equals(after.keySet()), "Edge IDs changed");
    for (String id : before.keySet()) {
      String a = before.get(id), b = after.get(id);
      if (!a.equals(b)) {
        int at = 0;
        while (at < Math.min(a.length(), b.length()) && a.charAt(at) == b.charAt(at)) ++at;
        throw new AssertionError("Edge changed: " + id + " at " + at + " before=" + a.substring(Math.max(0, at-60), Math.min(a.length(), at+100)) + " after=" + b.substring(Math.max(0, at-60), Math.min(b.length(), at+100)));
      }
    }
  }

  static JsonFixture.ParameterDefinition parameter(JsonFixture fixture, String name) {
    return fixture.getJsonParameters().stream().filter(p -> p.name.equals(name)).findFirst().orElseThrow();
  }

  public static void main(String[] args) {
    LX.Flags flags = new LX.Flags();
    flags.mediaPath = new File(args[0]).getAbsolutePath();
    flags.loadPreferences = false;
    flags.outputMode = LX.Flags.OutputMode.INACTIVE;
    LX lx = new LX(flags);
    try {
      lx.engine.output.enabled.setValue(false);
      JsonFixture old = new JsonFixture(lx, "TE/TE");
      Map<String, String> baseline = snapshot(lx, List.of(old));
      JsonFixture v2 = new JsonFixture(lx, "TE/TE_v2");
      compare(baseline, snapshot(lx, List.of(v2)));
      List<String> oa = outputs(List.of(old)), ob = outputs(List.of(v2));
      require(oa.size() == ob.size(), "Output count changed");
      for (int i=0; i<oa.size(); ++i) {
        String a=oa.get(i), b=ob.get(i);
        if (!a.equals(b)) {
          int at=0; while(at<Math.min(a.length(),b.length()) && a.charAt(at)==b.charAt(at)) ++at;
          throw new AssertionError("Output changed at " + at + " before=" + a.substring(0, Math.min(a.length(),at+80)) + " after=" + b.substring(0, Math.min(b.length(),at+80)));
        }
      }
      require(old.toModel().size == v2.toModel().size, "Whole-car point count changed");
      require(old.toModel().sub("panel").size() == v2.toModel().sub("panel").size(), "Panel count changed");
      old.dispose();
      v2.dispose();
      lx.structure.importModel(new File(args[0], "Models/TE_car.lxm"));
      baseline = snapshot(lx, lx.structure.fixtures);
      int totalPoints = lx.getModel().size;
      List<String> oldOutputs = outputs(lx.structure.fixtures);
      lx.structure.importModel(new File(args[0], "Models/TE_Car_v2.lxm"));
      compare(baseline, snapshot(lx, lx.structure.fixtures));
      require(oldOutputs.equals(outputs(lx.structure.fixtures)), "LXM output routing changed");
      require(totalPoints == lx.getModel().size, "LXM point count changed");
      long chains = lx.structure.fixtures.stream().filter(f -> f.toModel().tags.contains("edgeChain")).count();
      require(chains == 83, "Expected 83 chains, got " + chains);

      JsonFixture chain = new JsonFixture(lx, "TE/edgeChain/Chain_121-31-33-30-118");
      JsonFixture child = (JsonFixture) chain.children.get(1);
      int initial = parameter(child, "ledOffset").intParameter.getValuei();
      JsonFixture.ParameterDefinition length = parameter(chain, "edge1Points");
      length.intParameter.setValue(length.intParameter.getValuei() + 10);
      child = (JsonFixture) chain.children.get(1);
      require(parameter(child, "ledOffset").intParameter.getValuei() == initial + 10, "Offsets did not follow edited length");
      parameter(chain, "output").intParameter.setValue(3);
      parameter(chain, "host").stringParameter.setValue("127.0.0.1");
      parameter(chain, "artnetSequence").booleanParameter.setValue(true);
      for (LXFixture f : chain.children) {
        JsonFixture edge = (JsonFixture) f;
        require(parameter(edge, "host").stringParameter.getString().equals("127.0.0.1"), "Host not propagated");
        require(parameter(edge, "artnetSequence").booleanParameter.isOn(), "Sequence not propagated");
      }
      for (LXFixture.OutputDefinition output : chain.outputDefinitions) {
        require(output.universe >= 30 && output.universe < 40, "Port not propagated");
        require(output.address.isLoopbackAddress() && output.sequenceEnabled, "Output host/sequence not propagated");
      }
      parameter(chain, "hasOutput").booleanParameter.setValue(false);
      require(chain.outputDefinitions.isEmpty(), "Chain output not disabled");
      for (LXFixture f : chain.children) require(f.outputDefinitions.isEmpty(), "Output not disabled");
      chain.dispose();
      System.out.println("PASS: 199 edges, 83 chains; matching geometry, edge metadata, routing and total points in both v2 files; editable chain controls.");
    } finally {
      lx.dispose();
    }
  }
}
