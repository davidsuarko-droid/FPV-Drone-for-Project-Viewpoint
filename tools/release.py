# -*- coding: utf-8 -*-
"""One release, told everywhere at once: GitHub, the Steam Workshop, Discord.

    python tools/release.py          shows what would go where, sends nothing
    python tools/release.py --send   sends it. Only on the maintainer's word.

The words come from two files: docs/discord/news.md (what changed; {version} is filled in) and
docs/discord/roadmap.md. The build has to be made, installed and committed before.
"""
import filecmp, io, os, re, shutil, subprocess, sys

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..')
WS = os.path.join(os.environ['USERPROFILE'], 'Zomboid', 'Workshop', 'ViewpointFPVDrone')
STEAM = 'C:/steamcmd'
BOT = 'D:/Claude_games/siipi/siipi.py'         # the Discord bot, a project of its own
PAGE = 'https://steamcommunity.com/sharedfiles/filedetails/?id=3857972119'


def same(a, b):
    d = filecmp.dircmp(a, b, ignore=[])
    if d.left_only or d.right_only or d.funny_files: return False
    if filecmp.cmpfiles(a, b, d.common_files, shallow=False)[1:] != ([], []): return False
    return all(same(os.path.join(a, s), os.path.join(b, s)) for s in d.common_dirs)


def tool(*a): subprocess.run([sys.executable, os.path.join('tools', a[0])] + list(a[1:]), check=True)


def bot(*a): subprocess.run([sys.executable, BOT] + list(a), check=True)


def upload(note):
    shutil.copyfile('workshop/workshop.txt', os.path.join(WS, 'workshop.txt'))
    tool('workshop_vdf.py', note)
    # the account's name is private: it goes to steamcmd and is cut out of what steamcmd prints
    users = io.open(STEAM + '/config/config.vdf', encoding='utf-8', errors='replace').read()
    login = re.search(r'"Accounts"\s*\{\s*"([^"]+)"', users)[1]
    r = subprocess.run([STEAM + '/steamcmd.exe', '+login', login, '+workshop_build_item',
                        os.path.abspath('out/workshop.vdf'), '+quit'], stdin=subprocess.DEVNULL,
                       stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    text = r.stdout.decode('utf-8', 'replace').replace(login, '<login>')
    if 'Committing update...Success' not in text: raise SystemExit('Steam did not take it:\n' + text[-1500:])


def main():
    os.chdir(ROOT)
    sys.stdout.reconfigure(encoding='utf-8')
    version = re.search(r'modversion=(\S+)', io.open('mod/42/mod.info', encoding='utf-8').read())[1]
    news = io.open('docs/discord/news.md', encoding='utf-8').read().strip().replace('{version}', version)
    road = io.open('docs/discord/roadmap.md', encoding='utf-8').read().strip()
    post = news + '\n' + PAGE
    for text in (post, road): assert len(text) <= 2000, 'Discord takes 2000 characters, this is %d' % len(text)
    assert not subprocess.run(['git', 'status', '--porcelain', '-uno'], stdout=subprocess.PIPE).stdout, 'commit first'
    assert same('mod/42', os.path.join(WS, 'Contents/mods/ViewpointFPVDrone/42')), 'run build.ps1 -Install first'
    print('GitHub: every commit up to now\n\nSteam %s, change note and Discord #announcements:\n%s\n\nDiscord #roadmap:\n%s'
          % (version, post, road))
    if '--send' not in sys.argv: return
    bot('--who')   # the bot has to answer before anything goes out
    # Steam last but Discord: nobody is told about a version that is not there yet
    tool('publish.py', '--push')
    upload(news.replace('**', ''))
    os.makedirs('out', exist_ok=True)
    io.open('out/news.md', 'w', encoding='utf-8').write(post)
    bot('--post', 'announcements', 'out/news.md')
    bot('--say', 'roadmap', 'docs/discord/roadmap.md')


main()
