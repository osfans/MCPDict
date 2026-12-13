"""Jyutping -> broad Guangzhou IPA; retain the original spelling separately.

References: https://jyutping.org/cmn/jyutping/
https://humanum.arts.cuhk.edu.hk/Lexis/lexi-mf/finals.php
https://humanum.arts.cuhk.edu.hk/Lexis/lexi-mf/tones.php

Use conventional ɪ/ʊ for -ing/-ik/-ung/-uk and 13 for Guangzhou tone 5.
Tone 1 is transcribed as high level 55; Jyutping cannot recover 55 vs 53.
Checked 1/3/6 are 5/3/2. This is a stated broad mapping, not measured audio.
"""
import re

ONSETS = {'b':'p','p':'pʰ','m':'m','f':'f','d':'t','t':'tʰ','n':'n','l':'l',
          'g':'k','k':'kʰ','ng':'ŋ','h':'h','gw':'kʷ','kw':'kʷʰ','w':'w',
          'z':'ts','c':'tsʰ','s':'s','j':'j','':''}
FINALS = {
    'aa':'aː','aai':'aːi','aau':'aːu','aam':'aːm','aan':'aːn','aang':'aːŋ',
    'aap':'aːp̚','aat':'aːt̚','aak':'aːk̚',
    'a':'ɐ','ai':'ɐi','au':'ɐu','am':'ɐm','an':'ɐn','ang':'ɐŋ',
    'ap':'ɐp̚','at':'ɐt̚','ak':'ɐk̚',
    'e':'ɛː','ei':'ei','eu':'ɛːu','em':'ɛːm','en':'en','eng':'ɛːŋ',
    'ep':'ɛːp̚','et':'ɛːt̚','ek':'ɛːk̚',
    'i':'iː','iu':'iːu','im':'iːm','in':'iːn','ing':'ɪŋ','ip':'iːp̚','it':'iːt̚','ik':'ɪk̚',
    'o':'ɔː','oi':'ɔːi','ou':'ou','on':'ɔːn','ong':'ɔːŋ','ot':'ɔːt̚','ok':'ɔːk̚',
    'u':'uː','ui':'uːi','um':'ʊm','un':'uːn','ung':'ʊŋ','up':'ʊp̚','ut':'uːt̚','uk':'ʊk̚',
    'oe':'œː','oeng':'œːŋ','oek':'œːk̚','oet':'œːt̚',
    'eoi':'ɵy','eon':'ɵn','eot':'ɵt̚','yu':'yː','yun':'yːn','yut':'yːt̚',
    'm':'m̩','ng':'ŋ̩',
}
TONES = {'1':'55','2':'35','3':'33','4':'21','5':'13','6':'22'}
CHECKED_TONES = {'1':'5','3':'3','6':'2'}
SUPERSCRIPT = str.maketrans('0123456789','⁰¹²³⁴⁵⁶⁷⁸⁹')
TOKEN = re.compile(r'(?P<syllable>[a-z]+)(?P<tones>\d+(?:-\d+)*)|(?P<variant>-?\d+)|(?P<punct>[\s\[\]()/,，、（）.])',re.I)


def _tone(number, checked):
    if number not in TONES:
        raise ValueError(f'調號「{number}」不明確或不屬於粵拼六調')
    return (CHECKED_TONES.get(number,TONES[number]) if checked else TONES[number]).translate(SUPERSCRIPT)


def _syllable(spelling):
    if spelling in ('m','ng'):
        return FINALS[spelling],False
    for onset in sorted(ONSETS,key=len,reverse=True):
        if spelling.startswith(onset) and spelling[len(onset):] in FINALS:
            final = spelling[len(onset):]
            if final not in ('m','ng'):
                return ONSETS[onset]+FINALS[final],final.endswith(('p','t','k'))
    raise ValueError(f'聲韻拼寫「{spelling}」不在已核對的粵拼對照表')


def to_ipa(value):
    """Convert the whole field, including tone changes and bracketed variants.

    Raise on any unconverted fragment; never label a mixed Latin/IPA field as IPA.
    """
    result=[]
    position=0
    previous_checked=None
    depth=0
    while position < len(value):
        match=TOKEN.match(value,position)
        if not match:
            raise ValueError(f'「{value[position:position+16]}」缺調號或含未識別內容')
        if match['syllable']:
            body,previous_checked=_syllable(match['syllable'].lower())
            tones='-'.join(_tone(t,previous_checked) for t in match['tones'].split('-'))
            result.append(body+tones)
        elif match['variant']:
            if previous_checked is None or depth < 1:
                raise ValueError('獨立或粘連調號的所屬音節不明確')
            number=match['variant']
            result.append(('-' if number.startswith('-') else '')+_tone(number.lstrip('-'),previous_checked))
        else:
            char=match['punct']
            if char in '（([':depth+=1
            elif char in '）)]':
                depth-=1
                if depth<0:raise ValueError('異讀括號不配對')
            result.append(char)
        position=match.end()
    if depth or previous_checked is None:
        raise ValueError('粵拼讀音不完整')
    return ''.join(result)
