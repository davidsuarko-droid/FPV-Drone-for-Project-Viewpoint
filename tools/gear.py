# -*- coding: utf-8 -*-
"""Everything the game has to be told about the modeller's goggles, transmitter and backpack drones.

    python tools/gear.py

Reads models_X/fpv/back/back.json. Writes the ClothingItem files and their GUID table, the item
and model scripts (scripts/VFPVDrone_gear.txt) and the numbers for the backpacks as Lua
(lua/shared/VFPV_BackData.lua). All of it generated: change it here and run it again.
"""
import io, json, os, uuid

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'mod', '42', 'media')
NS = uuid.UUID('6f1c7d0e-4a5b-4b7a-9a51-f9d0000d2026')


def put(path, text):
    p = os.path.join(ROOT, path)
    os.makedirs(os.path.dirname(p), exist_ok=True)
    io.open(p, 'w', encoding='utf-8', newline='\n').write(text)
    print(path)


# ---- worn: name, male and female model, bone
WORN = [
    ('VFPV_Goggles_Open', 'Goggles_{}_open', 'Bip01_Head'),
    ('VFPV_Goggles_Down', 'Goggles_{}_closed', 'Bip01_Head'),
    # The jacket fit: the one the modeller says sits on most things.
    ('VFPV_Controller_Strap', 'Controller_worn_{}_jacket', 'Bip01_Spine1'),
    ('VFPV_Controller_Held', 'Controller_pilot_{}_jacket', 'Bip01_Spine1'),
]
table = []
for name, model, bone in WORN:
    guid = str(uuid.uuid5(NS, name))
    path = 'media/clothing/clothingItems/%s.xml' % name
    put(path[6:], '''<?xml version="1.0" encoding="utf-8"?>
<clothingItem>
	<m_MaleModel>media\\models_X\\fpv\\gear\\%s.fbx</m_MaleModel>
	<m_FemaleModel>media\\models_X\\fpv\\gear\\%s.fbx</m_FemaleModel>
	<m_GUID>%s</m_GUID>
	<m_Static>true</m_Static>
	<m_AllowRandomHue>false</m_AllowRandomHue>
	<m_AllowRandomTint>false</m_AllowRandomTint>
	<m_AttachBone>%s</m_AttachBone>
	<m_MasksFolder>none</m_MasksFolder>
	<textureChoices>fpv\\fpv_gear</textureChoices>
</clothingItem>
''' % (model.format('m'), model.format('f'), guid, bone))
    table.append('\t<files>\n\t\t<path>%s</path>\n\t\t<guid>%s</guid>\n\t</files>\n' % (path, guid))
put('fileGuidTable.xml', '<?xml version="1.0" encoding="utf-8"?>\n<fileGuidTable>\n%s</fileGuidTable>\n' % ''.join(table))

# ---- items and their models
back = json.load(io.open(os.path.join(ROOT, 'models_X/fpv/back/back.json'), encoding='utf-8'))
out = ['/* Made by tools/gear.py. Change it there. */\nmodule Base\n{\n']


def model(name, mesh, texture, scale):
    out.append('    model %s\n    {\n        mesh = %s,\n        texture = %s,\n        scale = %s,\n    }\n\n'
               % (name, mesh, texture, scale))


def item(name, **kw):
    out.append('    item %s\n    {\n%s    }\n\n' % (name, ''.join('        %s = %s,\n' % kv for kv in kw.items())))


GEAR = 'fpv/fpv_gear'
model('VFPVGogglesOpen', 'fpv/gear/Goggles_item_open', GEAR, 0.9)
model('VFPVGogglesDown', 'fpv/gear/Goggles_item_closed', GEAR, 0.9)
model('VFPVController', 'fpv/gear/Controller', GEAR, 0.9)
# A Tinywhoop as big as a real 65 mm one, 9 cm across (DVD 09.12.2026: "like a real one"); it
# used to be drawn at 1.1 like the 5" and looked bigger than it.
WHOOP = {'Tablas': 0.385, 'PillBody': 0.454}
model('VFPVTablasParked', 'fpv/variants/Tablas_props', 'fpv/fpv_drone', WHOOP['Tablas'])
model('VFPVPillBodyParked', 'fpv/variants/PillBody_props', 'fpv/fpv_drone', WHOOP['PillBody'])
for c in ('Green', 'Yellow', 'Red', 'Blue'):
    model('VFPVModule' + c, 'fpv/gear/fpv_module_' + c.lower(), 'fpv/fpv_module_' + c.lower(), 0.9)
