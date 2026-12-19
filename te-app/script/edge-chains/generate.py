#!/usr/bin/env python3
"""Generate additive chain fixtures and v2 models from the current edge mapping."""
import copy
import json
import re
from collections import defaultdict
from pathlib import Path

APP = Path(__file__).resolve().parents[2]
FIXTURES = APP / 'Fixtures'


def read_lxf(path):
    # Existing LXF dialect: block comments, bare property names, trailing commas.
    text = re.sub(r'/\*.*?\*/', '', path.read_text(), flags=re.S)
    text = re.sub(r'([{,]\s*)([A-Za-z_]\w*)\s*:', r'\1"\2":', text)
    return json.loads(re.sub(r',\s*([}\]])', r'\1', text))


def write_json(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, indent=2) + '\n')


def parameter(value, kind, label, description, **limits):
    return dict(default=value, type=kind, label=label, description=description, **limits)


def generate():
    original = read_lxf(FIXTURES / 'TE/TE.lxf')
    groups = defaultdict(list)
    edge_defaults = {}
    for component in original['components']:
        if not component['type'].startswith('edge/'):
            continue
        fixture_type = 'TE/' + component['type']
        fixture = read_lxf(FIXTURES / (fixture_type + '.lxf'))
        defaults = {k: v['default'] for k, v in fixture['parameters'].items()}
        edge_defaults[fixture_type] = defaults
        # A disconnected edge can retain the address of a port now used by an
        # active chain. Keep their output controls independent.
        groups[defaults['host'], defaults['output'], defaults['hasOutput']].append((fixture_type, defaults))

    replacement = {}
    chain_defaults = {}
    chain_labels = {}
    anomalies = []
    for (host, output, _), edges in sorted(groups.items()):
        edges.sort(key=lambda edge: (edge[1]['ledOffset'], edge[0]))
        # Use directed vertices in wire order. Separate disconnected runs with
        # an underscore so the name never implies a nonexistent edge.
        runs = []
        for fixture_type, defaults in edges:
            vertices = fixture_type.split('Edge')[-1].split('-')
            if defaults['reverse']:
                vertices.reverse()
            if runs and runs[-1][-1] == vertices[0]:
                runs[-1].append(vertices[1])
            else:
                runs.append(vertices)
        path = '_'.join('-'.join(run) for run in runs)
        chain_type = 'TE/edgeChain/Chain_' + path
        label = 'Chain ' + path.replace('-', ',')
        first = edges[0][1]
        parameters = {
            key: parameter(first[key], kind, title, description, **limits)
            for key, kind, title, description, limits in [
                ('host', 'string', 'Host', 'Shared controller address', {}),
                ('output', 'int', 'Output', 'Shared controller output', {'min': 1, 'max': 4}),
                ('artnetSequence', 'boolean', 'ArtNet Sequence', 'Enable ArtNet sequence packets', {}),
                ('onCar', 'boolean', 'On Car', 'Locate edges on the car', {}),
                ('hasOutput', 'boolean', 'Has Output', 'Enable built-in edge outputs', {}),
            ]
        }
        components = []
        outputs = []
        offset = '0'
        expected_offset = 0
        for i, (fixture_type, defaults) in enumerate(edges, 1):
            replacement[fixture_type] = chain_type
            edge_id = fixture_type.split('Edge')[-1]
            component = {'type': fixture_type}
            for key in ('host', 'artnetSequence', 'onCar'):
                component[key] = '$' + key
            for key, kind, limits in [('points', 'int', {'min': 1}), ('reverse', 'boolean', {})]:
                name_key = f'edge{i}{key[0].upper()}{key[1:]}'
                parameters[name_key] = parameter(defaults[key], kind, f'{edge_id} {key}', f'{key} for edge {edge_id}', **limits)
                component[key] = '$' + name_key
            if i > 1:
                offset += f'+$edge{i-1}Points'
            if defaults['ledOffset'] != expected_offset:
                anomalies.append(f'{host} #{output}: edge {edge_id} offset {defaults["ledOffset"]} -> {expected_offset}')
            expected_offset += defaults['points']
            component['ledOffset'] = offset
            # 'output' is reserved by LX in component objects. Own the routing
            # here and suppress child outputs rather than passing that key.
            component['hasOutput'] = False
            outputs.append(dict(enabled='$hasOutput', host='$host',
                                universe=f'$output*10+((({offset})*3)/510)',
                                channel=f'(({offset})*3)%510', protocol='artnet',
                                sequenceEnabled='$artnetSequence',
                                reverse=f'$edge{i}Reverse', componentIndex=i-1))
            components.append(component)
        chain = dict(label=label, tags=['edgeChain'], parameters=parameters,
                     components=components, outputs=outputs)
        write_json(FIXTURES / (chain_type + '.lxf'), chain)
        if chain_type in chain_defaults:
            raise ValueError(f'Duplicate chain name {chain_type}')
        chain_defaults[chain_type] = {k: p['default'] for k, p in parameters.items()}
        chain_labels[chain_type] = label

    v2 = copy.deepcopy(original)
    v2['label'] = 'TE v2'
    v2['components'] = []
    seen = set()
    for component in original['components']:
        chain_type = replacement.get('TE/' + component['type'])
        if chain_type:
            if chain_type in seen:
                continue
            seen.add(chain_type)
            component = dict(component, type=chain_type.removeprefix('TE/'))
        v2['components'].append(component)
    write_json(FIXTURES / 'TE/TE_v2.lxf', v2)

    model = json.loads((APP / 'Models/TE_car.lxm').read_text())
    members = defaultdict(list)
    for fixture in model['fixtures']:
        fixture_type = fixture.get('jsonFixtureType')
        if fixture_type in replacement:
            # Refuse to silently drop model-specific parameter overrides.
            if any(edge_defaults[fixture_type].get(k) != v for k, v in fixture['jsonParameters'].items()):
                raise ValueError(f'{fixture_type}: model overrides differ from LXF defaults')
            members[replacement[fixture_type]].append(fixture)
    if set(members) != set(chain_defaults):
        raise ValueError('LXM and TE.lxf do not contain the same chains')
    fixtures = []
    seen.clear()
    for fixture in model['fixtures']:
        chain_type = replacement.get(fixture.get('jsonFixtureType'))
        if not chain_type:
            fixtures.append(fixture)
            continue
        if chain_type in seen:
            continue
        seen.add(chain_type)
        # All members must have the same placement and output state to collapse them.
        state = {k: v for k, v in fixture['parameters'].items() if k not in ('label', 'fixtureType', 'selected')}
        for member in members[chain_type]:
            other = {k: v for k, v in member['parameters'].items() if k not in ('label', 'fixtureType', 'selected')}
            if other != state or member['children']:
                raise ValueError(f'{chain_type}: incompatible per-edge state')
        fixture = copy.deepcopy(fixture)
        fixture['jsonFixtureType'] = chain_type
        fixture['jsonParameters'] = chain_defaults[chain_type]
        fixture['parameters'].update(fixtureType=chain_type, label=chain_labels[chain_type], selected=False)
        fixtures.append(fixture)
    model['fixtures'] = fixtures
    write_json(APP / 'Models/TE_Car_v2.lxm', model)
    print(f'Generated {len(groups)} chains for {len(edge_defaults)} edges ({sum(len(g)>1 for g in groups.values())} multi-edge, {sum(len(g)==1 for g in groups.values())} single-edge).')
    print('\n'.join(anomalies))


if __name__ == '__main__':
    generate()
