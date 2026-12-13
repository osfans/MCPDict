"""Shared reading boundaries; retain complete tone chains and Unicode IPA."""
import re
import unicodedata
from functools import lru_cache
from pathlib import Path

TONES = set('0123456789⁰¹²³⁴⁵⁶⁷⁸⁹˩˨˧˦˥')
HYPHENS = set('-⁻‐‑–')
CORNERS = set('꜀꜁꜂꜃꜄꜅꜆꜇')
BRACKETS = {'(': ')', '[': ']', '{': '}', '（': '）'}
HAN = re.compile(r'[\u3400-\u9fff\uf900-\ufaff\U00020000-\U0003347f□〇]')
# tools/tables/_表.py::_正音 recognises these zero-initial spellings.
# Lower-case ø is a vowel; ʔ is a glottal stop. Neither is a zero initial.
ZERO_INITIALS = set('∅ØǾ〇0零◌')
VARIATION_SELECTORS = set(chr(c) for c in range(0xfe00, 0xfe10))
POSTMODIFIERS = set('ʰʱʲʷˀˤːˑ')
ASPIRATION_MARKS = set("ʼ’'‘′ʻ")
SUPERSCRIPT_DIGITS = str.maketrans('0123456789', '⁰¹²³⁴⁵⁶⁷⁸⁹')
TONE_DIGITS = '0123456789⁰¹²³⁴⁵⁶⁷⁸⁹'
TONE_HYPHEN = re.compile(fr'(?<=[{TONE_DIGITS}])\s*[-⁻‐‑–−]\s*(?=[{TONE_DIGITS}])')
TIGHT_CONNECTORS = re.compile(r'\s*([…⋯/—\-⁻‐‑–−])\s*')


@lru_cache(maxsize=2)
def owner_translation(filename):
    # Read the character builder's actual tables, so the two builders share
    # literal symbol replacements without importing its phonological parser.
    path = Path(__file__).resolve().parents[2] / 'tools/tables/data' / filename
    mapping = {}
    for number, row in enumerate(path.read_text(encoding='utf-8-sig').splitlines(), 1):
        if not row or row.startswith('#'):
            continue
        parts = row.split('\t')
        if len(parts) != 2 or len(parts[0]) != 1:
            raise ValueError(f'{path.name} 行{number} 的音標替換規則無效')
        mapping[parts[0]] = parts[1]
    return str.maketrans(mapping)


def normalize_symbols(value):
    """Apply shared 正形/正音 literal substitutions to the IPA field only."""
    # Em dashes join word-level readings; retain their spelling and length.
    ipas = owner_translation('正音.tsv') | {ord('—'): '—'}
    return value.translate(owner_translation('正形.tsv')).translate(ipas).replace('tc', 'tɕ')


def normalize_tone_numbers(value, metadata):
    """Superscript tone values only when the archive checkbox is enabled."""
    enabled = metadata.get('詞表使用調值')
    if enabled is None:
        enabled = metadata.get('字表使用調值', False)
    if str(enabled).strip().lower() not in ('☑', '✓', '✔', '是', '1', 'true'):
        return value
    return TONE_HYPHEN.sub('⁻', value).translate(SUPERSCRIPT_DIGITS)


def zero_prefix_end(value, position):
    """Remove zero onsets only when a following phonetic body is present."""
    i = position
    while i < len(value) and value[i] in ZERO_INITIALS:
        previous = value[i]
        i += 1
        if previous == 'Ø' and i < len(value) and value[i] == '\u0301':
            i += 1  # Ǿ is the decomposed spelling of Ǿ.
        while i < len(value) and value[i] in VARIATION_SELECTORS:
            i += 1
    following = i
    while following < len(value) and value[following].isspace():
        following += 1
    if i > position and following < len(value) and letter(value[following]) and value[following] not in TONES | CORNERS:
        return following
    return position


def space_parentheses(value):
    """Separate parenthesized groups from readings, without padding inside."""
    value = value.translate(str.maketrans('（）', '()'))
    value = re.sub(r'\(\s+', '(', value)
    value = re.sub(r'\s+\)', ')', value)
    value = re.sub(r'(?<=[^\s(])\(', ' (', value)
    return re.sub(r'\)(?=[^\s)])', ') ', value)


def normalize_reading(value):
    """Separate tone-ended syllables, then strip confirmed zero onsets.

    No vowel/consonant inventory is needed. Existing untoned syllables retain
    their explicit boundaries; tone chains such as ³¹-⁵⁵ stay together.
    Connectors have no padding; parenthesized alternatives are separated.
    """
    value = space_parentheses(value.replace('\u200b', ''))
    # Join spaced numeric tone chains before deciding whether 0 is an onset.
    value = TONE_HYPHEN.sub(lambda match: match[0].strip(), value)
    spaced = []
    completed = False
    for i, char in enumerate(value):
        begins = ((letter(char) and char not in TONES | CORNERS | POSTMODIFIERS)
                  or (char in ZERO_INITIALS - {'0'} and zero_prefix_end(value, i) > i)
                  or phonetic_bracket(value[i:]))
        if completed and begins and spaced and not spaced[-1].isspace():
            spaced.append(' ')
        spaced.append(char)
        if char in TONES:
            completed = True
        elif char in ')]}）' or mark(char) or char in POSTMODIFIERS:
            pass
        else:
            completed = False
    value = ''.join(spaced)
    result = []
    boundary = True
    i = 0
    while i < len(value):
        if boundary:
            end = zero_prefix_end(value, i)
            if end > i:
                i = end
                continue
        char = value[i]
        result.append(char)
        if char in CORNERS:
            pass  # A prefixed tone-class sign does not hide a zero onset.
        else:
            boundary = char.isspace() or char in '([{（/，,、;；|‖'
        i += 1
    value = re.sub(r'\s+', ' ', ''.join(result)).strip()
    # Connectors remain tight even next to a parenthesized alternative.
    return TIGHT_CONNECTORS.sub(r'\1', value)


