# Parts swap list: Nov 2026 module testing

Parts taken from the back of the car to replace front parts during testing.
For whoever does the final mapping: front fixtures listed here now point at
borrowed controller IPs, and the back fixtures that used those controllers
are turned off in the testing project (`Nov2026_ModuleTesting_ian.lxp`).

## Swaps

| Date | Front fixture(s) | Old part | Replacement (from back) | Back fixture affected | Notes |
|---|---|---|---|---|---|
| 2026-12-02 | Edges 118-119, 31-118, 30-31 (one chain, port 2) | Controller 10.7.4.10 | Controller 10.7.11.114 (Panel ASA's) | Panel ASA, turned off | Chain on port 2 with the same LED offsets (0, 175, 296). 10.7.4.10 may be faulty. |
| 2026-12-02 | Edge 118-119 | Power pack (ID not recorded) | Power pack (source not recorded) | – | Swapped together with the controller. |
| 2026-12-02 | Edges 31-121, 31-33, 30-33, 30-118 (one chain, port 1) | Controller 10.7.4.11 (corroded Ethernet port, power fault) | Controller 10.7.11.112 (Panel SBA's) | Panel SBA, turned off | Chain kept on port 1 with the same LED offsets. |
| 2026-12-02 | Edges 42-43, 38-43 (one chain, port 1) | Controller 10.7.15.111 | Controller 10.7.11.111 (Panels SCA's and SBB's) | Panel SCA and Panel SBB, both turned off | Chain kept on port 1 with the same LED offsets (0, 109). Reason for the swap not recorded; 10.7.15.111 was still answering pings. |
| 2026-12-09 | Edges 119-120, 42-119 (one chain, port 2) | Controller box labeled "4.112" (actually set to 10.7.4.120) | Controller 10.7.19.112 (Panel PEA's) | Panel PEA, turned off | Same LED offsets (0, 142). Was on port 1 at first but stayed dark there; moved to port 2 (one of the ports PEA used). Reason for the swap not recorded. |

## Open items

- Check whether controller 10.7.4.10 is bad, or if it was only the power pack.
- Controller 10.7.4.11 has a corroded Ethernet port. Repair or replace it before it goes back on the car.

## Hardware fixes (no part swapped)

- 2026-12-02: Edge 118-119 chain on 10.7.11.114 port 2 had a bad data connection. Reseated, now fixed.

## Other project changes made while testing (not swaps)

- Edge 33-39: Host changed from 10.7.5.11 to 10.7.101.15 so it matches
  Edge 31-39 earlier in the same chain on the bench.
- Controller box labeled "4.112" is actually set to 10.7.4.120 (runs Edges
  119-120, 42-119, 30-42). Label is wrong; no change made.
- Edge 43-57: Host changed from 10.7.100.114, which looked like a typo, to 10.7.100.14.
- 2026-12-10: Edges 118-119, 31-118, 30-31 (10.7.11.114 port 2): LED offsets
  moved from 0 / 175 / 296 to 10 / 185 / 306 (later 15 / 190 / 311, below). The whole chain was shifted by about
  10 LEDs (the first bar too, so it's not a bar's LED count). Probably an extra
  LED strip or jumper before Edge 118-119, or a start offset left on the borrowed
  controller. If that is fixed at the hardware, or the original controller goes
  back, set the offsets back to 0 / 175 / 296.
  Later 2026-12-10: re-measured. With 118-119 back at 0 its drop started about
  15 LEDs in, and 31-118 was still about 5 off, so the whole-chain shift is
  about 15, not 10. Offsets now 15 / 190 / 311. To undo: 0 / 175 / 296.
  Then Edge 118-119 changed to start at 0 with 190 LEDs (was 15 with 175), so
  the 15 extra LEDs count as part of that bar. 31-118 and 30-31 unchanged.
  Then Edge 118-119 lowered to 188 LEDs; 31-118 and 30-31 moved to 188 / 309
  to follow it.
- 2026-12-10: Edges 31-121, 31-33, 30-33, 30-118 (10.7.11.112 port 1): LED
  offsets moved from 0 / 100 / 209 / 347 to 5 / 105 / 214 / 352. Same kind of
  whole-chain shift as on 10.7.11.114 port 2: the first bar (31-121) started
  offset, and 30-118's last ~5 LEDs got no data. (30-118 was briefly raised to
  91 LEDs to cover this; it is back to 86.) Both shifted chains are on
  controllers borrowed from panels, so check those controllers for a start
  offset or extra LEDs before the first bar. If fixed, set the offsets back.
  Then Edge 31-121 raised from 100 to 105 LEDs; 31-33, 30-33 and 30-118 moved
  to 110 / 219 / 357 to follow it.
  Then 31-121 moved back to start at 0, and the whole chain with it:
  0 / 105 / 214 / 352 (31-121 stays at 105 LEDs).
