"""Split the SCB chest visuals into body/lid items; no third-party plugin changes."""
from pathlib import Path
import copy
import json

root = Path(__file__).resolve().parents[1]
pack = root / 'assets/catalog-models/models-pack/assets/sopcustomblocks'
rarities = ['common', 'rare', 'legendary', 'mythic']
bindings = []


def write_part(family, rarity, part, model):
    path = f'chests/{family}/{rarity}_{part}'
    for folder, data in [('models', model), ('items', {'model': {
            'type': 'minecraft:model', 'model': 'sopcustomblocks:' + path}})]:
        dest = pack / folder / (path + '.json')
        dest.parent.mkdir(parents=True, exist_ok=True)
        dest.write_text(json.dumps(data, indent=2) + '\n', encoding='utf-8')


for family in ['fantasy', 'crates']:
    for rarity in rarities:
        whole = json.loads((pack / f'models/chests/{family}/{rarity}.json').read_text())
        if family == 'fantasy':
            parts = {}
            for name in ['body', 'lid']:
                model = json.loads((pack / f'models/chests/fantasy/{name}.json').read_text())
                if name == 'lid':
                    for element in model['elements']:
                        for key in ['from', 'to']:
                            element[key][1] += 2
                            element[key][2] += 7
                        if 'rotation' in element:
                            element['rotation']['origin'][1] += 2
                            element['rotation']['origin'][2] += 7
                if rarity == 'common':
                    model['elements'] = [e for e in model['elements'] if not any(
                        f['texture'] in ['#gem', '#rune'] for f in e['faces'].values())]
                for e in model['elements']:
                    for f in e['faces'].values():
                        if rarity in ['common', 'rare'] and f['texture'] == '#gold':
                            f['texture'] = '#iron'
                        if rarity == 'mythic' and f['texture'] == '#iron':
                            f['texture'] = '#rune'
                parts[name] = model
            block = 'voidrift_' + rarity
            pivot_y, pivot_z = .125, -.4375
        else:
            parts = {name: dict(copy.deepcopy(whole), elements=[]) for name in ['body', 'lid']}
            for element in whole['elements']:
                # Replace the solid dark interior with four recessed walls and a floor.
                if element['from'] == [1.2, 1, 2.2]:
                    for low, high in [([1.2, 1, 2.2], [14.8, 1.3, 13.8]),
                                      ([1.2, 1, 2.2], [14.8, 12.8, 2.8]),
                                      ([1.2, 1, 13.2], [14.8, 12.8, 13.8]),
                                      ([1.2, 1, 2.8], [1.8, 12.8, 13.2]),
                                      ([14.2, 1, 2.8], [14.8, 12.8, 13.2])]:
                        e = copy.deepcopy(element)
                        e['from'], e['to'] = low, high
                        parts['body']['elements'].append(e)
                elif element['from'][1] >= 13:
                    parts['lid']['elements'].append(element)
                elif element['to'][1] > 13:
                    bottom, top = copy.deepcopy(element), copy.deepcopy(element)
                    bottom['to'][1], top['from'][1] = 13, 13
                    parts['body']['elements'].append(bottom)
                    parts['lid']['elements'].append(top)
                else:
                    parts['body']['elements'].append(element)
            block = 'voidrift_crate_' + rarity
            pivot_y, pivot_z = .3125, -.375
        for name, model in parts.items():
            write_part(family, rarity, name, model)
        bindings.append(f'''  {block}_animated:
    name: '{block}: открывающийся сундук'
    custom-block: {block}
    animation: {{open-ticks: 12, close-ticks: 10}}
    parts:
      body:
        material: PAPER
        item-model: 'sopcustomblocks:chests/{family}/{rarity}_body'
        closed: {{x: 0.5, y: 0.5, z: 0.5}}
      lid:
        material: PAPER
        item-model: 'sopcustomblocks:chests/{family}/{rarity}_lid'
        closed: {{x: 0.5, y: 0.5, z: 0.5}}
        pivot: {{x: 0, y: {pivot_y}, z: {pivot_z}}}
        open: {{rotation-x: -100}}
''')

dest = root / 'src/main/resources/models.yml'
header = '# BEGIN GENERATED CUSTOM CHEST ANIMATIONS'
existing = dest.read_text(encoding='utf-8').split(header)[0].rstrip()
dest.write_text(existing + '\n\n' + header + '\n' + '\n'.join(bindings), encoding='utf-8')
print('Created eight configurable SCB chest animations, including hollow cargo crates.')
