# -*- coding: utf-8 -*-
"""The Workshop upload for SteamCMD, made from the same workshop.txt the game's own uploader reads.

    python tools/workshop_vdf.py "change note"      (or --text: the page only - title, description, picture)

Writes out/workshop.vdf. Then, logged in once by hand (DVD 18.12.2026):

    C:\\steamcmd\\steamcmd.exe +login <name> +workshop_build_item <that file> +quit

The item's id is read from workshop.txt (the game writes it there after the first upload); with
none, Steam makes a new item and the id has to be put back in workshop.txt by hand.
"""
import io, os, sys

WS = os.path.join(os.environ['USERPROFILE'], 'Zomboid', 'Workshop', 'ViewpointFPVDrone')
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'out', 'workshop.vdf')
VISIBILITY = {'public': 0, 'friendsonly': 1, 'private': 2, 'unlisted': 3}

title, desc, item, vis = '', [], '0', 'public'
for line in io.open(os.path.join(WS, 'workshop.txt'), encoding='utf-8'):
    key, _, value = line.rstrip('\r\n').partition('=')
    if key == 'title': title = value
    elif key == 'description': desc.append(value)
    elif key == 'id': item = value
    elif key == 'visibility': vis = value


def q(s):
    # Steam's KeyValues reader takes no escapes: a \" ends the string and the rest of the text is
    # read as keys (5" in the description did that). So a double prime for the inch, and paths as
    # they are.
    return '"' + s.replace('"', '\u2033') + '"'


fields = [('appid', '108600'), ('publishedfileid', item),
          ('contentfolder', os.path.join(WS, 'Contents')), ('previewfile', os.path.join(WS, 'preview.png')),
          ('visibility', str(VISIBILITY[vis])), ('title', title), ('description', '\n'.join(desc)),
          ('changenote', sys.argv[1] if len(sys.argv) > 1 else '')]
if '--text' in sys.argv:   # the page only: Steam keeps the mod's files it has
    fields = [f for f in fields if f[0] not in ('contentfolder', 'changenote')]
size = len(q('\n'.join(desc)).encode('utf-8'))
# Steam answers "Invalid Parameter" past 8000 bytes, and Cyrillic is two bytes a letter.
assert size <= 8000, 'description is %d bytes, Steam takes 8000' % size
os.makedirs(os.path.dirname(OUT), exist_ok=True)
io.open(OUT, 'w', encoding='utf-8', newline='\n').write(
    '"workshopitem"\n{\n' + ''.join('\t%s\t%s\n' % (q(k), q(v)) for k, v in fields) + '}\n')
print(os.path.abspath(OUT), '- item', item, '-', vis)
