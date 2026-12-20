import contextlib
import io
import json
from pathlib import Path
import tempfile
import unittest

from sync_fixture_defaults import FixtureText, main, plan_sync


DEFINITION = '''{
  // A misleading example: "host": { default: "do-not-edit" }
  label: "Keep http://host and /* text */ intact",
  parameters: {
    "host": { description: "host, default: unchanged", type: "string",
      /* keep this comment */ default: "old-host" },
    output: { default: 1, type: "int", min: 1, max: 4 },
    reverse: { type: "boolean", default: false },
    xOffset: { default: 12.5, type: "float" },
  },
  components: [{ type: "strip", host: "$host", output: "$output" }],
}\n'''


class FixtureDefaultsTest(unittest.TestCase):
    def setUp(self):
        self.directory = tempfile.TemporaryDirectory()
        self.addCleanup(self.directory.cleanup)
        self.root = Path(self.directory.name)
        self.model = self.root / "TE_car.lxm"
        self.fixtures = self.root / "Fixtures"
        self.path = self.fixtures / "TE/edge/Edge1-2.lxf"
        self.path.parent.mkdir(parents=True)
        self.path.write_text(DEFINITION)
        self.instance = {
            "jsonFixtureType": "TE/edge/Edge1-2",
            "jsonParameters": {"host": "new-host", "output": 3, "reverse": True, "xOffset": 999},
            "parameters": {"enabled": False},
        }
        self.write_model([self.instance])

    def write_model(self, fixtures):
        self.model.write_text(json.dumps({"fixtures": fixtures}))

    def run_main(self, *args):
        with contextlib.redirect_stdout(io.StringIO()), contextlib.redirect_stderr(io.StringIO()):
            return main(["--model", str(self.model), "--fixtures-dir", str(self.fixtures), *args])

    def test_preserves_everything_except_mapping_defaults(self):
        plan, count = plan_sync(self.model, self.fixtures)
        expected = DEFINITION.replace('default: "old-host"', 'default: "new-host"')
        expected = expected.replace("default: 1, type", "default: 3, type")
        expected = expected.replace("default: false", "default: true")
        self.assertEqual(count, 1)
        self.assertEqual(plan[0][1], expected)
        self.assertEqual(len(plan[0][2]), 3)

    def test_preview_check_write_and_idempotence(self):
        self.assertEqual(self.run_main("--dry-run"), 0)
        self.assertEqual(self.run_main("--check"), 1)
        self.assertEqual(self.path.read_text(), DEFINITION)
        self.assertEqual(self.run_main(), 0)
        written = self.path.read_bytes()
        self.assertEqual(self.run_main("--check"), 0)
        self.assertEqual(self.run_main(), 0)
        self.assertEqual(self.path.read_bytes(), written)

    def test_syncs_saved_edge_chain_mapping(self):
        chain_path = self.fixtures / "TE/edgeChain/Chain_1-2-3.lxf"
        chain_path.parent.mkdir(parents=True)
        chain_path.write_text('''{
          parameters: {
            host: {default: "old-host", type: "string"},
            output: {default: 1, type: "int", min: 1, max: 4},
            edge1Points: {default: 12, type: "int", min: 1},
            edge1Reverse: {default: false, type: "boolean"},
          }
        }''')
        self.write_model([{
            "jsonFixtureType": "TE/edgeChain/Chain_1-2-3",
            "jsonParameters": {
                "host": "new-host", "output": 2,
                "edge1Points": 24, "edge1Reverse": True,
            },
        }])
        self.assertEqual(self.run_main(), 0)
        self.assertIn('host: {default: "new-host"', chain_path.read_text())
        self.assertIn('output: {default: 2', chain_path.read_text())
        self.assertIn('edge1Points: {default: 24', chain_path.read_text())
        self.assertIn('edge1Reverse: {default: true', chain_path.read_text())
        self.assertEqual(self.run_main("--check"), 0)

    def test_conflicting_instances_fail_without_writing(self):
        other = json.loads(json.dumps(self.instance))
        other["jsonParameters"]["output"] = 4
        self.write_model([self.instance, other])
        self.assertEqual(self.run_main(), 2)
        self.assertEqual(self.path.read_text(), DEFINITION)

    def test_identical_instances_share_one_update(self):
        self.write_model([self.instance, self.instance])
        plan, count = plan_sync(self.model, self.fixtures)
        self.assertEqual((len(plan), count), (1, 1))

    def test_missing_file_prevents_all_writes(self):
        other = dict(self.instance, jsonFixtureType="TE/edge/Edge3-4")
        self.write_model([self.instance, other])
        self.assertEqual(self.run_main(), 2)
        self.assertEqual(self.path.read_text(), DEFINITION)

    def test_missing_default_prevents_all_writes(self):
        self.path.write_text(DEFINITION.replace('default: "old-host"', 'label: "No default"'))
        original = self.path.read_bytes()
        self.assertEqual(self.run_main(), 2)
        self.assertEqual(self.path.read_bytes(), original)

    def test_invalid_mapping_types_and_bounds(self):
        for bad in (True, "3", 0, 5):
            with self.subTest(output=bad):
                self.instance["jsonParameters"]["output"] = bad
                self.write_model([self.instance])
                self.assertEqual(self.run_main(), 2)
                self.assertEqual(self.path.read_text(), DEFINITION)

    def test_rejects_empty_or_unrelated_models(self):
        for fixtures in ([], [{"jsonFixtureType": "Mothership/window"}],
                         [{"jsonFixtureType": "TE/edge/../../../outside"}]):
            self.write_model(fixtures)
            self.assertEqual(self.run_main(), 2)

    def test_reordered_defaults_and_crlf(self):
        text = "{ parameters: { 'host': { type: 'string', default: 'before' } } }\r\n"
        updated, changes = FixtureText(text).update({"host": "after"})
        self.assertEqual(updated, text.replace("'before'", '"after"'))
        self.assertEqual(len(changes), 1)


if __name__ == "__main__":
    unittest.main()
