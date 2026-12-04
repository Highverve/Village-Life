"""Flags asterisk lines that describe a sound or action instead of imitating it.
Usage: python -I sfx_check.py [file.json ...]   (default: every lines file)
Rule: text inside *...* must be pure onomatopoeia, 1-3 sound words, e.g. *chuff*, *HISSSS*, *rattle rattle*."""
import json, glob, os, re, sys
HERE = os.path.dirname(os.path.abspath(__file__))
LINES = os.path.join(HERE, 'res', 'assets', 'action_text', 'lines')
WORDS = re.compile(r"\b(a|an|and|the|its|it|of|at|to|from|with|in|on|into|you|your|his|her|their|them|is|are|was|by|for|up|down|away|off|over|through|around|toward|towards|back|out|then|as|like|while|softly|quietly|gently|slowly|low|soft|faint|loud|tiny|deep|distant)\b", re.I)
names = sys.argv[1:] or [os.path.basename(p) for p in sorted(glob.glob(os.path.join(LINES, '*.json')))]
flagged = 0
for name in names:
    d = json.load(open(os.path.join(LINES, os.path.basename(name)), encoding='utf8'))
    for sec in ('groups', 'entities', 'sounds'):
        for owner, v in d.get(sec, {}).items():
            items = v.items() if isinstance(v, dict) else [('', v)]
            for st, ls in items:
                if st == 'group' or not isinstance(ls, list):
                    continue
                for l in ls:
                    for inner in re.findall(r'\*([^*]+)\*', l):
                        if WORDS.search(inner) or len(inner.split()) > 3:
                            flagged += 1
                            print(f'{os.path.basename(name)}: {owner}.{st}: {l}')
                            break
print(f'{flagged} flagged')