for name, m in back['models'].items():
    # Hung from a rope the drone is drawn at the size the modeller gave for that.
    whoop = next((v / 1.1 for k, v in WHOOP.items() if name.startswith(k + '_')), 1)
    model('VFPVBack_' + name, 'fpv/back/' + name, 'fpv/fpv_back', round((0.77 if name.endswith('_hang') else 0.6545) * whoop, 3))

goggles = dict(DisplayCategory='Electronics', ItemType='base:clothing', Weight=0.4, Icon='SafetyGoggles',
               BloodLocation='Head', BodyLocation='base:maskeyes', CanHaveHoles='false', Cosmetic='true')
item('VFPVGoggles', DisplayName='Goggles', ClothingItem='VFPV_Goggles_Open', WorldStaticModel='VFPVGogglesOpen',
     ClothingItemExtra='Base.VFPVGogglesDown', ClothingItemExtraOption='VFPVGogglesDown',
     ClothingExtraSubmenu='VFPVGogglesUp', **goggles)
item('VFPVGogglesDown', DisplayName='Goggles (down)', ClothingItem='VFPV_Goggles_Down',
     WorldStaticModel='VFPVGogglesDown', ClothingItemExtra='Base.VFPVGoggles', ClothingItemExtraOption='VFPVGogglesUp',
     ClothingExtraSubmenu='VFPVGogglesDown', **goggles)
radio = dict(DisplayCategory='Electronics', ItemType='base:clothing', Weight=0.7, Icon='WalkieTalkieBudget',
             BodyLocation='fpvdrone:strap', CanHaveHoles='false', Cosmetic='true', WorldStaticModel='VFPVController',
             StaticModel='VFPVController')
item('VFPVController', DisplayName='Controller', ClothingItem='VFPV_Controller_Strap', **radio)
item('VFPVControllerHeld', DisplayName='Controller', ClothingItem='VFPV_Controller_Held', **radio)
for name, title, m, w in (('VFPVTablas', 'Tablas', 'VFPVTablasParked', 0.05),
                          ('VFPVPillBody', 'PillBody', 'VFPVPillBodyParked', 0.05)):
    item(name, DisplayCategory='Electronics', ItemType='base:normal', DisplayName=title, Weight=w, Icon='VFPVBleatley',
         StaticModel=m, WorldStaticModel=m, AttachmentType=name)
for c in ('Green', 'Yellow', 'Red', 'Blue'):
    item('VFPVModule' + c, DisplayCategory='Electronics', ItemType='base:normal', DisplayName='FPV Module (%s)' % c.lower(),
         Weight=0.02, Icon='Receiver', WorldStaticModel='VFPVModule' + c)
out.append('}\n')
put('scripts/VFPVDrone_gear.txt', ''.join(out))

# ---- where on which bag: bone space, male and female
bags = dict(back['bags'])
bags['default'] = back['default']
# The modeller's names for bags of other mods, by the file each is drawn with: that is all the game
# will say about a bag.
DRAWN = {
    'Bag_L_Tight': 'bag_l_tight', 'Bag_XLCoffin_Tight': 'bag_xlcoffin_tight', 'Bag_Coffin_Tight': 'bag_coffin_tight',
    'Bag_Small_Tight': 'bag_small_tight', 'Bag_Duffel_Tight': 'bag_duffel_tight',
    'Bag_ALICEpack_Army_Tier1': 'alicepack', 'Bag_B4BHoffman': 'backpackhoffman', 'Bag_B4BEvangelo': 'backpackevangelo',
    'Bag_B4BHolly': 'backpackholly', 'Bag_B4BWalker': 'backpackwalker', 'Bag_Packsport_Plain': 'packportbackpackplain',
    'Bag_PAWSBackpackAZ': 'spiffobackpack', 'Bag_RoadsideDuffel': 'roadsideduffel', 'AliceBackpack': 'alicebackpack',
    'GugaBackpack': 'gugabackpack', 'ZhiziBackpack': 'zhizibackpack',
}
for name, b in back['mod_bags'].items():
    bags[DRAWN[name.split('/')[1]]] = b
lua = ['-- Made by tools/gear.py from models_X/fpv/back/back.json. Change it there.\n', 'VFPVBackData = {\n']
for key, b in bags.items():
    lua.append('    ["%s"] = {\n' % key)
    for g in ('M', 'F'):
        lua.append('        %s = {\n' % g)
        for slot, v in (b.get(g) or b['M']).items():
            lua.append('            %s = { model = "VFPVBack_%s", at = { %s }, turn = { %s } },\n' % (
                slot, v['model'], ', '.join('%.4f' % x for x in v['offset']),
                ', '.join('%.1f' % x for x in v['rotate_guess'])))
        lua.append('        },\n')
    lua.append('    },\n')
lua.append('}\n')
put('lua/shared/VFPV_BackData.lua', ''.join(lua))
