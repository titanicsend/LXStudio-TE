# Sync car mappings to fixture defaults

After adjusting mappings in Chromatik, save the project with **Sync changes to model** enabled so that `te-app/Models/TE_car.lxm` contains the latest mappings. Then, from the repository root:

```sh
# Preview differences without editing files:
python3 te-app/script/fixture-mappings/sync_fixture_defaults.py --dry-run

# Copy the mappings into the LXF defaults:
python3 te-app/script/fixture-mappings/sync_fixture_defaults.py

# Verify everything agrees (exit 0 = synchronized, 1 = differences, 2 = error):
python3 te-app/script/fixture-mappings/sync_fixture_defaults.py --check
```

Requires Python 3.9+ with no additional packages. The default paths are relative to the script, so it also works from other working directories. Override them with `--model /path/to/TE_car.lxm` or `--fixtures-dir /path/to/Fixtures`.

For the current edge-chain car model, run `python3 te-app/script/fixture-mappings/sync_fixture_defaults.py --model te-app/Models/TE_Car_v2.lxm`.

The script copies saved `host`, `output`, `strandNhost`, `strandNoutput`, `points`, `ledOffset`, `reverse`, `hasOutput`, `artnetSequence`, `edgeNPoints`, and `edgeNReverse` values for TE edges, edge chains, and panels. It preserves comments and formatting, geometry, backing options, and all other defaults. Fixture enabled/mute states remain in the LXM. The script does not change the LXM or LXP.

All target files and values are checked before writing. Missing definitions/defaults, invalid types or bounds, and conflicting mappings for multiple instances of one fixture cause an error. Unrelated fixture types are ignored; a model with no TE edge/panel fixtures is rejected. Use the full car model restored in PR #794, rather than the two-fixture Mothership model previously saved as `TE_car.lxm` on main.

Review the resulting changes with `git diff -- te-app/Fixtures/TE` before committing.

The circular arrow / **Reload Fixture File** control reads the LXF definition into Chromatik. It does not write instance edits back to the LXF. Importing `TE/TE.lxf` or individual LXFs does not enable reverse synchronization either. Existing saved instances can override LXF defaults, so updating these defaults is primarily for future fixture imports; this script does not propagate mappings into other saved models or projects.

Run the script tests with:

```sh
python3 -m unittest discover -s te-app/script/fixture-mappings -v
```
