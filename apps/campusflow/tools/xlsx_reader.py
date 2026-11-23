"""
최소 xlsx 리더 — 표준 라이브러리만 사용한다.

xlsx는 XML을 담은 zip 파일이므로 zipfile + ElementTree 만으로 읽을 수 있다.
Apache POI / openpyxl 의존성을 프로젝트에 들이지 않기 위해 직접 구현했다.

지원 범위는 이 프로젝트의 데이터 파일을 읽는 데 필요한 만큼이다.
수식 결과값은 캐시된 값을 읽고, 셀 서식(날짜 등)은 해석하지 않는다.
"""

import re
import zipfile
from xml.etree import ElementTree as ET

_NS = "{http://schemas.openxmlformats.org/spreadsheetml/2006/main}"
_RNS = "{http://schemas.openxmlformats.org/officeDocument/2006/relationships}"


def _column_index(cell_ref):
    """'BC12' 같은 셀 주소에서 0-기반 열 번호를 얻는다."""
    letters = re.match(r"([A-Z]+)", cell_ref).group(1)
    index = 0
    for ch in letters:
        index = index * 26 + (ord(ch) - 64)
    return index - 1


def _shared_strings(archive):
    try:
        root = ET.fromstring(archive.read("xl/sharedStrings.xml"))
    except KeyError:
        return []
    return ["".join(t.text or "" for t in si.iter(f"{_NS}t"))
            for si in root.findall(f"{_NS}si")]


def _sheet_path(archive, sheet_name):
    workbook = ET.fromstring(archive.read("xl/workbook.xml"))
    relations = {r.get("Id"): r.get("Target")
                 for r in ET.fromstring(archive.read("xl/_rels/workbook.xml.rels"))}
    for sheet in workbook.find(f"{_NS}sheets"):
        if sheet_name is None or sheet.get("name") == sheet_name:
            target = relations[sheet.get(f"{_RNS}id")].lstrip("/")
            return target if target.startswith("xl/") else "xl/" + target
    raise KeyError(f"시트를 찾을 수 없습니다: {sheet_name}")


def _cell_value(cell, shared):
    kind = cell.get("t")
    if kind == "inlineStr":
        return "".join(t.text or "" for t in cell.iter(f"{_NS}t"))
    value = cell.find(f"{_NS}v")
    if value is None:
        return ""
    if kind == "s":
        return shared[int(value.text)]
    return value.text or ""


def sheet_names(path):
    """통합 문서의 시트 이름 목록."""
    with zipfile.ZipFile(path) as archive:
        workbook = ET.fromstring(archive.read("xl/workbook.xml"))
        return [s.get("name") for s in workbook.find(f"{_NS}sheets")]


def read_rows(path, sheet_name=None):
    """지정 시트를 (헤더, 데이터행 리스트) 로 읽는다. 시트명 생략 시 첫 시트."""
    with zipfile.ZipFile(path) as archive:
        shared = _shared_strings(archive)
        root = ET.fromstring(archive.read(_sheet_path(archive, sheet_name)))

    rows = []
    for row in root.find(f"{_NS}sheetData"):
        cells = {}
        for cell in row:
            cells[_column_index(cell.get("r"))] = _cell_value(cell, shared)
        width = max(cells) + 1 if cells else 0
        rows.append([cells.get(i, "") for i in range(width)])

    if not rows:
        return [], []
    return rows[0], rows[1:]


def read_records(path, sheet_name=None):
    """지정 시트를 dict 리스트로 읽는다. 키는 헤더 문자열."""
    header, rows = read_rows(path, sheet_name)
    records = []
    for row in rows:
        records.append({header[i]: (row[i] if i < len(row) else "")
                        for i in range(len(header))})
    return records
