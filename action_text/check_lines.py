"""Validates Action Text line files. Usage: python check_lines.py
Checks JSON, allowed state keys, line length, entity IDs against entities-reference.txt (vanilla allowed),
and lists entries whose lines include speech (no asterisks) so animal entries can be reviewed by eye."""
import json, os, sys, glob

HERE = os.path.dirname(os.path.abspath(__file__))
LINES = os.path.join(HERE, 'res', 'assets', 'action_text', 'lines')
STATES = {'idle', 'idle_night', 'idle_rain', 'greet', 'stared', 'hurt', 'low_health', 'attack_start',
          'attacking', 'burning', 'water', 'sleeping', 'death', 'tamed', 'group'}

known = set()
with open(os.path.join(HERE, 'entities-reference.txt'), encoding='utf8') as f:
    for line in f:
        if ':' in line and not line.startswith('##'):
            known.add(line.split('\t')[0].strip())

problems = 0
speaking = []
total_entities = 0
for path in sorted(glob.glob(os.path.join(LINES, '*.json'))):
    name = os.path.basename(path)
    try:
        data = json.load(open(path, encoding='utf8'))
    except Exception as e:
        print(f'BAD JSON {name}: {e}')
        problems += 1
        continue
    for section in ('groups', 'entities'):
        for owner, states in data.get(section, {}).items():
            if section == 'entities':
                total_entities += 1
                if not owner.startswith('minecraft:') and owner not in known:
                    print(f'UNKNOWN ID {name}: {owner}')
                    problems += 1
                if 'idle' not in states:
                    print(f'NO IDLE {name}: {owner}')
            if not isinstance(states, dict):
                print(f'BAD ENTRY {name}: {owner}')
                problems += 1
                continue
            talk = False
            for st, lines in states.items():
                if st not in STATES:
                    print(f'BAD STATE {name}: {owner}.{st}')
                    problems += 1
                if st == 'group':
                    continue
                if not isinstance(lines, list):
                    print(f'NOT A LIST {name}: {owner}.{st}')
                    problems += 1
                    continue
                for ln in lines:
                    if len(ln) > 60:
                        print(f'LONG ({len(ln)}) {name}: {owner}.{st}: {ln}')
                    if '*' not in ln:
                        talk = True
            if section == 'entities' and talk:
                speaking.append(owner)
print(f'{total_entities} entities checked, {problems} problems')
if '-v' in sys.argv:
    print('Entries with spoken lines (review that none are animals):')
    print('  ' + '\n  '.join(speaking))
