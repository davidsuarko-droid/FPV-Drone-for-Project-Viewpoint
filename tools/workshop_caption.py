# Gallery shot for the Workshop page: the screenshot with one line in the mod's green, bottom left.
import sys
from PIL import Image, ImageDraw, ImageFont
src, dst, title, sub = sys.argv[1:5]
im = Image.open(src).convert('RGB').resize((1920, 1080))
ov = Image.new('RGBA', im.size, (0, 0, 0, 0)); d = ImageDraw.Draw(ov)
d.rectangle((0, 1080 - 170, 1920, 1080), fill=(3, 10, 5, 240))
d.rectangle((0, 1080 - 170, 1920, 1080 - 166), fill=(80, 230, 120, 255))
im = Image.alpha_composite(im.convert('RGBA'), ov)
d = ImageDraw.Draw(im)
big = ImageFont.truetype('C:/Windows/Fonts/consolab.ttf', 64)
small = ImageFont.truetype('C:/Windows/Fonts/consola.ttf', 34)
d.text((60, 1080 - 145), title, font=big, fill=(80, 230, 120))
d.text((62, 1080 - 66), sub, font=small, fill=(190, 240, 200))
im.convert('RGB').save(dst, quality=92)
