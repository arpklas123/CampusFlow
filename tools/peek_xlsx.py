"""xlsx 내용을 콘솔에서 들여다본다.

xlsx 는 zip 압축이라 편집기로 열면 바이너리가 쏟아진다. 원본을 확인하고 싶을 때
이걸 쓴다. xlsx_reader 와 마찬가지로 표준 라이브러리만 쓴다.

    python tools/peek_xlsx.py                         data/ 의 xlsx 와 시트 목록
    python tools/peek_xlsx.py <파일>                   시트 목록과 각 시트 크기
    python tools/peek_xlsx.py <파일> <시트>            앞 20행을 표로
    python tools/peek_xlsx.py <파일> <시트> --rows 50  행 수 지정 (0 이면 전부)
    python tools/peek_xlsx.py <파일> <시트> --csv      CSV 로 출력 (리다이렉트용)

시트 이름은 앞부분만 적어도 된다. `수강` 으로 `수강배정` 이 잡힌다.
"""

import csv
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

from xlsx_reader import read_rows, sheet_names  # noqa: E402


DATA_DIR = os.path.join(
    os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "data")
DEFAULT_ROWS = 20
MAX_CELL_WIDTH = 24


def display_width(text):
    """한글은 두 칸을 차지한다. 표 정렬에 쓴다."""
    width = 0
    for char in text:
        width += 2 if ord(char) > 0x1100 and _is_wide(char) else 1
    return width


def _is_wide(char):
    code = ord(char)
    return (0x1100 <= code <= 0x115F or 0x2E80 <= code <= 0xA4CF
            or 0xAC00 <= code <= 0xD7A3 or 0xF900 <= code <= 0xFAFF
            or 0xFE30 <= code <= 0xFE6F or 0xFF00 <= code <= 0xFF60
            or 0xFFE0 <= code <= 0xFFE6)


def pad(text, width):
    return text + " " * max(0, width - display_width(text))


def shorten(text):
    text = (text or "").replace("\n", " ").strip()
    if len(text) <= MAX_CELL_WIDTH:
        return text
    return text[:MAX_CELL_WIDTH - 1] + "…"


def list_data_dir():
    files = sorted(name for name in os.listdir(DATA_DIR) if name.endswith(".xlsx"))
    if not files:
        print(f"{DATA_DIR} 에 xlsx 가 없습니다.")
        return
    print(f"{DATA_DIR}\n")
    for name in files:
        path = os.path.join(DATA_DIR, name)
        size_mb = os.path.getsize(path) / 1024 / 1024
        print(f"  {name}  ({size_mb:.1f}MB)")
        for sheet in sheet_names(path):
            print(f"      - {sheet}")
        print()


def describe(path):
    print(f"{path}\n")
    for sheet in sheet_names(path):
        header, rows = read_rows(path, sheet)
        print(f"  {sheet}  —  {len(rows):,}행 × {len(header)}열")
        if header:
            print(f"      {', '.join(shorten(column) for column in header)}")
    print(f"\n내용을 보려면: python tools/peek_xlsx.py \"{path}\" <시트>")


def resolve_sheet(path, wanted):
    names = sheet_names(path)
    if wanted in names:
        return wanted
    matches = [name for name in names if wanted in name]
    if len(matches) == 1:
        return matches[0]
    if not matches:
        raise SystemExit(f"시트를 찾을 수 없습니다: {wanted}\n  있는 시트: {', '.join(names)}")
    raise SystemExit(f"시트 이름이 모호합니다: {wanted}\n  후보: {', '.join(matches)}")


def dump_csv(path, sheet, limit):
    header, rows = read_rows(path, sheet)
    writer = csv.writer(sys.stdout, lineterminator="\n")
    writer.writerow(header)
    for row in (rows if limit == 0 else rows[:limit]):
        writer.writerow(row)


def dump_table(path, sheet, limit):
    header, rows = read_rows(path, sheet)
    shown = rows if limit == 0 else rows[:limit]

    table = [[shorten(cell) for cell in header]]
    for row in shown:
        padded = list(row) + [""] * (len(header) - len(row))
        table.append([shorten(cell) for cell in padded[:len(header)]])

    widths = [0] * len(header)
    for line in table:
        for i, cell in enumerate(line):
            widths[i] = max(widths[i], display_width(cell))

    index_width = len(f"{len(shown)}")
    print(f"{path}  ›  {sheet}   ({len(rows):,}행 중 {len(shown):,}행)\n")
    print(" " * (index_width + 2) + "  ".join(pad(c, widths[i]) for i, c in enumerate(table[0])))
    print(" " * (index_width + 2) + "  ".join("─" * widths[i] for i in range(len(header))))
    for number, line in enumerate(table[1:], start=1):
        prefix = f"{number:>{index_width}}  "
        print(prefix + "  ".join(pad(c, widths[i]) for i, c in enumerate(line)))

    if limit and len(rows) > limit:
        print(f"\n… {len(rows) - limit:,}행 더 있음. 전부 보려면 --rows 0")


def main():
    arguments = sys.argv[1:]
    as_csv = "--csv" in arguments
    if as_csv:
        arguments.remove("--csv")

    limit = DEFAULT_ROWS
    if "--rows" in arguments:
        position = arguments.index("--rows")
        try:
            limit = int(arguments[position + 1])
        except (IndexError, ValueError):
            raise SystemExit("--rows 뒤에는 숫자가 와야 합니다. 0 이면 전부.")
        del arguments[position:position + 2]

    if not arguments:
        list_data_dir()
        return

    path = arguments[0]
    if not os.path.exists(path):
        raise SystemExit(f"파일이 없습니다: {path}")

    if len(arguments) == 1:
        describe(path)
        return

    sheet = resolve_sheet(path, arguments[1])
    if as_csv:
        dump_csv(path, sheet, limit)
    else:
        dump_table(path, sheet, limit)


if __name__ == "__main__":
    main()
