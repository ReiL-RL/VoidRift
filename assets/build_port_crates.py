"""Wooden cargo crates and numeric model mappings for unmodified SopCustomBlocks."""
from pathlib import Path
import json

root = Path(__file__).resolve().parents[1]
pack = root / 'assets/catalog-models/models-pack'
rarities = ['common', 'rare', 'legendary', 'mythic']
entries = []
definitions = []

def cube(a, b, texture):
    return {'from': a, 'to': b, 'faces': {
        side: {'uv': [0, 0, 16, 16], 'texture': '#' + texture}
        for side in ['north', 'south', 'east', 'west', 'up', 'down']}}

for index, rarity in enumerate(rarities):
    elements = [cube([1, 0, 2], [15, 1, 14], 'wood')]
    # Separate boards with recessed gaps; solid interior avoids transparent walls.
    elements.append(cube([1.2, 1, 2.2], [14.8, 12.8, 13.8], 'inner'))
    for y in [1, 4, 7, 10]:
        elements += [cube([1, y, 2], [15, y+2.8, 2.7], 'wood'),
                     cube([1, y, 13.3], [15, y+2.8, 14], 'wood'),
                     cube([1, y, 2.7], [1.7, y+2.8, 13.3], 'wood'),
                     cube([14.3, y, 2.7], [15, y+2.8, 13.3], 'wood')]
    for x in [1, 5.7, 10.4]:
        elements.append(cube([x, 13, 2], [min(15, x+4.5), 14, 14], 'wood'))
    for x in [2, 12.5]:
        elements += [cube([x, .5, 1.65], [x+1.5, 14.3, 2], 'brace'),
                     cube([x, .5, 14], [x+1.5, 14.3, 14.35], 'brace'),
                     cube([x, 14, 2], [x+1.5, 14.35, 14], 'brace')]
    for z in [3, 11.5]:
        elements += [cube([.65, .5, z], [1, 14, z+1.5], 'brace'),
                     cube([15, .5, z], [15.35, 14, z+1.5], 'brace')]
    if index:
        elements.append(cube([6, 6, 1.3], [10, 9.5, 1.65], 'badge'))
    model = {'credit': 'VoidRift wooden cargo crate', 'textures': {
        'particle': 'minecraft:block/spruce_planks', 'wood': 'minecraft:block/spruce_planks',
        'inner': 'minecraft:block/dark_oak_planks',
        'brace': 'minecraft:block/stripped_oak_log' if index == 0 else 'minecraft:block/iron_block',
        'badge': 'minecraft:block/' + ['oak_planks', 'copper_block', 'gold_block', 'amethyst_block'][index]},
        'display': {'fixed': {'rotation': [0, 180, 0], 'translation': [0, 0, 0], 'scale': [1, 1, 1]}},
        'elements': elements}
    dest = pack / f'assets/sopcustomblocks/models/chests/crates/{rarity}.json'
    dest.parent.mkdir(parents=True, exist_ok=True)
    dest.write_text(json.dumps(model, indent=2)+'\n', encoding='utf-8')
    for number, path in [(921001+index, f'fantasy/{rarity}'), (921011+index, f'crates/{rarity}')]:
        entries += [{'threshold': number, 'model': {'type': 'minecraft:model', 'model': 'sopcustomblocks:chests/'+path}},
                    {'threshold': number+0.5, 'model': {'type': 'minecraft:model', 'model': 'minecraft:item/paper'}}]
    definitions.append(f'''voidrift_crate_{rarity}:
  material: STONE
  model: {921011+index}
  replacement-block: BARRIER
  name: 'Грузовой ящик: {rarity}'
  break-only-admin: true
  break-by-hit: false
  can-exploded: false
  use-yaw: true
  use-pitch: false
  scale-x: 1.0
  scale-y: 1.0
  scale-z: 1.0
  pos-x: 0.5
  pos-y: 0.5
  pos-z: 0.5
''')

# STONE fires BlockPlaceEvent in the original plugin. Keep PAPER selectors for
# old issued items and displays until administrators replace those items.
for material, base in [('paper', 'minecraft:item/paper'), ('stone', 'minecraft:block/stone')]:
    selected = json.loads(json.dumps(sorted(entries, key=lambda e: e['threshold'])))
    for entry in selected:
        if entry['model']['model'] == 'minecraft:item/paper': entry['model']['model'] = base
    numeric = {'type': 'minecraft:range_dispatch', 'property': 'minecraft:custom_model_data', 'index': 0,
               'fallback': {'type': 'minecraft:model', 'model': base}, 'entries': selected}
    # SopLib currently stores integer models in strings; legacy Bukkit uses floats.
    cases = [{'when': str(e['threshold']), 'model': e['model']} for e in selected
             if e['threshold'] == int(e['threshold'])]
    dest = pack / f'assets/minecraft/items/{material}.json'
    dest.parent.mkdir(parents=True, exist_ok=True)
    dest.write_text(json.dumps({'model': {'type': 'minecraft:select', 'property': 'minecraft:custom_model_data',
        'index': 0, 'cases': cases, 'fallback': numeric}}, indent=2)+'\n', encoding='utf-8')
    overrides = [{'predicate': {'custom_model_data': int(e['threshold']) if e['threshold'] == int(e['threshold']) else int(e['threshold'])+1},
                  'model': e['model']['model']} for e in selected]
    legacy = {'parent': 'minecraft:item/generated', 'textures': {'layer0': base}} if material == 'paper' else {'parent': base}
    legacy['overrides'] = overrides
    dest = pack / f'assets/minecraft/models/item/{material}.json'
    dest.parent.mkdir(parents=True, exist_ok=True)
    dest.write_text(json.dumps(legacy, indent=2)+'\n', encoding='utf-8')

dest = root / 'src/main/resources/sopcustomblocks-chests.yml'
existing = dest.read_text(encoding='utf-8').split('voidrift_crate_common:')[0].rstrip()
dest.write_text(existing+'\n\n'+'\n'.join(definitions), encoding='utf-8')
print('Created placeable STONE cargo crates; retained PAPER compatibility selectors.')
