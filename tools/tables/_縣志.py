#!/usr/bin/env python3

import re
from collections import defaultdict
from tables._表 import 表 as _表, YDS, HZ_STR
from tables.__init__ import 有字, 爲字, 上標

class 表(_表):
	註序 = True
	聲 = ""
	韻 = ""
	韻組 = list()
	韻乙 = ""

	def normMD(自, 行):
		if 行.startswith(">"): return ""
		if 行.startswith("[^"): return ""
		if 行.startswith("- "): 行 = 行[2:]
		行 = re.sub(r"`(.*?)`", r"{\1}", 行)
		行 = re.sub(r"\[\^\d+\]", "", 行)
		return 行

	@staticmethod
	def 官話音(m):
		r = ""
		for i,j in re.findall("(.)(\\d?[-=?]?｛.*?｝)?", m.group(1).strip()):
			if "｛" in j: j = j.replace("｛","｛(官話音)", 1)
			else: j += "｛官話音｝"
			r += i + j
		return r

	@staticmethod
	def 連讀(m):
		r = ""
		for i,j in re.findall("(.)(\\d?[-=?]?｛.*?｝)?", m.group(1).strip()):
			if "｛" in j: j = j.replace("｛","｛(連讀音)", 1)
			else: j += "{連讀音}"
			r += i + j
		return r

	@staticmethod
	def 連讀12(m):
		r = ""
		mark = m.group(1)
		tag = "連讀音" + ("Ⅰ" if mark == "|" else "Ⅱ")
		for i,j in re.findall("(.)(\\d?[-=?]?｛.*?｝)?", m.group(2).strip()):
			if "｛" in j: j = j.replace("｛",f"｛({tag})", 1)
			else: j += f"｛{tag}｝"
			r += i + j
		return r

	def 統(自, 行):
		行 = _表.統(自, 行)
		名 = 自.簡稱
		if 自.文件名.endswith(".md"):
			行 = 自.normMD(行)
		if 名 in ("黃梅小池","光山南郊", "信陽東雙河"):
			行 = 自.normM(行)
		elif 名 in ("麻江隆昌",):
			行 = re.sub(rf"([{HZ_STR}])({{.*?}})?", "[·]\\1\\2", 行)
			行 = re.sub(rf"(\[·\])([{HZ_STR}])({{.*?[^,](\d+)}})", "[\\4]\\2\\3", 行)
			行 = re.sub(r"([,\{])[阴阳平上去]+\d+", "\\1", 行).replace(",}", "}").replace("{}", "")
		elif 名 in ("新縣",):
			行 = re.sub(r"(\d+)", "[\\1]", 行)
		elif 名 in ("奉化",):
			行 = re.sub(r"(\d+)(?![:\d])", "[\\1]", 行)
		elif 名 in ("美斯樂果敢話", "美斯樂瀾滄話", "美斯樂騰衝話", "北京", "德安", "興國", "興國茶園", "永新", "安遠", "廉州", "賀州鋪門", "賀州靈鳳", "賀州擔石", "梧州倒水", "柳城古砦", "融安", "孝昌小河", "永福桃城", "瑞金", "上杭藍溪", "平樂船上話", "富川秀水", "松江", "果敢"):
			行 = re.sub(r"([⁰¹²³⁴⁵⁶⁷⁸⁹]+)", lambda x:"".join([str(上標.index(i)) for i in x.group(1)]), 行)
			行 = re.sub(r"\{(\d+)\}", "\\1", 行)
			行 = re.sub(r"(\d+[ab]?)", "[\\1]", 行, 1)
			if "[" not in 行: 行 = ""
		elif 名 in ("東海", "清流林畲", "崞縣"):
			if "[" not in 行: return ""
		elif 名 in ("定襄",):
			行 = 行.replace("’", "ʰ")
		elif 名 in ("羅山","贛縣安平"):
			行 = re.sub(r"[:] ?\[", "	[", 行)
		elif 名 in ("介休張蘭",):
			行 = re.sub(r"\[(\d)\]\)","\\1)",行)
		elif 名 in ("江山廿八都",):
			行 = re.sub("([&@])(?!{)","{\\1}",行)
			行 = 行.replace("&{","{&").replace("@{","{@")
		elif 名 in ("樅陽雨壇","潛山","青陽客籍話"):
			行 = 行.replace("*", "□")
		elif 名 in ("蒼梧木雙",):
			行 = re.sub(r"\[([^\d])\]", "\\1", 行)
			行 = re.sub(r"\(([^\d])\)([^}])", "\\1\\2", 行)
		elif 名 in ("銅鼓官倉","朝邑兩宜","連州沙坊"): #異體字
			行 = re.sub(r"(.)\((.)\)(\{.*?\})", "\\1\\3\\2\\3", 行)
		elif 名 in ("南雄珠璣巷",):
			行 = re.sub(r"(\d+)", "[\\1]", 行, count=1)
			if not 行.startswith("#") and "[" not in 行: 行 = ""
		elif 名 in ("樅陽陳瑶湖",):
			行 = 行.replace("*", "□")
			行 = 自.normS(行)
			行 = re.sub("[가-힣]+[, ]*", "", 行).lstrip()
			if 行.startswith("#"):
				行 = re.sub('^(#[^ ]*) .*?	', '\\1', 行)
			elif "[" in 行:
				行 = re.sub(r'(.*?)[/ ].*?	(\[.+)$', '\\1	\\2', 行)
			else:
				行 = ""
		elif 名 in ("臨高",):
			if 行.startswith("#"): return "#"
			行 = 行.strip()
			行 = re.sub(r"<(.*?)>","\\1{讀書音聲調}",行)
			行 = re.sub(r"\[(.*?)\]","\\1{特殊音}",行)
			行 = re.sub(r"(.)\*","\\1{海口話影響}",行)
			行 = re.sub(r"( [1-5])", " [\\1]", 行)
			行 = re.sub(r"([ptk]) ", "\\1 [5]", 行)
			行 = re.sub(r"^(.*?)\[", "\\1	[", 行)
			行 = 行.replace(" ", "")
		elif 名 in ("瀘溪李家田"):
			行 = re.sub(r"(\[1\])([^\[‖\]]*?)(‖)", "\\1\\2[1x]",行)
			行 = re.sub(r"(\[2\])([^\[‖\]]*?)(‖)", "\\1\\2[5x]",行)
			行 = re.sub(r"(\[3\])([^\[‖\]]*?)(‖)", "\\1\\2[6x]",行)
			行 = re.sub(r"(\[5\])([^\[‖\]]*?)(‖)", "\\1\\2[2x]",行)
			行 = re.sub(r"(\[7\])([^\[‖\]]*?)(‖)", "\\1\\2[3x]",行)
		elif 名 in ("贛州",):
			行 = 行.replace("&{", "{&").replace("&", "(連讀調)").replace("${", "{$").replace("$", "(單字調)").replace("{", "(").replace("}", ")")
		elif 名 in ("成都和平",):
			行 = 自.normG(行)
			行 =  re.sub(r"‖([^\[\]‖]+)", 自.官話音, 行)
		elif 名 in ("韓城王河","浦城觀前","泰順莒江","龍游靈上","南平洋頭", "蓮花坊樓","延安老户話","慶元江根","閩清坂東", "閩清塔莊", "泰順三魁", "蒼南炎亭", "玉山", "常山", "慶元", "廣豐", "江山","景寧鄭坑","南平峽陽", "建陽社州", "崇安五夫", "安吉郎村", "平陽溪南", "縉雲廷坑", "開化龍門", "常山西源", "象山爵溪", "當塗大邢", "開化華埠", "金華珊瑚", "大田廣平", "峽江水邊", "慈谿觀海衛"):
			行 = re.sub(" ?‖ ?", "‖", 行)
			行 = re.sub(r"(‖)(\[\d+\])", "\\2‖",行)
			行 = re.sub(r"\[(\D.*?)\]", "［\\1］",行)
			行 = 自.normG(行)
			行 =  re.sub(r"‖([^\[\]‖]+)", 自.連讀, 行)
			行 = re.sub("｛(.*?)｝", "{\\1}",行)
			行 = re.sub("［(.*?)］", "[\\1]",行)
		elif 名 in ("福鼎白琳","福清","福安穆陽", "屏南","古田大橋","古田杉洋", "霞浦長春", "柘榮富溪", "壽寧斜灘"):
			行 = re.sub(r"([\|‖])(\[\d+\])", "\\2\\1",行)
			行 = re.sub(r"\[(\D.*?)\]", "［\\1］",行)
			行 = 自.normG(行)
			行 =  re.sub(r"([\|‖])([^\[\]\|‖]+)", 自.連讀12, 行)
			行 = re.sub("｛(.*?)｝", "{\\1}",行)
			行 = re.sub("［(.*?)］", "[\\1]",行)
		elif 名 in ("建德"):
			行 = re.sub(r"\t2\d.*$", "", 行)
		elif 名 in ("屯溪船上話"):
			行 = re.sub(r"连读.*$", "", 行)
		elif 名 in ("潼關太要",):
			if 行.startswith("["): 行 = ""
		elif 名 in ("昆明", "建水",):
			if 行.startswith("\t"): 行 = ""
		elif 名 in ("丹鳳","嘉定中","嘉定西","嘉定城","嘉定華亭","寶山羅店","南皮","海門","長治", "鄱陽","萊西前張管寨", "紹興"):
			if 行.startswith("#"): 行 = "#"
		elif 名 in ("新祁陽白水",):
			if 行.startswith("#"): 行 = "#"
			行 = 行.replace("[213]", "[214]").replace("[224]", "[214]").replace("[232]", "[22]").replace("[442]", "[44]")
		elif 名 in ("商洛",):
			if 行.startswith("#"): 行 = "#"
			行 = re.sub(r"\[([^\d]+)\]", "\\1", 行)
		elif 名 in ("永定", "連城四堡", "上杭古田"):
			行 = 行.replace("*", "@")
		elif 名 in ("通道菁蕪洲",):
			行 = re.sub("([&])(?!{)","{西官借詞}",行).replace("&{","{(西官借詞)")
		elif 名 in ("道縣梅花",):
			#!西官陰平藉詞@西官陽平藉詞$西官上聲藉詞%西官去聲藉詞
			行 = re.sub("(!)(?!{)","{西官陰平借詞}",行)
			行 = 行.replace("!{","{(西官陰平借詞)")
			行 = re.sub("(@)(?!{)","{西官陽平借詞}",行)
			行 = 行.replace("@{","{(西官陽平借詞)")
			行 = re.sub(r"(\$)(?!{)","{西官上聲借詞}",行)
			行 = 行.replace("${","{(西官上聲借詞)")
			行 = re.sub("(%)(?!{)","{西官去聲借詞}",行)
			行 = 行.replace("%{","{(西官去聲借詞)")
		elif 名 in ("連城文保", "長汀"):
			if 行.startswith("#"): return 行
			行 = 行.replace("*(", "□(")
			行 = 自.normS(行)
			行 = re.sub(r"\*(.)", "\\1?", 行)
			行 = re.sub(r"\[(.)(.*?)\]", "\\1*\\2", 行)
			行 = 自.增加調類(行)
		elif 名 in ("通州鄉音字匯",):
			if 行.startswith("#"): return
			行 = 自.增加調類(行)
		elif 名 in ("義烏佛堂",):
			if 行.startswith("声母"): return
			行 = 行.replace("\t", "", 1)
			行 = 自.增加調類(行).replace("[0]", "[10]").replace("[9]", "[0]").replace("[10]", "[9]")
		elif 名 in ("井陘",):
			if 行.startswith("韵母"): return
			列 = 行.split("\t", 2)
			if 列[1] == "ø": 列[1] = ""
			行 = f"{列[1]}{列[0]}\t{列[2]}"
			行 = 自.增加調類(行)
		elif 名 in ("虔南大吉山",):
			行 = re.sub(r"(\[)(.*?)(\d+\])", "\\1\\3", 行)
			行 = 行.replace("<","{").replace(">","}")
		elif 名 in ("慈利",):
			行 = 行.replace("/", "")
		elif 名 in ("蕭山南陽",):
			行 = 行.replace("//", "")
		elif 名 in ("博白","梧州","東莞塘角",):
			if 行.startswith("#"): return
			行 = re.sub(r"\[(.*?)(\d+[ab]?)\]", "\n\\1[\\2]", 行)
		elif 名 in ("1795建甌",):
			列 = 行.split("\t")
			if not hasattr(自, "建甌聲") or len(自.建甌聲) == 0:
				自.建甌聲 = 列
				return
			行 = ""
			if 列[0].startswith("#"):
				行 += 列[0] + "\n"
			調 = 列[1]
			for i in range(2, len(列)):
				if 列[i].strip() == "": continue
				行 += f"{自.建甌聲[i]}[{調}]{列[i]}\n"
		elif 名 in ("宜春",):
			列 = 行.split("\t")
			if 列[0] == "韵尾":
				自.宜春聲 = 列[3:]
				return
			韻 = 列[2].replace("零", "")
			行 = "#" + 韻 + "\n"
			for i, cell  in enumerate(列[3:]):
				if cell == "": continue
				if "【" not in cell: cell += "【5】"
				for 字組, sd in re.findall(r"(.*?)【(.*?)】", cell):
					yb = 自.宜春聲[i] + f"[{sd}]"
					yb = yb.strip("零")
					行 += f"{yb}{字組}\n"
		elif 名 in ("蘇州西山",):
			列 = 行.split("\t")
			if not hasattr(自, "蘇州西山韻") or len(自.蘇州西山韻) == 0:
				自.蘇州西山韻 = 列
				return
			行 = ""
			for i in range(1, len(列)):
				if 列[i].strip() == "": continue
				聲韻 = 列[0] + 自.蘇州西山韻[i].strip("0")
				行 += f"{聲韻}{列[i]}\n"
		elif 名 in ("澳門","新澳門"):
			列 = 行.split("\t")
			if not hasattr(自, "澳門韻") or len(自.澳門韻) == 0:
				自.澳門韻 = list()
				for i, v in enumerate(列):
					if i == 0:
						自.澳門韻.append("")
					elif v.isdigit():
						自.澳門韻.append(列[i + 1])
					elif v == "" and len(列) > i + 2 and 列[i + 1].isdigit():
						自.澳門韻.append(列[i + 2])
					elif v:
						自.澳門韻.append(v)
					else:
						自.澳門韻.append(自.澳門韻[-1])
				return
			if not hasattr(自, "澳門調") or len(自.澳門調) == 0:
				聲調典 = {v[3]:k for k,v in eval(自.info["聲調"]).items()}
				聲調典["上聲"] = "3"
				自.澳門調 = [聲調典.get(調, "") for 調 in 列]
				return
			行 = ""
			for i in range(1, len(列)):
				if 列[i].strip() == "": continue
				調 = 自.澳門調[i]
				if 調 == "": continue
				韻 = 自.澳門韻[i]
				字組 = 列[i].replace("/", "")
				聲韻 = 列[0] + 韻
				行 += f"{聲韻}[{調}]{字組}\n"
		elif 名 in ("東干甘肅話",):
			自.爲音 = False
			if 行.startswith("#"):
				韻組 = 行.rstrip().replace("#", "").split("\t")
				if len(韻組) != 2: return
				韻, 韻乙 = 韻組
				自.韻乙 = 韻乙
				return f"#{韻}"
			聲, 聲乙, 字組 = 行.split("\t", 2)
			聲 = f"{聲乙}{自.韻乙}/{聲}".replace("Ø", "")
			return f"{聲}\t{字組}"
		elif 名 in ("敦煌", "洛陽"):
			行 = 行.rstrip("12345 \t\n")
			行 = re.sub(r"\[([^\d].*?)\]", "(\\1)", 行)
			行 = 自.normS(行)
		elif 名 in ("博羅",):
			if "[" not in 行 and not 行.startswith("#"): 行 = ""
		elif 名 in ("金壇",):
			if 行.strip().endswith("韻"): 行 = ""
		elif 名 in ("成都", "響水", "隆林隆或", "吳江蘆墟", "吳江同里", "朔州"):
			行 = 行.strip()
			if 行.startswith("["):
				行 = 自.聲 + 行
			elif "[" in 行:
				自.聲 = 行.split("[")[0]
		elif 名 in ("臨海",):
			if 行.startswith("#"):
				return 行
			if "[" not in 行:
				自.聲 = 行.strip()
				return
			行 = 自.聲 + 行
		elif 名 in ("威海",):
			行 = 行.replace("/", "", 2)
		elif 名 in ("蒼南金鄉","樂清大荆"):
			行 = 行.strip()
			if 行.startswith("#"):
				自.聲 = ""
				自.調 = ""
				return 行
			if not 行:
				return
			首字 = 行[0]
			if 首字.isdigit():
				自.調 = 首字
			elif 爲字(首字):
				行 = 自.調 + 行
			else:
				自.聲 = 行
				return
			行 = re.sub(r"^(\d+)", "[\\1]", 行).strip()
			if 行.startswith("["):
				行 = 自.聲 + 行
			else:
				自.聲 = 行.split("[")[0]
		elif 名 in ("烏魯木齊","西寧","蒙山新圩","青島","天台東鄉","景寧東坑",):
			行 = re.sub(r"(\d+)", "[\\1]", 行, count=1).strip()
			if 行.startswith("["):
				行 = 自.聲 + 行
			else:
				自.聲 = 行.split("[")[0]
		elif 名 in ("天台城關"):
			行 = re.sub(r"(\d)", "[\\1]", 行)
			行 = re.sub(r"^(.*?)(\[)", "\\1	\\2", 行)
			行 = 自.normS(行)
			if "[" not in 行: 行 = ""
		elif 名 in ("高郵"):
			行 = 行.replace("-", "(新派錯音)")
		elif 名 in ("南京"):
			行 = re.sub(r"([，。])(\()", "\\2\\1", 行)
			行 = 行.replace(",", "(又)").replace("。", "(新)").replace(")(", " ")
			行 = 自.normS(行)
			行 = re.sub(r"(\{[^{}]+?)\(又\)([^{}]*?\})", "\\1，\\2", 行)
			行 = re.sub(r"(\{[^{}]+?)\(新\)([^{}]*?\})", "\\1。\\2", 行)
		elif 名 in ("句容", "蘭谿諸葛", "蒼南蒲門"):
			if re.match(".*[⓪①-⑨ⓐⓑ]+", 行):
				for i in range(0,10):
					sda = "⓪" if i == 0 else chr(ord('①') + (i - 1))
					sdb = f"[{i}]"
					行 = 行.replace(sda, sdb)
			行 = 行.replace("]ⓐ", "a]").replace("]ⓑ", "b]")
		elif 名 in ("休寧",):
			行 = 行.replace("[3ˀ]", "[3]")
		elif 名 in ("泗水",):
			行 = re.sub("‖(.)", "\\1{(连读音)}", 行).replace("}{", "")
		elif 名 in ("光澤寨裏",):
			行 = 行.replace("‖", "")
		elif 名 in ("1935醴陵",):
			列 = 行.split("\t", 1)
			列[1] = 列[1].replace("/", "")
			行 = "\t".join(列)
		elif 名 in ("南海沙頭"):
			行 = re.sub(r"^(\d+)(\()", "\\1□\\2", 行)
			行 = re.sub(r"^(\d+)", "[\\1]", 行)
		elif 名 in ("筠連","自貢仲權"):
			列 = 行.split("\t")
			if not 行.strip(): return
			if 列[0] == "" and 列[1].startswith("阴平"):
				return
			elif 列[0] == "":
				行 = "#" + 列[1]
			elif "".join(列[1:]).strip() == "":
				行 = ""
			else:
				行 = 自.增加調類(行)
		elif 名 in ("大埔百候","霞浦"):
			if 行.startswith("#"):
				return 行.split("\t")[0]
			行 = 自.增加調類(行)
		elif 名 in ("衡山望峰",):
			列 = 行.split("\t")
			if 有字(列[0]):
				if len(列) == 2:
					行 = "#" + 列[1]
				else:
					return
			else:
				行 = 自.增加調類(行)
		elif 名 in ("自貢","漢源","達州","峨眉"):
			if not 行.startswith("#"):
				行 = 行.replace("\\n", "")
				列 = 行.split("\t")
				if not 列[0] or 有字(列[0]): return
				行 = 自.增加調類(行)
		elif 名 in ("江永夏層舖", "江永回龍圩", "江永粗石江", "江永蘭溪", "江永允山"):
			if not 行.startswith("#"):
				列 = 行.split("\t")
				if 有字(列[0]): return
				行 = 自.增加調類(行)
				行 = 行.replace("（", "(").replace("）", ")").replace("(", "{").replace(")", "}").replace("{{", "{").replace("}}", "}")
		elif 名 in ("岳陽張谷英",):
			列 = 行.split("\t")
			if 列[0] == "音节":
				列 = 行.rstrip().split("\t")
				if len(列) == 2:
					return 列[1]
				return
			行 = 自.增加調類(行)
		elif 名 in ("柳州",):
			if 行.startswith("#"): return 行
			if 行.startswith("调"): return ""
			if 行.count("\t") == 1:
				行 = 行.replace("\t", "\t[7]")
			else:
				行 = 自.增加調類(行).replace("\\n", "")
		elif 名 in ("荆州沙市",):
			if 行.startswith("声调"): return ""
			行 = 自.增加調類(行)
		elif 名 in ("彌渡","彌渡德苴"):
			if 行.startswith("声调\\n声母"): return ""
			行 = 自.增加調類(行).replace("\\n", "")
		elif 名 in ("蒙自","大理", "桂林"):
			if 行.startswith("调\\n声"): return ""
			行 = 自.增加調類(行).replace("\\n", "")
		elif 名 in ("義烏",):
			if 行.startswith("#"): return 行
			行 = 自.增加調類(行)
		elif 名 in ("義烏福田",):
			行 = 行.replace("〔?〕", "?").replace("(均为文读音)", "")
			if "[" in 行:
				行 = 行.replace("(又音)", "+").replace("(白)", "-").replace("(文)", "=").replace("(", "{").replace(")", "}")
				行 = re.sub("(\\{.*?\\})([-=+])", "\\2\\1", 行)
			else: 行 = re.sub("\\(.*?\\)$", "", 行.rstrip("-="))
		elif 名 in ("石首",):
			行 = 自.增加調類(行)
		elif 名 in ("上海南市",):
			行 = re.sub(r"　(\d)", "[\\1]", 行)
			行 = 自.normG(行, rep="(\\1)")
		elif 名 in ("臨清",):
			行 = 行.replace("[轻]", "[0a]").replace("[次]", "[0b]").replace("/", "")
		elif 名 in ("獲鹿",):
			行 = 行.replace("[轻]", "[0]")
		elif 名 in ("藁城",):
			if 行.startswith("字韵声	阴"): return ""
			if 行.startswith("字韵声	"): return 行.split("\t")[1]
			行 = 自.增加調類(行)
		elif 名 in ("珠海造貝",):
			if "{" not in 行: return
			行 = re.sub(r"\{(\d+) *\}", r"[\1]", 行)
		elif 名 in ("衡東大浦","伊川"):
			if 行.lstrip().startswith("阴平"): return
			行 = 行.strip()
			行 = 自.增加調類(行)
		elif 名 in ("林州",):
			if 行.lstrip().startswith("阴平"): return
			行 = 自.增加調類(行)
		elif 名 in ("南通",):
			行 = 自.增加調類(行)
			行 = 行.replace("【", "{").replace("】", "}")
		elif 名 in ("吳川梅菉",):
			行 = re.sub(r"\((.*?)\)", r"/\1", 行)
		elif 名 in ("三門頭岙",):
			行 = re.sub(" +?\\{.+?\\}", "", 行)
			行 = re.sub(" +?\\{", "{", 行)
			行 = re.sub(" +?\\}", "}", 行)
			行 = 行.replace(" 0", " ⓪")
			行 = re.sub("([-=]\\d)[-=]", "\\1", 行).replace("\u1ab6", "")
			行 = re.sub("(\\d)(\\{)", "\\2\\1", 行)
			行 = re.sub("([a-zØ`]) +([^⓪①②③④⑤ ])", "\\1    ④\\2", 行)
			行 = 行.replace("u=i=", "ui")
			行 = 行.replace("`", "ʔ").replace("ng", "ŋ").replace("zh", "ʑ").replace("c", "ʨ").replace("j", "ʥ").replace("ts", "ʦ").replace("dz", "ʣ").replace("sh", "ɕ").replace("gh", "ɦ")
			行 = 行.replace("ae", "ɛ").replace("ao", "ɔ").replace("yu", "ʮ").replace("y","ɿ").replace("iui", "y").replace("iu", "y").replace("eu", "ɤɯ").replace("oe", "ø").replace("ou", "ʊ").replace("en", "əŋ").replace("ueh", "uəʔ")
			行 = re.sub("([aəɔoiy])n", "\\1ŋ", 行)
			行 = re.sub("i([oøɔ])", "y\\1", 行)
			行 = re.sub("h$", "ʔ", 行)
			if 自.韻.startswith("ʔ") or (行 and 行[0] in "fhkpstʦʨɕʔØ"):
				行 = 行.replace("⓪", "[0a]").replace("①", "[1]").replace("②", "[3]").replace("③", "[5]").replace("④", "[7]").replace("⑤", "[9a]")
			else:
				行 = 行.replace("⓪", "[0b]").replace("①", "[2]").replace("②", "[4]").replace("③", "[6]").replace("④", "[8]").replace("⑤", "[9b]")
		elif 名 in ("如皋"):
			行 = 行.replace("\\n", "")
		elif 名 in ("南通唐閘","如皋白蒲","南通小海","南通新開","興化戴南","啟東", "廣陵", "新南京", "如東兵房"):
			if 行.startswith("\t"):
				return
			行 = 自.增加調類(行)
			行 = 自.normS(行.replace(")(", "："))
		elif 名 in ("鷹潭",):
			if 行.startswith("#"): return "#"
			行 = re.sub("(\\d)", "[\\1]", 行).replace("　", "")
		elif 名 in ("靖江東興",):
			行 = re.sub("(\\d)", "[\\1]", 行)
			行 = 自.normS(行)
		elif 名 in ("稷山太陽","陽泉",):
			列 = 行.split("\t")
			if 列[0]: 自.韻 = 列[0]
			行 = "\t".join(列[1:]).replace("[", 自.韻 + "[", 1)
		elif 名 in ("榮成崖頭",):
			if "[" not in 行 and not 行.startswith("#"): 自.韻 = 行
		elif 名 in ("固始","1888安慶官話"):
			列 = 行.split("\t")
			if 列[0]: 自.韻 = 列[0]
			列[1] += 自.韻
			行 = "\t".join(列[1:])
		elif 名 in ("溧水",):
			if 行.startswith("\t"):
				return
			行 = "\t".join(行.split("\t")[1:])
			行 = 自.增加調類(行)
			行 = 自.normS(行.replace(")(", "："))
		elif 名 in ("台山海宴",):
			if 行.startswith("\t"): return
			if "\t" not in 行.strip():
				return 行
			行 = 自.增加調類(行)
		elif 名 in ("葛洲壩",):
			if 行.startswith("["): return
			行 = 自.增加調類(行)
		elif 名 in ("仙遊蓋尾",):
			if "[" not in 行:
				行 = 行.replace("-", "").strip()
		elif 名 in ("臨江",):
			if "[" in 行:
				列 = 行.split("\t")
				行 = 列[0] + 列[2] + 列[1]
		elif 名 in ("越劇",):
			行 = re.sub(" +", "[0]", 行)
		elif 名 in ("安澤英寨",):
			if 行:
				列 = 行.split("\t")
				if len(列) <= 1:
					return
				起 = 列[0]
				if 有字(起):
					if 起 == "韵调声" and len(列) == 2:
						行 = 列[1]
						自.韻乙 = ""
					elif 起 == "韵声":
						自.韻甲, 自.韻乙 = 列[1:]
						return
					else:
						return
				else:
					if 自.韻乙:
						行 = 自.韻甲
						行 += "\n" + 列[0] + "\t" + "[7]" + 列[1]
						if len(列) == 3:
							行 += "\n" + 自.韻乙
							行 += "\n" + 列[0] + "\t" + "[7]" + 列[2]
					else:
						行 = 自.增加調類(行)
					行 = 行.replace("（", "(").replace("）", ")").replace("(", "{").replace(")", "}").replace("{{", "{").replace("}}", "}").replace("ø", "")
		elif 名 in ("左雲"):
			列 = 行.split("\t")
			列數 = len(列)
			if 有字(列[0]): return
			if 列數 == 2:
				if 列[1] == "入声4": return 列[0]
				列[1:1] = [""] * 4
				行 = "\t".join(列)
			行 = 自.增加調類(行)
			行 = 行.replace("（", "(").replace("）", ")").replace("(", "{").replace(")", "}").replace("{{", "{").replace("}}", "}")
		elif 名 in ("沁縣",):
			行 = 行.replace("\u0332", "-").replace("\u0333", "=")
		elif 名 in ("全椒", "含山"):
			行 = 行.replace("(白)", "-").replace("(文)", "=").replace("(0)", "⓪").replace("/#", "/")
		elif 名 in ("1872登州",):
			if "/" not in 行: return
			行 = re.sub(r"^/(.*?)/(\[)", "\\1\\2", 行)
			行 = re.sub(r"^/(.*?)/([^\[])", "\\1[·]\\2", 行)
		elif 名 in ("1900上海",):
			行 = 行.replace("[?]","[·]")
		elif 名 in ("贛榆", "徐州", "銀川", "大同", "儀徵"):
			行 = 行.strip().replace(",","，").replace("?(", "□(")
			if 行.startswith("#"): return 行
			行 = re.sub(r"([\?#\-\+])([^)])", "\\2\\1", 行)
			行 = 行.replace("-", "(舊)").replace("+", "/").replace("#", "*")
		elif 名 in ("檳城閩南話",):
			if 行.startswith("#"): pass
			elif 行.startswith("*"): 行 = 行.replace("*", "#")
			elif "[" not in 行: 行 = ""
		elif 名 in ("党項",):
			行 = re.sub(r"(.\{)", "[0]\\1", 行, count=1)
		elif 名 in ("淮劇",):
			行 = re.sub(r"1(?!\])", "{建湖音}", 行)
			行 = re.sub(r"2(?!\])", "{阜寧音}", 行)
			行 = re.sub(r"3(?!\])", "=", 行)
			行 = 行.replace("}{", ",")
		elif 名 in ("新會司前",):
			行 = re.sub(r"\[原文:.*?\]", "", 行)
		elif 名 in ("新會大鰲",):
			行 = 行.replace("42", "21")
		elif 名 in ("崑山",):
			if not hasattr(自, "又讀"):
				自.又讀 = False
			if "(又读)" in 行:
				自.又讀 = True
				行 = 行.replace("(又读)", "")
			elif not 行:
				自.又讀 = False
			elif 自.又讀:
				行 = "".join((i + "+" if 爲字(i) else i for i in 行))
				行 = 行.replace("=", "{(文)}").replace("+}", "}")
		return 行

	@staticmethod
	def 非韻(韻):
		return 韻 and 韻[0] in "pkftʈʦɕbdgrɽsʂʃɬȵc"

	def 析韻(自, 行):
		行 = 行.strip()
		if not 行: return
		sharp = False
		if 行.startswith("#") or 行.startswith("＃") or 行.startswith("-"):
			sharp = True
			行 = 行[1:]
		elif "［" in 行 or "］" in 行: return
		韻 = 行
		if 韻: 韻 = 韻.split("\t")[0].strip().strip("[]")
		if 有字(韻):
			if 自.韻:
				自.誤.append(f"[{韻}]前不應斷行，或不是合法韻母")
				print(f"{自.簡稱} \"{自.spath}\" [{韻}]前不應斷行，或不是合法韻母")
			return 自.韻
		if not sharp and 自.簡稱 in ("平樂石龍廠","揭西灰寨","福鼎", "巫山", "水富","石棉", "天全", "廣安", "杭州塘棲", "餘杭", "杭州臨平","沙市"):
			return 自.韻
		if not sharp and 自.簡稱 not in ("南海沙頭",) and 自.非韻(韻):
			return 自.韻
		自.韻 = 韻
		if 韻: 自.韻組.append(韻)
		return 韻

	def 更新(自):
		典 = defaultdict(list)
		韻 = ""
		跳過行數 = 自.info.get("跳過行數", 0)
		字表使用調值 = 自.info.get("字表使用調值", False)
		行號 = 0
		for 行 in open(自.spath,encoding="U8"):
			行號 += 1
			if 行號 <= 跳過行數: continue
			統行 = 自.統(行)
			if not 統行: continue
			for 行 in 統行.split("\n"):
				if 字表使用調值:
					行 = re.sub(r"\[([\d\-\/]+)\]", lambda x:"[%s]"%自.僅轉調類(x[1], 韻), 行)
				行 = 行.strip().replace(":[", "	[").replace("{:",'{')
				行 = re.sub(r"\[(\d+[a-zA-Z]?)\]", "［\\1］",行)
				行 = re.sub(r"［([^\d]+.*?)］", "[\\1]",行)
				行 = 行.replace("[·]", "［］")
				if ("｛" not in 行 and "{" not in 行) and re.match(r".*[］⓪①-⑨].*\(", 行) and 有字(行):
					行 = 自.normS(行)
				行 = 行.lstrip(" ")
				if "［" not in 行 and re.match(".*[⓪①-⑨]", 行):
					for i in range(0, 10):
						sda = "⓪" if i == 0 else chr(ord('①') + (i - 1))
						sdb = f"［{i}］"
						行 = 行.replace(sda, sdb)
				if (s := 自.析韻(行)) is not None:
					韻 = s
					continue
				果 = re.findall("^([^［］]*?)(［.+)$", 行)
				if not 果 or len(果[0]) != 2: continue
				列 = list(果[0])
				列[0] = 列[0].strip().strip("[]")
				列[1] = 列[1].replace("\t", "")
				列[1] = re.sub(r" (\d)", "\\1", 列[1])
				列[1] = re.sub(r"｛[^｛｝]*?｝", lambda x:x.group(0).replace("［", "[").replace("］", "]"), 列[1])
				聲, 字組 = 列
				if 韻 != "" and 聲 == "ø": 聲 = ""
				名 = 自.簡稱
				for 調,字組 in re.findall(r"［(\d*[a-zA-Z]?)］([^［］]+)", 列[1]):
					if 聲 == 韻:
						音 = 韻 + 調
					else:
						音 = 聲 + 韻 + 調
					音 = 自.正音(音, True)
					if not 音: continue
					if 名 == "東干甘肅話":
						音 = "/".join(reversed(音.split("/")))
					elif "/" in 音:
						音 = []
						for i in 聲.split("/"):
							for j in 韻.split("/"):
								k = 自.正音(i + j + 調, True)
								if 名 == "保德":
									k = re.sub("7$", "2", k)
								if k not in 音: 音.append(k)
						音 = "/".join(音)
					if hasattr(自, "原聲長") and 韻 and 音 == ("" if 聲 == 韻 else 聲) + 韻 + 調:
						自.原聲長.setdefault(音, 0 if 聲 == 韻 else len(聲))
					字組 = 自.normG(字組)
					字組 = re.sub("!([-=]?)(｛.*?｝)", "\\1\\2□\\2", 字組)
					字組 = re.findall(rf"(.)([\d⁰¹²³⁴⁵⁶⁷⁸⁹₀-₉]?)([<\+\-/=\*\?$&r@\u1ab6]?)(\+?)([\d⁰¹²³⁴⁵⁶⁷⁸⁹₀-₉]?) *(｛.*?｝)?", 字組)
					for 字, 序號, 異讀, 又讀, 序號2,註 in 字組:
						if 字 == " ": continue
						音義 = ""
						if 異讀:
							if 異讀 == "\u1ab6":
								異讀 = "*"
							if 異讀 in "+-*/=@\\":
								pass
							else:
								if 異讀 == '?':
									音義 = ""
								elif 異讀 == 'r':
									音義 = "(兒化)"
									異讀 = ""
						if 又讀 == "+":
							音義 += "(又)"
						註 = 註[1:-1].strip()
						註 = 自.去括號(註)
						if 註.count("{") != 註.count("}"):
							自.誤.append(f"括號未成對:{註}")
							註 = 註.replace("{", "").replace("}", "")
						if not 序號 and 序號2: 序號 = 序號2
						原註 = 序號 + 音義 + 註
						音義 = 音 + 異讀 + "\t" + 原註
						if 音義 not in 典[字]:
							典[字].append(音義)
						if 音 not in 自.音表: 自.音表[音] = list()
						自.音表[音].append((字, ("（" + YDS.get(異讀, 異讀) + "）" if 異讀 else "") + 原註))
		自.寫(典)
