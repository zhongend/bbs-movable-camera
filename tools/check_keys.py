"""Checks that every MCKeys constant exists in both language files and is used in code."""
import glob
import io
import json
import re

src = io.open('src/main/java/com/movablecamera/client/MCKeys.java', encoding='utf-8').read()
keys = ['movablecamera.' + k for k in re.findall(r'k\("([^"]+)"\)', src)]

ok = True

for lang in ('en_us', 'zh_cn'):
    data = json.load(io.open('src/main/resources/assets/movablecamera/assets/lang/%s.json' % lang, encoding='utf-8'))
    missing = [k for k in keys if k not in data]
    extra = [k for k in data if k not in keys and not k.startswith('bbs.')]
    print(lang, 'keys:', len(keys), 'missing:', missing)
    print(lang, 'extra:', extra)

    if missing or extra:
        ok = False

fields = set(re.findall(r'public static final IKey ([A-Z0-9_]+)', src))
used = set()

for path in glob.glob('src/main/java/com/movablecamera/**/*.java', recursive=True):
    text = io.open(path, encoding='utf-8').read()
    used.update(re.findall(r'MCKeys\.([A-Z0-9_]+)', text))

print('missing fields:', sorted(used - fields))
print('unused fields:', sorted(fields - used))

if used - fields:
    ok = False

raise SystemExit(0 if ok else 1)
