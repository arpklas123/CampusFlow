"""Convert the 8,826-student simulation CSVs to workbook import CSVs.

The committed workbook is assembled from these CSVs with
build_synthetic_workbook.py. This step uses only the Python standard library
and preserves course identifiers as text.
"""

import argparse
import csv
import os
import sys
from collections import Counter


ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SOURCE = os.path.join(ROOT, "data", "simulation_source")
OUT = os.path.join(ROOT, "build", "synthetic_workbook")

STUDENT_FIELDS = [
    "student_id", "학과", "학년", "복수전공여부", "복수전공학과", "수강과목수",
    "총학점", "성별", "유학생여부", "거주구분", "학과상태", "다전공구분", "평점평균", "가상세부전공",
]
ASSIGNMENT_FIELDS = [
    "student_id", "학과", "학년", "복수전공여부", "복수전공학과", "교과목코드",
    "분반", "교과목명", "이수구분", "학점", "수업시간", "강의실", "온라인여부",
    "거주구분",
]


def read_csv(source_dir, name):
    with open(os.path.join(source_dir, name), newline="", encoding="utf-8-sig") as handle:
        return list(csv.DictReader(handle))


def write_csv(out_dir, name, fields, rows):
    os.makedirs(out_dir, exist_ok=True)
    with open(os.path.join(out_dir, name), "w", newline="", encoding="utf-8") as handle:
        writer = csv.DictWriter(handle, fieldnames=fields)
        writer.writeheader()
        writer.writerows(rows)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source-dir", default=SOURCE)
    parser.add_argument("--out-dir", default=OUT)
    args = parser.parse_args()
    from extract import parse_class_time, split_rooms
    from xlsx_reader import read_records

    students = read_csv(args.source_dir, "students_master.csv")
    assignments = read_csv(args.source_dir, "timetables_detail.csv")
    if len(students) != 8826:
        raise SystemExit("학생 수가 8,826명이 아닙니다")
    by_id = {row["학생ID"]: row for row in students}
    if len(by_id) != len(students):
        raise SystemExit("중복 학번이 있습니다")
    counts = Counter(row["학생ID"] for row in assignments)
    for student in students:
        if counts[student["학생ID"]] != int(student["총신청과목수"]):
            raise SystemExit("학생의 과목 수와 수강배정 행 수가 다릅니다: " + student["학생ID"])

    schedule = read_records(os.path.join(ROOT, "data", "26-2_최종_시간표_수정본.xlsx"))
    by_section = {(str(row["교과목번호"]).zfill(6), str(row["분반"]).zfill(2)): row
                  for row in schedule}
    if len(by_section) != len(schedule):
        raise SystemExit("최종 시간표에 중복 분반이 있습니다")
    section_counts = Counter()
    for row in assignments:
        key = (row["교과목번호"].zfill(6), row["분반"].zfill(2))
        section = by_section.get(key)
        if section is None:
            raise SystemExit("최종 시간표에 없는 수강배정: " + str(key))
        if row["요일교시"].strip() != str(section["시간"]).strip():
            raise SystemExit("최종 시간표와 수업 시간이 다릅니다: " + str(key))
        if row["강의실"].strip() != str(section["강의실"]).strip():
            raise SystemExit("최종 시간표와 강의실이 다릅니다: " + str(key))
        section_counts[key] += 1

    enrollment = read_records(os.path.join(ROOT, "data", "26-2_수강인원현황.xlsx"),
                              "수강인원현황")
    completed = {(str(row["교과목코드"]).zfill(6), str(row["분반"]).zfill(2)):
                 int(float(row["완료"] or 0)) for row in enrollment}
    for key, assigned in section_counts.items():
        if key not in completed or assigned > completed[key]:
            raise SystemExit("완료 인원보다 많은 수강배정: " + str(key))

    with open(os.path.join(ROOT, "data", "dorms.csv"), newline="", encoding="utf-8") as handle:
        dorm_rows = list(csv.DictReader(line for line in handle if not line.startswith("#")))
    dorm_counts = Counter(row["거주구분"] for row in students)
    for dorm in dorm_rows:
        label = dorm["building"]
        if dorm_counts[label] != int(dorm["capacity"]):
            raise SystemExit("기숙사 정원과 학생 수 불일치: " + label)
        if any(row["성별"] != dorm["gender"] for row in students if row["거주구분"] == label):
            raise SystemExit("기숙사 성별 불일치: " + label)

    student_rows = []
    for row in students:
        student_rows.append({
            "student_id": row["학생ID"], "학과": row["소속학과"], "학년": row["학년"],
            "복수전공여부": "N" if row["다전공구분"] == "단일" else "Y",
            "복수전공학과": row["다전공학과명"],
            "수강과목수": row["총신청과목수"], "총학점": row["총신청학점"],
            "성별": row["성별"], "유학생여부": row["유학생여부"],
            "거주구분": row["거주구분"], "학과상태": row["학과상태"],
            "다전공구분": row["다전공구분"], "평점평균": row["평점평균"],
            "가상세부전공": row["세부전공"],
        })

    assignment_rows = []
    online_count = 0
    for row in assignments:
        student = by_id.get(row["학생ID"])
        if student is None:
            raise SystemExit("존재하지 않는 학생의 수강배정: " + row["학생ID"])
        online = not parse_class_time(row["요일교시"]) or not split_rooms(row["강의실"])
        online_count += online
        assignment_rows.append({
            "student_id": row["학생ID"], "학과": row["학과"], "학년": row["학년"],
            "복수전공여부": "N" if student["다전공구분"] == "단일" else "Y",
            "복수전공학과": student["다전공학과명"],
            "교과목코드": row["교과목번호"], "분반": row["분반"],
            "교과목명": row["교과목명"], "이수구분": row["이수구분"],
            "학점": row["학점"], "수업시간": row["요일교시"],
            "강의실": row["강의실"], "온라인여부": "Y" if online else "N",
            "거주구분": row["거주구분"],
        })

    write_csv(args.out_dir, "students.csv", STUDENT_FIELDS, student_rows)
    write_csv(args.out_dir, "assignments.csv", ASSIGNMENT_FIELDS, assignment_rows)
    dorms = Counter(row["거주구분"] for row in students)
    summary = [
        {"항목": "전체 학생", "값": len(students)},
        {"항목": "전체 수강배정", "값": len(assignments)},
        {"항목": "대면 이동을 만들지 않는 수강배정", "값": online_count},
        {"항목": "기숙사생", "값": len(students) - dorms["통학/자취"]},
        {"항목": "통학/자취", "값": dorms["통학/자취"]},
        {"항목": "수강배정 0건 학생", "값": sum(counts[row["학생ID"]] == 0 for row in students)},
    ]
    summary.extend({"항목": name, "값": dorms[name]} for name in sorted(dorms) if name != "통학/자취")
    write_csv(args.out_dir, "summary.csv", ["항목", "값"], summary)
    print(f"학생 {len(students):,}명, 수강배정 {len(assignments):,}건, 온라인/강의실 없는 배정 {online_count:,}건")


if __name__ == "__main__":
    main()
