#!/usr/bin/env python3

import json, os, re, sys, glob
from openpyxl import load_workbook
from coord_convert.transform import bd2wgs, gcj2wgs
from .__init__ import s2t

curdir = os.path.dirname(__file__)
spath = "漢字音典字表檔案（長期更新）.xlsx"
if not os.path.exists(spath):
	spath = os.path.join(curdir, "..", spath)
tpath = os.path.join(curdir, "output", os.path.basename(__file__).rstrip("c").replace(".py", ".json"))

FeatureCollection = {
	"type": "FeatureCollection",
	"features": []
}

def findSourceFiles(name):
	"""Shared filename candidates; preserve the character reader's sequence."""
	候選 = [name, name.replace("\\[", "[").replace("\\]", "]"),
		name.replace("[[]", "[").replace("[]]", "]")]
	for n in 候選:
		if g := glob.glob(n): return g
		if g := glob.glob(glob.escape(n)): return g
		for suffix in ("([0-9])", "([0-9][0-9])", " ([0-9])", " ([0-9][0-9])", "[0-9]*", "*"):
			if g := glob.glob(re.sub(r"(\.[^.]+)$", suffix + r"\1", n)): return g
		if g := glob.glob(re.sub(r"(\.[^.]+)$", r"*\1", glob.escape(n))): return g
	return None


def 過時():
	if not os.path.exists(spath): return False
	if not os.path.exists(tpath): return True
	classtime = os.path.getmtime(__file__.rstrip("c"))
	stime = os.path.getmtime(spath)
	if classtime > stime: stime = classtime
	ttime = os.path.getmtime(tpath)
	return stime > ttime

markers = {1: '꜀', 2: '꜁', 3: '꜂', 4: '꜃', 5: '꜄', 6: '꜅', 7: '꜆', 8: '꜇'}
markers2 = {1: '꜆', 2: '꜆', 3: '꜄', 4: '꜅', 5: '꜂', 6: '꜃', 7: '꜀', 8: '꜁'}
def getTones(tones):
	l = dict()
	t4s = [""] * 6
	for i,ts in enumerate(tones):
		i = i + 1
		index = i
		if index == 10: index = 0
		if not ts: continue
		ts = str(ts).lower().replace("ˀ", "6").replace("ʔ", "0").replace("，", ",").replace(" ", "")
		ts = re.sub(r"([^,])(\[)", r"\1,\2", ts)
		tsn = ts.count(",") + 1
		for j,t in enumerate(ts.split(",")):
			if t.startswith("["):
				index = t[1:t.index("]")]
				t = t[t.index("]")+1:]
			elif t and tsn > 1:
				index2 = chr(ord('a') + j)
				index = f"{i}{index2}"
			if t[0].isdigit() or t[0] == "-":
				n = t.lstrip("0123456-/")
				v = t[:len(t)-len(n)]
			else:
				n = t
				v = ""
			if v == "0": v = ""
			#334 1 1a 陰平 ꜀
			t8 = i
			t4 = (i+1)//2
			if i == 10:
				t8 = 0
				t4 = 0
			elif i == 9: t4 = 5
			if "," in ts:
				t8 = str(t8) + chr(ord("a") + j)
			if "," in ts or tones[i - 2 if i % 2 == 0 else i]:
				t4s[t4]+="1"
				t4 = str(t4) + chr(ord("a") + len(t4s[t4]) - 1)
			m = markers.get(i, '') if j == 0 else markers2.get(i, '')
			l[str(index)] = (v,str(t8),str(t4),n,m)
	return json.dumps(l, ensure_ascii=False).lower()

def normStr(s):
	if type(s) is str: return re.sub("<([^A-z<>]+)>", "〈\\1〉", s).strip()
	return s

def normNames(s):
	if not s: return ""
	if type(s) is float: s = str(int(s))
	if type(s) is not str: s = str(s)
	s = re.sub(r"([（\(])", " \\1", s)
	return re.sub(" ?[、，,&] ?", ",", s)

def normLangName(s):
	return s2t(s.strip())

