# 2026-2 합성 학생 배정의 원천 CSV

이 폴더의 학생·수강배정 CSV는 `tools/simulate_sunmoon_2026_2.py`의 결과다. 실존 학생의 개인 기록이 아닌 8,826명 가상 프로필이다. 학생 수는 `data/simulation_inputs/재적 학생 현황 (대학)_2026_0행제거.xlsx`의 집계에 맞췄다.

| 파일 | 의미 |
|---|---|
| `students_master.csv` | 8,826명 프로필, 학년·성별·유학생 여부·다전공·기숙사·신청 학점 |
| `timetables_detail.csv` | 개인별 46,978개 과목 신청 |
| `excluded_from_final_schedule.csv` | 최종 시간표에 없는 분반 검증 목록. 현재는 헤더만 있음 |
| `simulation_report.txt` | 인원·학점·기숙사·수강 배정 요약 |

기준 시간표와 수강인원현황은 모두 **1,527개 분반**이다. 시간표에서 제거된 39개 분반(`완료` 886명)은 수강인원현황에서도 제거했다. 현재 `완료` 합계는 **51,953명**이며, 시뮬레이션의 46,978개 신청은 이 값의 **90.42%**다. 파일들의 수집 시점이 다를 수 있으므로 이를 실제 등록률로 해석하지 않는다.

8,826명 중 **46명은 신청 과목이 없고**, 추가로 **450명은 신청 과목은 있지만 대면 수업 구간이 없다**. 따라서 앱 시간표에 없는 학생은 총 **496명(5.6%)**이다. 이 학생도 `data/generated/students.csv`에는 남지만 현재 엔진에서 수업·등교 이동은 만들지 않는다. 46명은 생성 규칙에서 4·5학년의 목표 학점을 0으로 뽑은 결과이며, 실제 현장실습생으로 확인된 인원이 아니다. `data/synthetic_student_timetables.xlsx`의 `학생`·`수강배정` 시트는 이 원천 CSV에서 만들어진다. 앱은 그 엑셀에서 `tools/extract.py`로 추출한 `data/generated/` CSV를 읽는다.

배정 좌석과 시간 제약 때문에 **실제 배정 학점이 15점 미만인 학생**은 1학년 576명, 2학년 654명, 3학년 1,032명이다. 이 중 처음부터 12~14학점을 목표로 둔 학생은 2학년 95명, 3학년 148명이다. 따라서 모든 1~3학년의 최소 15학점 충족을 보장하는 데이터는 아니다. 현재 최종 시간표에 풀스택 융합전공 6개 분반이 없어 해당 트랙 일괄 배정도 하지 않았다. 이 한계는 `simulation_report.txt`에 수치로 남긴다.

기숙사 숫자 동(101~108동)은 원천 CSV에서 성별·동별 정원에 맞게 배정되었다. `data/dorms.csv`의 `place`가 모두 비어 있으므로 **지도상 실제 건물 대응은 아직 확인되지 않았다**. 앱의 출발 노드는 8개 생활관 위치에 균등하게 놓는 대용값이다.

## 재생성 순서

1. Python 가상환경에 `python -m pip install -r requirements-simulation.txt`로 `numpy`, `pandas`, `openpyxl`을 설치한다. Java 앱과 `tools/extract.py`는 이 패키지 없이도 실행된다.
2. `python tools/simulate_sunmoon_2026_2.py`로 원천 CSV를 다시 만든다. `data/simulation_inputs/`의 재적 집계·과거 성적 분포와 `data/`의 최신 시간표·수강인원현황을 사용한다.
3. `python tools/build_synthetic_inputs.py`로 엑셀 입력용 CSV를 `build/synthetic_workbook/`에 만든다.
4. `python tools/build_synthetic_workbook.py`로 합성 엑셀을 만든다. 이 스크립트는 공개 PyPI 패키지 `openpyxl`만 사용하며, 학번·교과목코드·분반은 문자열로 보존한다.
5. `python tools/extract.py`로 앱의 CSV 6개를 재생성한다.
6. Java 전체 테스트와 `campusflow.Verify`를 실행한다.

새 가상환경에서 1~5단계를 재실행해 원천 CSV 4종과 앱용 CSV 6종의 파일 해시가 커밋본과 일치하고, 합성 엑셀 세 시트의 모든 셀 값이 일치함을 확인했다. 수강인원 원본을 새로 받았을 때만 `python tools/filter_enrollment_to_schedule.py`로 최종 시간표에 없는 분반을 제거한다.

Java 앱과 `tools/extract.py`는 외부 패키지 없이 실행된다. GPA는 과거 **과목별 성적 분포**에서 근사한 가상 값이며 실제 학생의 누적 평점이 아니다.
