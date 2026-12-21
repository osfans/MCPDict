#!/usr/bin/env python3

from tables._表 import 表 as _表
from tables._表 import HZ_STR, PATH, TARGET
import os
import re

class 表(_表):
	sets = set()
	詞表 = list()

	def py2yb(自, s):
		s = re.sub("^(.*)-([a-z].*)$", "\\2", s)
		s = re.sub("-.*$", "", s)
		s = s.replace("ae","ɛ").replace("o","ɔ").replace("ei","ɛi").replace("ui","uɛi").replace("ii","iɪ")
		s = s.replace("eu", "ɤɯ").replace("e", "ə").replace("v", "uᵝ")
		s = re.sub("u(h?\\d)$", "ʊ\\1", s)
		s = re.sub("z(\\d)$", "ɿ\\1", s)
		s = re.sub("^([^aeɛiouy]?)i(\\d)$", "\\1iᶽ\\2", s)
		s = re.sub("y(\\d)$", "yᶽ\\1", s)
		s = s.replace("p", "pʰ").replace("t", "tʰ").replace("k", "kʰ")
		s = s.replace("b", "p").replace("d", "t").replace("ng", "ŋ").replace("g", "k")
		s = s.replace("z", "ts").replace("c", "tsʰ").replace("s", "s")
		s = s.replace("j", "tɕ").replace("q", "tɕʰ").replace("x", "ɕ").replace("h7", "ʔ7").replace("h", "x")
		s = s.replace("ɛʔ", "æʔ").replace("iʔ", "iɪʔ")
		s = s.replace("an", "aŋ").replace("ɔn", "oŋ").replace("in", "iɪ̃").replace("iən", "in").replace("ɛn", "ɛ̃").replace("iun", "yõ").replace("un", "õ")
		return s.strip()

	def cbpy2yb(自, s):
		s = re.sub("^(.*)-([a-z].*)$", "\\2", s)
		s = re.sub("(\\d)-(\\d)$", "\\2", s)
		s = s.replace("ae","ɛ").replace("o","ɔ").replace("ei","ɛi").replace("ui","uɛi").replace("ii","iɪ")
		s = s.replace("eu", "ɤɯ").replace("e", "ə").replace("v", "uᵝ")
		s = re.sub("u(h?\\d)$", "ʊ\\1", s)
		s = re.sub("z(\\d)$", "ɿ\\1", s)
		s = re.sub("^([^aeɛiouy]?)i(\\d)$", "\\1iᶽ\\2", s)
		s = re.sub("y(\\d)$", "yᶽ\\1", s)
		s = s.replace("p", "pʰ").replace("t", "tʰ").replace("k", "kʰ")
		s = s.replace("b", "p").replace("d", "t").replace("ng", "ŋ").replace("g", "k")
		s = s.replace("z", "ts").replace("c", "tsʰ").replace("s", "s")
		s = s.replace("j", "tɕ").replace("q", "tɕʰ").replace("x", "ɕ").replace("h7", "ʔ7").replace("h", "x")
		s = s.replace("ɛʔ", "æʔ").replace("iʔ", "iɪʔ")
		s = s.replace("an", "aŋ").replace("ɔn", "oŋ").replace("in", "iɪ̃").replace("iən", "in").replace("ɛn", "ɛ̃").replace("iun", "yõ").replace("un", "õ")
		return s.strip()

	def 讀(自, 更新=False):
		自.sets.clear()
		自.詞表 = [f"#詞語\t音標\t解釋\t拼音\n"]
		super().讀(更新)

	def 寫(自, d):
		super().寫(d)
		tpath = os.path.join(PATH, TARGET, "詞表", f"{自.簡稱}.tsv")
		if not os.path.exists(os.path.dirname(tpath)):
			os.makedirs(os.path.dirname(tpath))
		t = open(tpath, "w", encoding="U8", newline="\n")
		t.writelines(自.詞表)
		t.close()

	def 析(自, 列):
		if len(列) < 2: return
		cy,pys= 列[:2]
		cy2 = re.sub('[0-9=+\\?\\!*-]', '', cy)
		pys = pys.split(" ")
		js = 列[2] if len(列) > 2 else ''
		if js:
			if len(cy2) == 1:
				zs = js
			else:
				zs = f"【{cy2}】{js}"
			自.詞表.append(f"{cy}\t{' '.join(map(自.cbpy2yb, pys))}\t{js}\t{' '.join(pys)}\n")
		elif len(cy2) > 1:
			zs = cy2
		else:
			zs = ''
		l = list()
		cy = cy.replace(",", "")
		for i,z in enumerate(re.findall('.[0-9=+\\?\\!*-]?', cy)):
			yb = 自.py2yb(pys[i])
			if z[0] + yb in 自.sets and "!" not in z:
				continue
			自.sets.add(z[0] + yb)
			mark = ""
			if len(z) > 1 and z[1] in "+-=":
				mark = z[1]
			l.append((z[0], yb + mark, zs))
			if len(z) > 1 and z[1] == "!":
				l.append(("□", yb, zs))
		return l
