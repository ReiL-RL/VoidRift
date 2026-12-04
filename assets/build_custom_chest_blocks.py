"""Reuse the existing chest geometry/textures as complete SopCustomBlocks item models."""
from pathlib import Path
import copy
import json

root = Path(__file__).resolve().parents[1]
pack = root / 'assets/catalog-models/models-pack/assets/sopcustomblocks'
models = pack / 'models/chests/fantasy'
body = json.loads((models / 'body.json').read_text(encoding='utf-8'))
lid = json.loads((models / 'lid.json').read_text(encoding='utf-8'))
whole = copy.deepcopy(body)
for element in lid['elements']:
    element = copy.deepcopy(element)
    # Undo the existing animated lid's hinge translation, returning it to body space.
    for key in ['from', 'to']:
        element[key][1] += 2
        element[key][2] += 7
    if 'rotation' in element:
        element['rotation']['origin'][1] += 2
        element['rotation']['origin'][2] += 7
    whole['elements'].append(element)

definitions = []
for rarity, name in [('common', 'Обычный'), ('rare', 'Редкий'), ('legendary', 'Легендарный'), ('mythic', 'Мифический')]:
    variant = copy.deepcopy(whole)
    if rarity == 'common':
        variant['elements'] = [e for e in variant['elements'] if not any(f['texture'] in ['#gem', '#rune'] for f in e['faces'].values())]
    for element in variant['elements']:
        for face in element['faces'].values():
            if rarity in ['common', 'rare'] and face['texture'] == '#gold':
                face['texture'] = '#iron'
            if rarity == 'mythic' and face['texture'] == '#iron':
                face['texture'] = '#rune'
    (models / (rarity + '.json')).write_text(json.dumps(variant, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
    item = pack / ('items/chests/fantasy/' + rarity + '.json')
    item.write_text(json.dumps({'model': {'type': 'minecraft:model', 'model': 'sopcustomblocks:chests/fantasy/' + rarity}}, indent=2) + '\n', encoding='utf-8')
    definitions.append(f'''voidrift_{rarity}:
  material: STONE
  model: {921001 + ['common', 'rare', 'legendary', 'mythic'].index(rarity)}
  replacement-block: BARRIER
  name: '{name} сундук'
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
(root / 'src/main/resources/sopcustomblocks-chests.yml').write_text('# Add these definitions to SopCustomBlocks/blocks.yml; keep your other blocks.\n' + '\n'.join(definitions), encoding='utf-8')
print('Created four complete chest block models using existing geometry and textures.')