def normJW(語言, s, coordinates):
	if s:
		s = s.replace(" ", "").replace("，",",").strip()
		jd, wd = map(float, s.split(","))
		if coordinates == "WGS-84":
			jd, wd = wd, jd
		if -180 <= jd <= 180 and -90 <= wd <= 90:
			pass
		elif -180 <= wd <= 180 and -90 <= jd <= 90:
			jd, wd = wd, jd
		if not (-180 <= jd <= 180 and -90 <= wd <= 90):
			print(f"{語言} 經緯度錯誤: {s}")
			return ""
		if coordinates == "BD-09":
			jd, wd = bd2wgs(jd, wd)
		elif coordinates == "GCJ-02":
			jd, wd = gcj2wgs(jd, wd)
		s = f"{jd:.6f},{wd:.6f}"
	return s

def getMarkerSize(size):
	if size >= 4: return "large"
	if size == 3: return "medium"
	return "small"

def normVer(s):
	if type(s) is str:
		if s == "/": s = None
	else:
		s = s.strftime("%Y-%m-%d") if s else None
	return s

def normSource(books):
	if books.value:
		if books.hyperlink:
			target = books.hyperlink.target
			return f"<a href={target}>{books.value}</a>"
		else:
			return normStr(books.value)
	return None

def getCellBgColor(cell):
	fill = cell.fill
	if not fill or not fill.patternType:
		return ""
	fg = fill.fgColor
	if not fg:
		return ""
	if fg.type == "rgb" and fg.rgb:
		color = fg.rgb.upper()
		if len(color) == 8:
			color = color[2:]
		if color and color not in ("000000", "FFFFFF"):
			return f"#{color}"
	return ""


def refreshXlsx(filename):
	if sys.platform != 'win32': return
	import win32com.client as win32
	# 1. 启动 Excel 应用
	excel = win32.Dispatch('Excel.Application')
	excel.Visible = False  # 设置为 True 可见，False 为后台运行

	# 2. 打开指定工作簿 (需使用绝对路径)
	file_path = os.path.abspath(filename)
	workbook = excel.Workbooks.Open(file_path)

	# 3. 操作完成后建议保存并关闭
	workbook.Save()
	excel.Quit()

def normFQ(s):
	return s2t(s).rstrip("-").replace("-", "－")

