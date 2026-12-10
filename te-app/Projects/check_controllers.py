#!/usr/bin/env python3
"""Pings every controller IP used in a Chromatik project and reports which ones
are online and which fixtures send to each of them. A controller borrowed from
another part of the car keeps its old IP, so this also shows where it came from.

Usage: python3 -I check_controllers.py [project.lxp]
"""
import json, re, subprocess, sys, collections
from concurrent.futures import ThreadPoolExecutor

proj = sys.argv[1] if len(sys.argv) > 1 else \
    '/Users/lighting/LXStudio-TE/te-app/Projects/Nov2026_ModuleTesting_ian.lxp'
d = json.load(open(proj))

# host -> list of (fixture label, enabled, output, detail)
uses = collections.defaultdict(list)
for f in d['model']['fixtures']:
    p, jp = f['parameters'], f['jsonParameters']
    lab, en = p.get('label'), p.get('enabled', True)
    if 'host' in jp:
        uses[jp['host']].append((lab, en, jp.get('output'), f"LEDs {jp.get('ledOffset')}+{jp.get('points')}"))
    for k, v in jp.items():
        m = re.match(r'strand(\d+)host$', k)
        if m:
            uses[v].append((lab, en, jp.get(f'strand{m.group(1)}output'), f"strand {m.group(1)}"))

def up(h):
    r = subprocess.run(['ping', '-c', '2', '-t', '2', h], capture_output=True)
    if r.returncode == 0:
        return True
    a = subprocess.run(['arp', '-n', h], capture_output=True, text=True).stdout
    return 'incomplete' not in a and ' at ' in a

with ThreadPoolExecutor(64) as ex:
    online = [h for h, ok in zip(sorted(uses), ex.map(up, sorted(uses))) if ok]

print(f"{len(online)} of {len(uses)} controllers online\n")
for h in online:
    print(h)
    ports = collections.defaultdict(list)
    for lab, en, out, det in uses[h]:
        ports[out].append((lab, en, det))
    for out in sorted(ports, key=lambda x: (x is None, x)):
        on = [x for x in ports[out] if x[1]]
        flag = '   <-- CONFLICT: more than one enabled fixture' if len(on) > 1 and any('strand' in x[2] for x in on) else ''
        print(f"  port {out}:{flag}")
        for lab, en, det in ports[out]:
            print(f"     {lab:14} {det:14} {'on' if en else 'OFF'}")
    print()
