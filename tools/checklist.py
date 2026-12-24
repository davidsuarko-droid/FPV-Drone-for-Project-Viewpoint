# -*- coding: utf-8 -*-
"""CHECKLIST.md against the code and the tests.

    python tools/checklist.py

Fails when a row names a file, a function or a check that is not there any more, when a row has no
mark, and when a source file is in no row at all. Says which rows the uncommitted edit touches, and
which confirmed ones have had their code changed since the build they were confirmed on.
"""
import glob, io, os, re, subprocess, sys

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..')
sys.stdout.reconfigure(encoding='utf-8', errors='replace')


def read(p):
    return io.open(os.path.join(ROOT, p), encoding='utf-8', errors='replace', newline='').read()


def git(*a):
    r = subprocess.run(('git', '-C', ROOT) + a, capture_output=True)
    return r.stdout if r.returncode == 0 else None


def at(rev, p):
    b = git('show', '%s:%s' % (rev, p))
    return None if b is None else b.decode('utf-8', 'replace')


def block(text, name):
    """The function, found by its header, ended by the first line as far left that closes it."""
    if text is None:
        return None
    lines = text.replace('\r\n', '\n').split('\n')
    if not name:
        return '\n'.join(lines)
    head = re.compile(r'( *)(?:(?:local )?function (?:\w+[.:])?%s\(|[\w<>\[\],. ]+ %s\()' % (name, name))
    got = []
    for i, l in enumerate(lines):
        m = head.match(l)
        if not m or len(m.group(1)) > 4 or re.match(r' *(return|else|new|and|or)\b', l):
            continue
        j = i
        if not re.search(r'(\}|\bend) *$', l):
            while j + 1 < len(lines):
                j += 1
                if re.match(m.group(1) + r'(\}|end\b)', lines[j]):
                    break
        got += [x.strip() for x in lines[i:j + 1] if not re.match(r'\s*(--|//|\*|/\*)', x)]
    return '\n'.join(got) or None


def rows(text):
    return re.findall(r'^\| ([A-Z]\d+) \| (.+?) \| (.+?) \| (.*?) \|\s*$', text, re.M)


def main():
    bad, files = [], {}
    if git('ls-files') is None:
        print('checklist: skipped, this is not a git clone')
        return 0
    for p in git('ls-files', '--cached', '--others', '--exclude-standard', 'src', 'mod/42', 'tools/HotSwap.java').decode('utf-8').split('\n'):
        files.setdefault(os.path.basename(p), p)
    tests = ''.join(read(os.path.relpath(p, ROOT)) for p in glob.glob(os.path.join(ROOT, 'test/fpv/*.java')))
    table = rows(read('CHECKLIST.md'))
    named, ids, now, again, gone, count = set(), set(), [], [], [], {}
    if len(table) < 60:
        bad.append('only %d rows read out of CHECKLIST.md' % len(table))
    for no, what, mark, watch in table:
        if no in ids:
            bad.append('%s is there twice' % no)
        ids.add(no)
        kind = mark.split()[0]
        count[kind] = count.get(kind, 0) + 1
        seen = re.search(r'`(\w{7,})`', mark)
        if kind not in ('✅', '⚠️', '🔧', '❔', '❌') or (kind in ('✅', '⚠️') and not seen):
            bad.append('%s: mark "%s"' % (no, mark))
            continue
        if seen and git('cat-file', '-e', seen.group(1) + '^{commit}') is None:
            gone.append('%s %s' % (no, seen.group(1)))
            seen = None     # the public history has other hashes: the rest of the row is still checked
        edited = changed = False
        for f, fn in re.findall(r'`([\w.]+?)(?:#(\w+))?`', watch):
            if f not in files:
                bad.append('%s: no file %s' % (no, f))
                continue
            p = files[f]
            named.add(p)
            here = block(read(p), fn)
            if here is None:
                bad.append('%s: no %s in %s' % (no, fn, f))
                continue
            edited |= here != block(at('HEAD', p), fn)
            changed |= bool(seen) and here != block(at(seen.group(1), p), fn)
        for t in re.findall('«(.+?)»', watch):
            if t not in tests:
                bad.append('%s: no check "%s"' % (no, t))
        if edited:
            now.append('  %s %s %s' % (no, kind, what))
        if changed:
            again.append('  %s %s' % (no, what))
    for f, p in sorted(files.items()):
        if re.search(r'\.(java|lua)$', p) and p not in named and os.path.exists(os.path.join(ROOT, p)) \
                and f not in NO_ROW:
            bad.append('%s is in no row' % f)
    print('checklist: %d rows, %s' % (len(table), ', '.join('%s %d' % k for k in sorted(count.items()))))
    if now:
        print('touched by this edit:\n' + '\n'.join(now))
    if again:
        print('confirmed, but the code has changed since - look again:\n' + '\n'.join(again))
    if gone:
        print('confirmed on a commit this history does not have: ' + ', '.join(gone))
    for b in bad:
        print('FAIL ' + b)
    return 1 if bad else 0


# Nothing a pilot would notice by itself: the wrappers, the window outside the game, the glyphs.
NO_ROW = {'Main.java', 'Calibrate.java', 'CalibrateUI.java', 'Predict.java', 'VFPV_Glyphs.lua', 'registries.lua'}

if __name__ == '__main__':
    sys.exit(main())
