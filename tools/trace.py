#!/usr/bin/env python3
"""Turn a session into a page: what was flown, what happened, and what looks wrong.

The recording is ten rows a second, so an evening is a hundred thousand of them and reading it
by eye is not reading. This does the part a person should not: splits the file into flights,
summarises each, lists the events, and hunts the file for the shapes that mean something broke
- a number that stopped being a number, a value frozen while the drone was moving, a frame that
took half a second, a pack below where a pack should go.

It also reads the game's own console.txt, because half of what goes wrong says so there and
the two together are worth more than either: an error at 20:41:07 next to the row that says
the drone was upside down at the time.

    python tools/trace.py                        # the usual places
    python tools/trace.py path/to/fpv-flight.csv [console.txt]
"""
import csv
import io
import os
import re
import sys

NUMERIC_FROM = 2          # columns before this are the kind and the stamp


# Windows consoles still default to a codepage that cannot hold this file's own text.
if hasattr(sys.stdout, 'reconfigure'):
    sys.stdout.reconfigure(encoding='utf-8', errors='replace')


def usual_places():
    home = os.environ.get('ZOMBOID_FOLDER') or os.path.join(
            os.path.expanduser('~'), 'Zomboid')
    return os.path.join(home, 'fpv-flight.csv'), os.path.join(home, 'console.txt')


def read(path):
    with open(path, encoding='utf-8', errors='replace') as f:
        rows = list(csv.reader(f))
    if not rows:
        return [], [], []
    header = rows[0]
    states = [r for r in rows[1:] if r and r[0] == 'S' and len(r) == len(header)]
    events = [r for r in rows[1:] if r and r[0] == 'E']
    return header, states, events


def number(row, header, name, default=float('nan')):
    try:
        return float(row[header.index(name)])
    except (ValueError, IndexError):
        return default


def flights(states, header):
    """Split where the clock goes backwards: each launch starts its seconds again at zero."""
    out, current, last = [], [], -1.0
    for r in states:
        t = number(r, header, 'seconds')
        if t < last - 0.5 and current:
            out.append(current)
            current = []
        current.append(r)
        last = t
    if current:
        out.append(current)
    return out


def span(rows, header, name):
    vals = [number(r, header, name) for r in rows]
    vals = [v for v in vals if v == v]
    return (min(vals), max(vals)) if vals else (float('nan'), float('nan'))


def summarise(rows, header, n):
    secs = span(rows, header, 'seconds')[1]
    print(f'\n  Flight {n}: {secs:.0f} s, {len(rows)} rows')
    for name, label, fmt in (
            ('kph', 'speed', '{:.0f} km/h'),
            ('heightM', 'height over floor', '{:.1f} m'),
            ('soc', 'charge', '{:.0f}%'),
            ('hottestC', 'motor', '{:.0f} C'),
            ('signal', 'signal', '{:.0f}%'),
            ('amps', 'current', '{:.0f} A')):
        lo, hi = span(rows, header, name)
        if lo != lo:
            continue
        print(f'    {label:<18} {fmt.format(lo)} .. {fmt.format(hi)}')


def complaints(rows, header, events):
    """The shapes that mean something broke. Each one is a thing that has actually happened."""
    found = []

    for i, r in enumerate(rows):
        if any(v == 'nan' for v in r[NUMERIC_FROM:]):
            bad = [header[j] for j, v in enumerate(r) if v == 'nan']
            found.append(f'row {i + 2}: not a number in {", ".join(bad)} - '
                         f'it reaches the camera pose and blacks the screen out')
            break

    for name, limit, why in (
            ('hottestC', 90, 'the motor is past where it loses thrust'),
            ('kph', 220, 'faster than anything the model should give'),
            ('clearance', 98.9, None)):
        lo, hi = span(rows, header, name)
        if hi == hi and hi > limit and why:
            found.append(f'{name} reached {hi:.0f} - {why}')

    lo, _ = span(rows, header, 'heightM')
    if lo == lo and lo < -50:
        found.append(f'height went down to {lo:.0f} m - the drone fell through the world')

    volts = [number(r, header, 'volts') for r in rows]
    volts = [v for v in volts if v == v and v > 0]
    if volts and min(volts) < 9.6:
        found.append(f'voltage fell to {min(volts):.1f} V - lower than a pack survives')

    # A frame that took half a second: the game stalled, and the clock used to count it whole.
    times = [number(r, header, 'seconds') for r in rows]
    gaps = [(b - a, i) for i, (a, b) in enumerate(zip(times, times[1:])) if b - a > 0.5]
    if gaps:
        worst, where = max(gaps)
        found.append(f'{len(gaps)} frame gaps, the worst {worst:.1f} s at row {where + 2}')

    # Something that stopped moving while the drone did not: a reading that froze.
    moving = [r for r in rows if number(r, header, 'kph') > 5]
    if len(moving) > 100:
        for name in ('worldX', 'worldY', 'yaw', 'volts'):
            vals = {r[header.index(name)] for r in moving}
            if len(vals) == 1:
                found.append(f'{name} never changed in the whole flight though the drone flew - frozen')

    # Scraping a wall at walking pace is what flying indoors is; it is not a finding. Only
    # hits that would have broken something are worth counting.
    hard = [e for e in events if len(e) > 4 and e[3] in ('crash', 'bump')
            and re.search(r'at (\d+) km/h', e[4])
            and int(re.search(r'at (\d+) km/h', e[4]).group(1)) > 25]
    if len(hard) > 15:
        found.append(f'{len(hard)} hits faster than 25 km/h - a lot for one flight')

    return found


def console(path):
    if not os.path.exists(path):
        return
    ours, errors = [], []
    with open(path, encoding='utf-8', errors='replace') as f:
        for line in f:
            if '[FPVDrone]' in line:
                ours.append(line.rstrip())
            elif re.search(r'\b(ERROR|Exception|error)\b', line) and 'FPV' in line:
                errors.append(line.rstrip())
    if errors:
        print(f'\n  Game errors about us: {len(errors)}')
        for line in errors[:10]:
            print('    ' + line[-160:])
    warns = [l for l in ours if 'WARN' in l or 'ERROR' in l]
    if warns:
        print(f'\n  Our warnings: {len(warns)}')
        seen = set()
        for line in warns:
            key = line.split(']', 1)[-1][:60]
            if key in seen:
                continue
            seen.add(key)
            print('    ' + line[-160:])


def main():
    csv_path, log_path = usual_places()
    if len(sys.argv) > 1:
        csv_path = sys.argv[1]
    if len(sys.argv) > 2:
        log_path = sys.argv[2]

    if not os.path.exists(csv_path):
        print(f'no recording: {csv_path}')
        print('turn on "Write a flight recording" on the Viewpoint settings page')
        return 1

    header, states, events = read(csv_path)
    size = os.path.getsize(csv_path) / 1024
    print(f'{csv_path}  ({size:.0f} KB, {len(states)} rows, {len(events)} events)')

    for n, rows in enumerate(flights(states, header), 1):
        summarise(rows, header, n)
        bad = complaints(rows, header, events)
        for line in bad:
            print(f'    !! {line}')

    if events:
        print('\n  Events:')
        for e in events:
            try:
                when = float(e[2])
            except (ValueError, IndexError):
                when = 0.0
            kind = e[3] if len(e) > 3 else '?'
            what = e[4] if len(e) > 4 else ''
            print(f'    {when:7.1f} s  {kind:<8} {what}')

    console(log_path)
    return 0


if __name__ == '__main__':
    sys.exit(main())
