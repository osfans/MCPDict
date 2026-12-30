"""字組依 langs.rowid 及組內字序編號。各方言只保存排列，不複製讀音或註釋。"""
import json
import re
import zlib
from collections import defaultdict


def note_key(note, char):
    text = (note or '').replace('*' + char + '*', '~').replace('～', '~').replace(' ', '')
    text = text.replace('（', '(').replace('）', ')').replace('，', ',').replace('：', ':')
    return re.sub(r'^\(([^()]*)\)$', r'\1', text)


class HomophoneOrder:
    def __init__(self, conn):
        self.conn = conn
        conn.execute('CREATE TABLE homophone_order (語言 TEXT PRIMARY KEY, 順序 BLOB NOT NULL) WITHOUT ROWID')
        conn.execute('CREATE TABLE homophone_forms (正字 TEXT PRIMARY KEY, 原字 TEXT NOT NULL) WITHOUT ROWID')
        self.forms = defaultdict(dict)

    def save(self, label, groups, entries, splits, normalize):
        if not groups:
            return
        # 有註的字各是一筆；無註的字原來就合併成以空格分隔的字組。
        lookup = defaultdict(list)
        by_note = defaultdict(list)
        total = 0
        for chars, _, sound, note in entries:
            for char in chars.split(' '):
                if char:
                    key = note_key(note, char)
                    lookup[sound, char].append((total, key))
                    by_note[char, key].append((sound, total))
                    total += 1
        order = []
        used = set()
        for sound, items in groups.items():
            split = splits.get(sound)
            for glyph, note in items:
                char = normalize(glyph)
                candidates = lookup.get((sound, char))
                if not candidates and sound and sound[-1] in "+-*/=?@\\":
                    marker = dict(zip("+-*/=?@\\", ("又", "白", "俗", "書", "文", "存疑", "訓", "語")))
                    candidates = lookup.get((sound[:-1], char))
                    if candidates:
                        note = '(' + marker[sound[-1]] + ')' + note
                if not candidates and note.startswith('（<）'):
                    candidates = lookup.get((sound + '<', char))
                if not candidates or len(candidates) > 1 or note:
                    key = note_key(note, glyph)
                    # 檢索庫會再正音一次。如舌尖元音有別，只採用同字同註、調號相同且唯一的記錄。
                    if not candidates or all(n != key for _, n in candidates):
                        tones = re.findall(r'\d+', sound)
                        options = [pos for other, pos in by_note.get((char, key), ())
                                   if re.findall(r'\d+', other) == tones]
                        if len(options) == 1:
                            candidates = [(options[0], key)]
                    if not candidates:
                        continue
                    index = min(candidates, key=lambda c: (c[1] != key, c[0] in used))[0]
                else:
                    index = candidates[0][0]
                used.add(index)
                # 負數指定下一項的聲母長度；非負數 = 字序 + 原字形序號 × 總字數。
                if split is not None:
                    order.append(-1 - split)
                    split = None
                if glyph != char:
                    options = self.forms[char]
                    slot = options.setdefault(glyph, len(options) + 1)
                    index += slot * total
                order.append(index)
        if order:
            data = zlib.compress(json.dumps(order, separators=(',', ':')).encode('ascii'))
            self.conn.execute('INSERT INTO homophone_order VALUES (?,?)', (label, data))
        return total, len(used)

    def finish(self):
        # 各方言共用一份異形對照，序號自一開始；零代表檢索庫字形。
        self.conn.executemany('INSERT INTO homophone_forms VALUES (?,?)',
                              ((char, ''.join(variants)) for char, variants in self.forms.items()))
