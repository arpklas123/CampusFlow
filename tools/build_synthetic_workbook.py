"""Build the synthetic student workbook with the public openpyxl package.

Run build_synthetic_inputs.py first. Student IDs, course codes and section
numbers remain text, so leading zeroes survive Excel export.
"""

import argparse
import csv
import os
import tempfile
from pathlib import Path

from openpyxl import Workbook
from openpyxl.styles import Alignment, Font, PatternFill

ROOT = Path(__file__).resolve().parent.parent
SHEETS = (
    ("요약", "summary.csv", None),
    ("학생", "students.csv", 8826),
    ("수강배정", "assignments.csv", None),
)
HEADER_FILL = PatternFill("solid", fgColor="1F4E78")
HEADER_FONT = Font(name="Arial", size=10, bold=True, color="FFFFFF")


def typed_value(sheet_name, column, value):
    if value == "":
        return None
    if sheet_name == "요약" and column == 2:
        return int(value)
    if sheet_name == "학생":
        if column in (3, 6, 7):
            return int(value)
        if column == 13:
            return float(value)
    return value


def add_sheet(workbook, input_dir, name, filename, expected_rows):
    sheet = workbook.create_sheet(name)
    with (input_dir / filename).open(newline="", encoding="utf-8-sig") as handle:
        reader = csv.reader(handle)
        header = next(reader)
        sheet.append(header)
        row_count = 0
        for row in reader:
            if len(row) != len(header):
                raise ValueError(f"{filename}: {row_count + 2}행의 열 수가 다릅니다")
            sheet.append([typed_value(name, column, value)
                          for column, value in enumerate(row, start=1)])
            row_count += 1
    if expected_rows is not None and row_count != expected_rows:
        raise ValueError(f"{filename}: {row_count}행, 예상 {expected_rows}행")

    sheet.sheet_view.showGridLines = False
    sheet.row_dimensions[1].height = 27
    if name != "요약":
        sheet.freeze_panes = "A2"
    for cell in sheet[1]:
        cell.fill = HEADER_FILL
        cell.font = HEADER_FONT
        cell.alignment = Alignment(vertical="center")

    if name == "요약":
        sheet.column_dimensions["A"].width = 38
        sheet.column_dimensions["B"].width = 18
        for cells in sheet.iter_rows(min_row=2, min_col=2, max_col=2):
            cells[0].number_format = "#,##0"
    elif name == "학생":
        for column, width in {"A": 19, "B": 29, "E": 38}.items():
            sheet.column_dimensions[column].width = width
        for column in "HIJKLMN":
            sheet.column_dimensions[column].width = 18
        for cells in sheet.iter_rows(min_row=2, min_col=13, max_col=13):
            cells[0].number_format = "0.00"
    else:
        for column, width in {"A": 19, "B": 29, "E": 38, "H": 36,
                              "K": 27, "L": 27}.items():
            sheet.column_dimensions[column].width = width
    return row_count


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--input-dir", type=Path,
                        default=ROOT / "build" / "synthetic_workbook")
    parser.add_argument("--output", type=Path,
                        default=ROOT / "data" / "synthetic_student_timetables.xlsx")
    args = parser.parse_args()

    workbook = Workbook()
    workbook.remove(workbook.active)
    for name, filename, expected_rows in SHEETS:
        count = add_sheet(workbook, args.input_dir, name, filename, expected_rows)
        print(f"{name}: {count:,}행")

    args.output.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.NamedTemporaryFile(dir=args.output.parent, suffix=".xlsx",
                                     delete=False) as handle:
        temporary = Path(handle.name)
    try:
        workbook.save(temporary)
        os.replace(temporary, args.output)
    finally:
        temporary.unlink(missing_ok=True)
    print(f"저장: {args.output}")


if __name__ == "__main__":
    main()
