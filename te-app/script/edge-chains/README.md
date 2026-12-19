# Edge chain prototype

Load `te-app/Models/TE_Car_v2.lxm` in Chromatik, or add the `TE/TE_v2`
fixture for the whole car as one fixture. Run from this worktree's `te-app`
media directory so Chromatik finds the new fixture files.

The migration groups all 205 existing edges by controller host and output:
73 multi-edge chains and eight single-edge chains, with one LXF per port in
`te-app/Fixtures/TE/edgeChain`. Each fixture is named for its directed vertices in wire order, such as
`Chain_121-31-33-30-118`, displayed as `Chain 121,31,33,30,118`. An underscore separates disconnected runs.
Host and port remain editable. Edges are ordered by their existing LED offsets.
The original LXF fixtures and `TE_car.lxm` are retained.

Each chain exposes shared host, output, ArtNet sequence,
On Car, and Has Output controls. Each edge retains its own point count,
reverse flag and original geometry. Later LED offsets follow earlier point
counts automatically. Starting offsets are zero-based: an edge at offset
zero with X pixels normally puts the next edge at offset X.

The chain contains the existing edge fixtures, preserving their tags and
vertex metadata for TE patterns. The parent owns one output definition per
edge, selecting that component and applying its direction; child outputs
are disabled. This avoids LX's reserved `output` component key and keeps
existing routing across universe boundaries. The parent tag is `edgeChain`,
not `edge`, so TE model discovery only sees the individual edges.

The migration corrects these existing mapping irregularities by starting every
chain at zero and placing each edge immediately after the preceding one:

- `10.7.4.11 #1`: overlaps of 1, 5, and 6 pixels before edges 31-33, 30-33,
  and 30-118 respectively.
- `10.7.6.122 #1`: a 138-pixel gap before edge 36-37.
- Six ports start at nonzero offsets: `10.7.1.20 #1` (234),
  `10.7.1.21 #1` (167), `10.7.1.23 #1` (249), `10.7.100.114 #1` (131),
  `10.7.100.14 #4` (93), and `10.7.100.255 #1` (209).

The corrected mappings have not been tested on physical hardware.
Chain grouping changes global point order, so patterns using raw global
point indices can behave differently; edge IDs and per-edge point order
are preserved. The v2 LXM retains panels and other fixtures, model settings,
and the common edge placement/output state. UI selection is cleared for
new chains. The generator refuses model overrides or incompatible per-edge
state instead of silently discarding them.

From the repository root, regenerate with:

```sh
python3 te-app/script/edge-chains/generate.py
```

This reads the original `TE.lxf`, its edge fixtures, and `TE_car.lxm`, then
rewrites the chain fixtures and both v2 files. It does not read edits made
to the v2 model; save experiments separately before regenerating.

Run the headless integration check with Java 21 and the existing local
Maven dependencies:

```sh
sh te-app/script/edge-chains/verify.sh
```

This uses the repository's LX jar, Gson 2.10.1, and CoreMIDI4J 1.6 from
`~/.m2`. It loads both whole-car LXF fixtures and both LXM files with the
actual LX parser, checks all 205 edge geometries/tags/metadata and output
routing (including pixel order and padding, with corrected offsets checked independently), and checks total point counts.
It also edits chain length, host, port, sequence, and output enable controls.
It excludes the intentionally changed child `hasOutput` and `ledOffset` values from edge
metadata comparisons. The engine never starts and live output stays off.