def letter(char):
    name = unicodedata.name(char, '')
    return ('LATIN' in name or 'GREEK' in name or unicodedata.category(char) == 'Lm') and char not in CORNERS


def mark(char):
    return unicodedata.category(char).startswith('M')


def start(value):
    return next((i for i, char in enumerate(value) if letter(char)), None)


def phonetic_bracket(value):
    if not value or value[0] not in BRACKETS:
        return False
    end = value.find(BRACKETS[value[0]], 1)
    return end > 1 and not HAN.search(value[1:end]) and start(value[1:end]) is not None


def reading(value, allow_placeholder=False):
    value = value.lstrip()
    if not value:
        raise ValueError('未找到讀音')
    if value.startswith('['):
        end = value.find(']')
        if end < 0 or HAN.search(value[1:end]):
            raise ValueError('方括號讀音不完整或混有漢字')
        if start(value[1:end]) is None:
            raise ValueError('方括號內沒有讀音字母')
        return value[:end+1], value[end+1:].lstrip(' \t\u3000，,：:。')
    i, letters, depth = 0, 0, 0
    while i < len(value):
        char = value[i]
        if char == '\u3000':
            break
        if letter(char):
            letters += 1
        elif char in ZERO_INITIALS and zero_prefix_end(value, i) > i:
            pass
        elif char in VARIATION_SELECTORS and i and value[i-1] in ZERO_INITIALS:
            pass
        elif char in TONES or char in CORNERS or (mark(char) and letters):
            pass
        elif char in ASPIRATION_MARKS and letters:
            pass  # Keep raw aspiration quotes in the IPA until shared normalization.
        elif char in HYPHENS:
            if not letters or i+1 == len(value) or not (value[i+1] in TONES or letter(value[i+1])):
                break
        elif char in ' \t':
            following = value[i+1:].lstrip(' \t')
            if not following or not (letter(following[0]) or following[0] in CORNERS
                                     or zero_prefix_end(following, 0) > 0
                                     or phonetic_bracket(following)
                                     or (depth and following[0] in ')]}）')
                                     or (allow_placeholder and following[0] == '—')):
                break
        elif char in '，,、/.·•‿':
            following = value[i+1:].lstrip(' \t')
            if not following or not (letter(following[0]) or following[0] in CORNERS
                                     or (depth and following[0] in HYPHENS | TONES)):
                break
        elif char in BRACKETS:
            closing = BRACKETS[char]
            end = value.find(closing, i+1)
            if end < 0 or HAN.search(value[i+1:end]):
                break
            depth += 1
        elif char in ')]}）':
            if not depth:
                break
            depth -= 1
        elif char == '—' and allow_placeholder:
            pass
        else:
            break
        i += 1
    if not letters or depth:
        raise ValueError('讀音邊界不完整')
    ipa = value[:i].rstrip()
    definition = value[i:].lstrip(' \t\u3000，,：:。')
    return ipa, definition


def split_inline(value, allow_placeholder=False):
    position = start(value)
    if position is None:
        raise ValueError('未找到詞形後的讀音')
    while position and value[position-1] in CORNERS:
        position -= 1
    # ∅ and ◌ are unambiguous onset signs; do not steal a written 零 or 〇
    # from the headword (e.g. 零liŋ33). Numeral zero is handled in IPA fields.
    before = position
    while before and (value[before-1].isspace() or value[before-1] in VARIATION_SELECTORS):
        before -= 1
    if before and value[before-1] in '∅◌':
        position = before-1
        while position and value[position-1] in set('∅◌') | VARIATION_SELECTORS:
            position -= 1
        while position and value[position-1] in CORNERS:
            position -= 1
    head = value[:position].strip(' \t\u3000：:')
    if head.endswith(tuple(BRACKETS)):
        head = head[:-1].rstrip()
        position -= 1
    if not HAN.search(head):
        raise ValueError('讀音之前缺少詞形')
    ipa, note = reading(value[position:], allow_placeholder)
    return head, ipa, note


def syllable_count(ipa):
    """Return a conservative count only for clearly tone-delimited readings."""
    value = ipa.strip('[] ')
    if any(c in value for c in '/，,(){}—'):
        return None
    groups = re.findall(r'[^0-9⁰¹²³⁴⁵⁶⁷⁸⁹\s]+[0-9⁰¹²³⁴⁵⁶⁷⁸⁹]+(?:[-⁻‐‑–][0-9⁰¹²³⁴⁵⁶⁷⁸⁹]+)*', value)
    if not groups or re.sub(r'\s+', '', ''.join(groups)) != re.sub(r'\s+', '', value):
        return None
    return len(groups)