def 加載(省=None, *, workbook=None, sheet=None, save=True):
	# Wordlists call this exact same normalization with an in-memory worksheet.
	if workbook is None and not 省 and not 過時():
		return json.load(open(tpath,encoding="U8"))
	d = dict()
	# refreshXlsx(spath)
	wb = workbook if workbook is not None else load_workbook(spath)
	sheet = sheet if sheet is not None else wb.worksheets[0]
	features = FeatureCollection if workbook is None else {"type": "FeatureCollection", "features": []}
	lineCount = 0
	fields = []
	# 音典顔色分區 = dict()
	經緯度典 = dict()
	types0 = dict()
	types1 = dict()
	for row in wb["地圖集二編號與顏色"].rows:
		if not row[0].value: continue
		if not row[0].value.isascii(): continue
		types0[normFQ(row[1].value)] = row[0].value, row[2].fill.fgColor.value[2:]
	for row in sheet.rows:
		lineCount += 1
		行 = [normStr(j.value) if j.value else "" for j in row]
		if lineCount == 1: fields = 行
		if lineCount <= 2:
			continue
		列 = dict(zip(fields, 行))
		語言 = normLangName(列["語言"])
		簡稱 = normLangName(列["簡稱"]).replace("-", "－").replace("(", "（").replace(")", "）")
		文件名 = 列["文件名"]
		if 列["是否有人在做"].strip() not in ("已做", "重做"):
			continue
		if (not 文件名 or 文件名.startswith("#")) and 列["是否有人在做"].strip() == "已做":
			print(f"{語言} 沒有登記字表文件: {文件名}")
			continue
		if 文件名.endswith(".doc") or 文件名.endswith("xls"): 文件名 += "x"
		if 簡稱 in d:
			print(f"{語言} 的簡稱 {簡稱} 重複")
			continue
		音系說明 = 列["音系"]
		說明 = 列["說明"]
		繁簡 = 列["繁簡"]
		字聲韻調註列名 = 列["字聲韻調註列名"].upper().replace("[", ",").replace("]", ",")
		字表格式 = 列["字表格式"]
		if 字表格式 == "縣志" and 字聲韻調註列名: 字表格式 = "跳跳老鼠"
		# 舊版詞表檔案使用「經緯度」，新版檔案優先採用百度經緯度。
		if "WGS-84" in 列 and 列["WGS-84"]:
			經緯度 = normJW(語言, 列["WGS-84"], "WGS-84")
		elif "GCJ-02" in 列 and 列["GCJ-02"]:
			經緯度 = normJW(語言, 列["GCJ-02"], "GCJ-02")
		elif "百度經緯度" in 列:
			經緯度 = normJW(語言, 列["百度經緯度"], "BD-09")
		方言島 = 列["方言島"] == "☑"
		作者 = normNames(列["出處作者(錄入人不是作者)"])
		錄入人 = normNames(列["錄入人"])
		維護人 = normNames(列["維護人"])
		推薦人 = normNames(列["推薦人"])
		網站 = "" if 列["在線查詢"].startswith("#") else 列["在線查詢"]
		網址 = 列["網址"]
		發音合作人 = 列["發音合作人"]
		字表修改情況 = 列["字表修改情況"]
		字表品質 = 列["字表品質（防踩坑指南）"].rstrip("☆")
		字表品質説明 = 列["字表品質説明"]
		字表來源 = normSource(row[fields.index("字表來源（母本）")])
		參考文獻 = 列["參考文獻（母本補充材料）"]
		補充閲讀 = 列["補充閲讀"]
		版本 = normVer(列["版本/更新時間"])
		跳過行數 = int(列["跳過行數"]) if 列["跳過行數"] else 0
		字表使用調值 = 列["字表使用調值"] == "☑"
		地圖級別 = 列["地圖級別"].count("★") if 列["地圖級別"] else 0

		j = fields.index("[1]陰平")
		聲調 = getTones([列[fields[i]] for i in range(j, j+10)])

		types = [normFQ(列[i]) for i in ("地圖集二分區", "音典分區")]

		orders = ["", ""]
		colors = ["", ""]
		if types[0] in types0:
			orders[0], colors[0] = types0[types[0]]
		orders[1] = 列["音典排序"].strip()
		colors[1] = row[fields.index("音典顏色")].fill.fgColor.value[2:]
		if types[1] not in types1:
			types1[types[1]] = orders[1], colors[1]
		else:
			if orders[1].split("-")[0] != types1[types[1]][0].split("-")[0]:
				print(f"{語言} 音典分區 {types[1]} 的排序 {orders[1]} 與 {types1[types[1]][0]} 不同")
			if colors[1] != types1[types[1]][1]:
				print(f"{語言} 音典分區 {types[1]} 的顔色 {colors[1]} 與 {types1[types[1]][1]} 不同")
		歷史音 = "0"
		if "是否為語言歷史音" in fields:
			歷史音 = getCellBgColor(row[fields.index("是否為語言歷史音")])
		# 音典顔色分區[colors[1]] = types[1]
		subFQ = normFQ(列["音典過渡分區"])
		subfgColor = row[fields.index("音典過渡分區")].fill.fgColor
		if subfgColor.type == "rgb":
			subcolor = subfgColor.rgb[2:]
			if subcolor and subcolor != "000000" and subcolor != "FFFFFF" and subcolor != colors[1]:
					colors[1] += f",{subcolor}"
			else:
				subcolor = ""
			if subFQ and subFQ in types1:
				if subcolor != types1[subFQ][1]:
					print(f"{語言} 音典過渡分區 {subFQ} 的顔色 {subcolor} 與 {types1[subFQ][1]} 不同")

		colors = [re.sub(r"(\w+)", "#\\1", i) for i in colors]

		j = fields.index("省/自治區/直轄市")
		places = [s2t(列[fields[i]]).strip() if 列[fields[i]] else "" for i in range(j, j+6)]
		if 簡稱 == "普通話" and 省:
			places = ["", "", "", "", ""]
		elif 省 and places[0] and places[0] not in 省:
			print(f"{語言} 省份 {places[0]} 不在指定省份 {省}")
			continue
		地點 = re.sub(r"/+", "/", "/".join(places).strip("/"))
		行政區級別 = 列["行政區級別"]
		if not 行政區級別:
			行政區級別 = "省會,地級" if 列["省會"] == "☑" else ""
		if not 行政區級別:
			n = 6 - places.count("")
			if n == 1:
				行政區級別 = "省級"
			elif n == 2:
				行政區級別 = "地級"
			elif n == 3:
				行政區級別 = "縣級"
			elif n == 4:
				行政區級別 = "鄉級"
			elif n == 5:
				行政區級別 = "村級"
			elif n == 6:
				行政區級別 = "自然村級"
		d[簡稱] = {
			"語言":語言,
			"簡稱":簡稱,
			"版本":版本,
			"文件名":文件名,
			"字表格式":字表格式,
			"跳過行數":跳過行數,
			"字表使用調值": 字表使用調值,
			"字聲韻調註列名":字聲韻調註列名,
			"網站":網站,
			"網址":網址,
			"方言島": 方言島,
			"地圖集二排序":orders[0],
			"地圖集二顏色":colors[0],
			"地圖集二分區":types[0],
			"音典排序":orders[1],
			"音典顏色":colors[1],
			"音典分區":types[1],
			"音典過渡分區": subFQ,
			"行政區級別": 行政區級別,
			"省":places[0].strip("*"),
			"市":places[1],
			"縣":places[2],
			"鎮":places[3],
			"村":places[4],
			"自然村":places[5],
			"地點": 地點,
			"經緯度":經緯度,
			"地圖級別":str(地圖級別),
			"作者":作者,
			"錄入人":錄入人,
			"維護人":維護人,
			"推薦人":推薦人,
			"發音合作人":發音合作人,
			"字表修改情況": 字表修改情況,
			"字表品質": 字表品質,
			"字表品質説明": 字表品質説明,
			"字表來源": 字表來源,
			"參考文獻":參考文獻,
			"補充閲讀":補充閲讀,
			"音系說明":音系說明,
			"說明":說明,
			"繁簡":繁簡,
			"聲調":聲調
		}
		if 歷史音:
			d[簡稱]["歷史音"] = 歷史音
		if not 經緯度: continue
		if 經緯度 in 經緯度典 and not 語言[0].isnumeric() and not 經緯度典[經緯度][0].isnumeric():
			print(f"{語言} 經緯度 {經緯度} 與 {經緯度典[經緯度]} {','.join(經緯度.split(',')[::-1])} 重複")
			continue
		else:
			經緯度典[經緯度] = 語言
		Feature = {
			"type": "Feature",
			"properties": {
				"marker-color": colors[0],
				"marker-size": getMarkerSize(地圖級別),
				"marker-symbol": orders[0][0].lower() if orders[0] else "",
				"title": 簡稱,
			},
			"geometry": {
				"type": "Point",
				"coordinates": eval(f"[{經緯度}]")
			}
		}
		for i in ["語言", "地點", "地圖集二分區", "音典分區", "歷史音", '方言島', '版本', '作者', '錄入人', '維護人', "發音合作人", '字表修改情況', '字表品質', '字表品質説明', '字表來源', '參考文獻', '補充閲讀']:
			if d[簡稱].get(i):
				Feature["properties"][i] = d[簡稱][i]
		features["features"].append(Feature)
	geojsonpath = os.path.join(curdir, "..", "info.geojson")
	if save:
		if os.path.exists(geojsonpath):
			json.dump(features, fp=open(geojsonpath, "w",encoding="U8",newline="\n"),ensure_ascii=False,indent=2)
		json.dump(d, fp=open(tpath,"w",encoding="U8",newline="\n"),ensure_ascii=False,indent=2)
	return d
