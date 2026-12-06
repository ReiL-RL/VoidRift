"""Build a scoped HUD font and its advance metrics from an installed Minecraft client.

Only font-provider definitions/metrics are emitted. Vanilla bitmap images are referenced,
never copied into the resource pack. Usage: python assets/build_panel_hud.py CLIENT.jar
"""
from pathlib import Path
import io
import json
import sys
import zipfile
from PIL import Image

root = Path(__file__).resolve().parents[1]
providers = []
advances = {'32': 4, '160': 4}
with zipfile.ZipFile(sys.argv[1]) as client:
    definitions = json.loads(client.read('assets/minecraft/font/include/default.json'))
    for source in definitions['providers']:
        if source['type'] != 'bitmap':
            continue
        provider = dict(source)
        provider.pop('filter', None)
        providers.append(provider)
        image = Image.open(io.BytesIO(client.read('assets/' + provider['file'].replace(':', '/textures/')))).convert('RGBA')
        chars = provider['chars']
        cell_width, cell_height = image.width // len(chars[0]), image.height // len(chars)
        ratio = provider.get('height', 8) / cell_height
        for row, letters in enumerate(chars):
            for col, letter in enumerate(letters):
                if letter == '\0' or str(ord(letter)) in advances:
                    continue
                glyph = image.crop((col*cell_width, row*cell_height, (col+1)*cell_width, (row+1)*cell_height))
                bounds = glyph.getchannel('A').getbbox()
                if bounds:
                    advances[str(ord(letter))] = int(bounds[2] * ratio + .5) + 1

spaces = {}
for bit in range(10):
    spaces[chr(0xe500 + bit)] = 1 << bit
    spaces[chr(0xe510 + bit)] = -(1 << bit)
for char, amount in spaces.items():
    advances[str(ord(char))] = amount
for codepoint in range(0xe460, 0xe463):
    advances[str(codepoint)] = 155
advances[str(0xe463)] = -155

font = {'providers': [
    {'type': 'space', 'advances': spaces},
    {'type': 'reference', 'id': 'voidrift:scenario_panel'},
    {'type': 'space', 'advances': {' ': 4, '\u00a0': 4}},
    *providers,
    {'type': 'reference', 'id': 'minecraft:include/default'},
    {'type': 'reference', 'id': 'minecraft:include/unifont'}]}
path = root / 'assets/catalog-models/models-pack/assets/voidrift/font/panel_hud.json'
path.write_text(json.dumps(font, ensure_ascii=False, indent=2)+'\n', encoding='utf-8')
paper_font = json.loads(json.dumps(font))
for provider in paper_font['providers']:
    if provider.get('id') == 'voidrift:scenario_panel':
        provider['id'] = 'voidrift:scenario_panel_paper'
(path.parent / 'panel_hud_paper.json').write_text(
    json.dumps(paper_font, ensure_ascii=False, indent=2)+'\n', encoding='utf-8')

metrics = root / 'src/main/resources/ui/panel-font-metrics.json'
metrics.parent.mkdir(parents=True, exist_ok=True)
metrics.write_text(json.dumps({'advances': advances}, sort_keys=True, indent=2)+'\n', encoding='utf-8')
print('Created scoped HUD font and', len(advances), 'glyph advance metrics.')
