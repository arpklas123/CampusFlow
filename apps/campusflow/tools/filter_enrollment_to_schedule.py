"""Keep only enrollment sections listed in the final timetable workbook."""

import argparse
import os
import tempfile
from pathlib import Path

from openpyxl import Workbook, load_workbook

ROOT = Path(__file__).resolve().parent.parent
DATA = ROOT / "data"
SCHEDULE_HEADER = ["학년", "이수", "교과목번호", "분반", "교과목명", "학점",
                   "시간", "담당교수명", "강의실", "단과대학(학과)", "비고", "제한인원"]
ENROLLMENT_HEADER = ["교과목코드", "분반", "교과목명", "학점", "교수명",
                     "제한인원", "완료", "계", "조회개설학과"]
ERROR_HEADER = ["개설학과", "교과목코드", "오류"]


def section_key(code, section):
    return str(code or "").strip().zfill(6), str(section or "").strip().zfill(2)


def read_sheet(workbook, name, expected_header):
    rows = list(workbook[name].values)
    if not rows or list(rows[0]) != expected_header:
        raise ValueError(f"{name} 시트의 열 구조가 예상과 다릅니다")
    return rows[1:]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--schedule", type=Path,
                        default=DATA / "26-2_최종_시간표_수정본.xlsx")
    parser.add_argument("--enrollment", type=Path,
                        default=DATA / "26-2_수강인원현황.xlsx")
    parser.add_argument("--output", type=Path,
                        default=DATA / "26-2_수강인원현황.xlsx")
    args = parser.parse_args()

    schedule = load_workbook(args.schedule, read_only=True, data_only=True)
    enrollment = load_workbook(args.enrollment, read_only=True, data_only=True)
    schedule_rows = read_sheet(schedule, schedule.sheetnames[0], SCHEDULE_HEADER)
    rows = read_sheet(enrollment, "수강인원현황", ENROLLMENT_HEADER)
    errors = read_sheet(enrollment, "수집오류", ERROR_HEADER)
    schedule.close()
    enrollment.close()

    schedule_keys = [section_key(row[2], row[3]) for row in schedule_rows]
    if len(set(schedule_keys)) != len(schedule_keys):
        raise ValueError("최종 시간표에 중복 분반이 있습니다")
    allowed = set(schedule_keys)
    kept = [row for row in rows if section_key(row[0], row[1]) in allowed]
    removed = [row for row in rows if section_key(row[0], row[1]) not in allowed]
    kept_keys = [section_key(row[0], row[1]) for row in kept]
    if len(kept_keys) != len(set(kept_keys)) or set(kept_keys) != allowed:
        raise ValueError("시간표와 수강인원현황의 분반이 일대일로 대응하지 않습니다")

    result = Workbook()
    result.remove(result.active)
    for name, header, data in (("수강인원현황", ENROLLMENT_HEADER, kept),
                               ("수집오류", ERROR_HEADER, errors)):
        sheet = result.create_sheet(name)
        sheet.append(header)
        for row in data:
            sheet.append(list(row))

    args.output.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.NamedTemporaryFile(dir=args.output.parent, suffix=".xlsx",
                                     delete=False) as handle:
        temporary = Path(handle.name)
    try:
        result.save(temporary)
        os.replace(temporary, args.output)
    finally:
        temporary.unlink(missing_ok=True)

    def total(data):
        return sum(int(row[6] or 0) for row in data)

    print(f"시간표 {len(schedule_rows):,}개 / 현황 {len(rows):,}개 → 유지 {len(kept):,}개, 제거 {len(removed):,}개")
    print(f"완료 {total(rows):,}석 → {total(kept):,}석 (제거 {total(removed):,}석)")
    print(f"저장: {args.output}")


if __name__ == "__main__":
    main()
