# -*- coding: utf-8 -*-
# SPDX-License-Identifier: GPL-3.0-or-later
# With the linking exception in LICENSE-EXCEPTION.md (GPL section 7).
"""Clips for the guide in F10: pick a slide, press Record, go back to the game and fly.

    python tools/guide_clip.py            the window
    python tools/guide_clip.py --check    no window: one frame off the screen, and how long it takes

Five seconds to get back to the game, a beep, three seconds of recording, two beeps. The frames go
where the guide takes them from, media/ui/VFPV/Guide/<clip>/1.png, 2.png ... at ten a second, in this
project and in the installed mod; the game shows them after a restart. Needs Pillow.
"""
import os, re, sys, threading, time
from PIL import Image, ImageGrab

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..')
GUIDE = os.path.join('mod', '42', 'media', 'ui', 'VFPV', 'Guide')
INSTALLED = os.path.join(os.path.expanduser('~'), 'Zomboid', 'mods', 'ViewpointFPVDrone', '42')
SIZE, FPS, WAIT = (576, 324), 10, 5         # the size and the pace VFPV_Setup.lua draws them at


def slides():
    text = open(os.path.join(ROOT, 'mod/42/media/lua/client/VFPV_Setup.lua'), encoding='utf-8').read()
    return re.findall(r'\{ clip = "(\w+)"', text)


def folders(clip):
    out = [os.path.join(ROOT, GUIDE, clip)]
    if os.path.isdir(INSTALLED):
        out.append(os.path.join(INSTALLED, 'media', 'ui', 'VFPV', 'Guide', clip))
    return out


def shot():
    im = ImageGrab.grab().convert('RGB')
    w, h = im.size                          # the middle of it in 16:9, whatever the screen
    cw = min(w, h * 16 // 9); ch = cw * 9 // 16
    return im.crop(((w - cw) // 2, (h - ch) // 2, (w + cw) // 2, (h + ch) // 2))


def record(seconds):
    frames, start = [], time.perf_counter()
    for i in range(int(seconds * FPS)):
        time.sleep(max(0, start + i / FPS - time.perf_counter()))
        frames.append(shot().resize(SIZE, Image.BILINEAR))
    return frames


def black(frames):
    return all(max(hi for _, hi in f.getextrema()) < 8 for f in frames)


def save(clip, frames):
    small = [f.quantize(128, dither=Image.Dither.NONE) for f in frames]     # a third of the size in full colour
    for folder in folders(clip):
        os.makedirs(folder, exist_ok=True)
        for i, f in enumerate(small, 1):
            f.save(os.path.join(folder, f'{i}.png'), optimize=True)
        i = len(small) + 1                  # the tail of a longer clip recorded here before
        while os.path.exists(os.path.join(folder, f'{i}.png')):
            os.remove(os.path.join(folder, f'{i}.png')); i += 1
    return sum(os.path.getsize(os.path.join(folders(clip)[0], f'{i}.png')) for i in range(1, len(small) + 1))


def window():
    import tkinter as tk, winsound
    names = slides()
    top = tk.Tk(); top.title('FPV: clips for the guide'); top.attributes('-topmost', True)
    box = tk.Listbox(top, height=len(names), width=34, font=('Segoe UI', 12), exportselection=False)
    said = tk.StringVar(value='Pick a slide and press Record')

    def fill(at=0):
        box.delete(0, 'end')
        for n in names:
            box.insert('end', ('✔ ' if os.path.exists(os.path.join(folders(n)[0], '1.png')) else '    ') + n)
        box.selection_set(at)

    def say(text): top.after(0, said.set, text)

    def work(at, clip, seconds):
        try:
            for left in range(WAIT, 0, -1):
                say(f'{clip}: back to the game, {left}…'); time.sleep(1)
            winsound.Beep(880, 150)
            frames = record(seconds)
            winsound.Beep(660, 120); winsound.Beep(660, 120)
            if black(frames):
                say('The frames are black: set the game to borderless window')
            else:
                say(f'{clip}: done, {len(frames)} frames, {save(clip, frames) / 1e6:.1f} MB. Shows after the game restarts')
        except Exception as e:
            say(f'Failed: {e}')
        top.after(0, fill, at); top.after(0, lambda: go.config(state='normal'))

    def press():
        at = box.curselection()[0]; go.config(state='disabled')
        threading.Thread(target=work, args=(at, names[at], length.get()), daemon=True).start()

    length = tk.IntVar(value=3)
    box.pack(padx=12, pady=(12, 6)); fill()
    tk.Scale(top, from_=2, to=8, orient='horizontal', variable=length, label='seconds', length=300).pack()
    go = tk.Button(top, text='Record', font=('Segoe UI', 13), command=press); go.pack(pady=6)
    tk.Label(top, textvariable=said, wraplength=310, justify='left').pack(padx=12, pady=(0, 12))
    top.mainloop()


if __name__ == '__main__':
    if '--check' in sys.argv:
        assert len(slides()) >= 5, 'no slides found in VFPV_Setup.lua'
        t = time.perf_counter(); f = record(1); took = time.perf_counter() - t
        print(f'{len(slides())} slides; {len(f)} frames in {took:.2f} s; {"BLACK" if black(f) else "picture there"}')
        assert len(f) == FPS and took < 1.5, 'the screen is read too slowly for ten frames a second'
    else:
        window()
