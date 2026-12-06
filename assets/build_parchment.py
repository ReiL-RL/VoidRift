"""Small seamless paper sprites for Minecraft HUD fonts, with readable quiet centers."""
from PIL import Image
import math
import random


def paper(width, height, edge='body'):
    rng = random.Random(731)
    image = Image.new('RGBA', (width, height))
    for y in range(height):
        for x in range(width):
            side = max(0, 1 - min(x, width - 1 - x) / 13)
            end = max(0, 1 - (y if edge == 'header' else height - 1 - y) / 6) if edge != 'body' else 0
            grain = rng.choice([-2, -1, 0, 0, 0, 1, 2])
            crease = 2 * math.cos(x * .19) + math.sin(x * .07)
            age = int(side * 28 + end * 13 + crease)
            image.putpixel((x, y), (224 - age + grain, 204 - age + grain,
                                    164 - age + grain, 255))
    if edge != 'body':
        # A restrained irregular edge, without holes or noisy stains behind lettering.
        for x in range(width):
            depth = 1 if x % 23 in (0, 1) else 0
            for n in range(depth):
                image.putpixel((x, n if edge == 'header' else height - 1 - n), (0, 0, 0, 0))
    return image
