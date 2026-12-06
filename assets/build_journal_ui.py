"""Pixel-aligned Minecraft font assets; no global book or bossbar texture overrides."""
from pathlib import Path
import json
from PIL import Image, ImageDraw
from build_parchment import paper

root = Path(__file__).resolve().parents[1]
assets = root / 'assets/catalog-models/models-pack/assets'
gui = assets / 'voidrift/textures/gui'
gui.mkdir(parents=True, exist_ok=True)
page = Image.new('RGBA', (112, 128), '#ead7af')
draw = ImageDraw.Draw(page)
draw.rectangle((0, 0, 111, 127), outline='#503b33', width=1)
draw.rectangle((1, 1, 110, 126), outline='#b48b50', width=1)
draw.rectangle((3, 3, 108, 124), outline='#d0b782', width=1)
for y in range(5, 124):
    shade = (239-(y % 5 == 0), 223-(y % 5 == 0), 185, 255)
    draw.line((5, y, 106, y), fill=shade)
for x in [2, 107]:
    for y in [2, 123]:
        draw.rectangle((x, y, x+2, y+2), fill='#8e6e3a')
page.save(gui / 'journal_page.png')

panel = Image.new('RGBA', (154, 27), (21, 26, 34, 238))
p = ImageDraw.Draw(panel)
for row in range(3):
    y = row*9
    p.line((0,y,0,y+8),fill=(191,148,74,230))
p.line((4,0,153,0),fill=(255,255,255,32))
p.line((4,26,153,26),fill=(0,0,0,100))
# The left corners are cut; the right edge is attached to the screen.
for row in range(4):
    for x in range(4-row):
        panel.putpixel((x,row),(0,0,0,0))
        panel.putpixel((x,26-row),(0,0,0,0))
panel.save(gui / 'scenario_panel.png')
# Extend only the header artwork upward; text and body baselines stay aligned.
header = Image.new('RGBA', (154, 13), (21, 26, 34, 238))
h = ImageDraw.Draw(header)
h.line((0,0,0,12), fill=(191,148,74,230))
h.line((4,0,153,0), fill=(255,255,255,32))
for row in range(4):
    for x in range(4-row):
        header.putpixel((x,row),(0,0,0,0))
header.save(gui / 'scenario_panel_header.png')
paper_atlas = Image.new('RGBA', (154, 27))
for i, edge in enumerate(['body', 'body', 'bottom']):
    paper_atlas.paste(paper(154, 9, edge), (0, i*9))
paper_atlas.save(gui / 'scenario_panel_paper.png')
paper(154, 13, 'header').save(gui / 'scenario_panel_paper_header.png')


# A shared underline gives every ruler cell exactly the same glyph advance.
atlas = Image.new('RGBA', (30, 8), (0, 0, 0, 0))
draw = ImageDraw.Draw(atlas)
for cell in range(6):
    x = cell * 5
    draw.line((x, 7, x+4, 7), fill='white')
    if cell == 0: draw.line((x+2, 5, x+2, 7), fill='white')
    if cell == 1: draw.line((x+2, 2, x+2, 7), fill='white')
    if cell == 2: draw.polygon([(x,0),(x+4,0),(x+2,3)], fill='white')
    if cell == 3: draw.polygon([(x+2,0),(x+4,2),(x+2,5),(x,2)], fill='white')
    if cell == 4: draw.line([(x+4,0),(x+1,3),(x+4,5)], fill='white', width=1)
    if cell == 5: draw.line([(x+1,0),(x+4,3),(x+1,5)], fill='white', width=1)
atlas.save(gui / 'navigation.png')

def write(path, data):
    path = assets / path
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, ensure_ascii=False, indent=2)+'\n', encoding='utf-8')

write('voidrift/font/journal.json', {'providers': [
    {'type': 'bitmap', 'file': 'voidrift:gui/journal_page.png', 'height': 128, 'ascent': 7, 'chars': ['\ue400']},
    {'type': 'space', 'advances': {'\ue401': -113}}]})
write('voidrift/font/navigation.json', {'providers': [
    {'type': 'space', 'advances': {'\ue426': 1}},
    {'type': 'bitmap', 'file': 'voidrift:gui/navigation.png', 'height': 8, 'ascent': 7,
     'chars': ['\ue420\ue421\ue422\ue423\ue424\ue425']}]})
write('voidrift/font/scenario_panel.json', {'providers': [
    {'type': 'bitmap', 'file': 'voidrift:gui/scenario_panel.png', 'height': 9, 'ascent': 7,
     'chars': ['\ue464', '\ue461', '\ue462']},
    {'type': 'bitmap', 'file': 'voidrift:gui/scenario_panel_header.png',
     'height': 13, 'ascent': 11, 'chars': ['\ue460']},
    {'type': 'space', 'advances': {'\ue463': -155}}]})
# Vanilla 1.21.11 references are retained; administrators merge this extra reference
# into their own default font if another plugin already supplies default.json.
write('minecraft/font/default.json', {'providers': [
    {'type': 'reference', 'id': 'voidrift:navigation'},
    {'type': 'reference', 'id': 'voidrift:scenario_panel'},
    {'type': 'reference', 'id': 'minecraft:include/space'},
    {'type': 'reference', 'id': 'minecraft:include/default', 'filter': {'uniform': False}},
    {'type': 'reference', 'id': 'minecraft:include/unifont'}]})
print('Created journal page font and navigation ribbon glyphs for Minecraft 1.21.11.')

write('voidrift/font/scenario_panel_paper.json', {'providers': [
    {'type': 'bitmap', 'file': 'voidrift:gui/scenario_panel_paper.png', 'height': 9, 'ascent': 7,
     'chars': ['\ue464', '\ue461', '\ue462']},
    {'type': 'bitmap', 'file': 'voidrift:gui/scenario_panel_paper_header.png',
     'height': 13, 'ascent': 11, 'chars': ['\ue460']},
    {'type': 'space', 'advances': {'\ue463': -155}}]})
