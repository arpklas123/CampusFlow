# CampusFlow

시간표 데이터 기반 캠퍼스 혼잡도 시뮬레이션 시스템.

학생들의 실제 수업 시간표를 읽어 캠퍼스 안의 이동을 재현하고, 시간대별로 어느 건물과 어느 통로가 붐비는지를 시각화한다. 순수 Java + Swing으로 구현되어 있으며 **외부 라이브러리 의존성이 없다**.

## 주요 기능

- CSV 기반 캠퍼스 데이터 입력 (건물 / 경로 / 학생 / 시간표)
- 건물을 노드, 통로를 간선으로 하는 캠퍼스 그래프 구성
- 학생 시간표에 따른 수업 전 이동 시뮬레이션
- Dijkstra 최단 경로 탐색
- 수용 인원 대비 `LOW` / `MEDIUM` / `HIGH` 3단계 혼잡도 분석
- 병목 구간(혼잡도 HIGH 통로) 자동 탐지
- Swing 지도 시각화 — 건물 원, 경로 선, 실시간 인원 표시, 범례 자동 배치
- 시뮬레이션 결과 CSV 리포트 저장

## 요구 사항

- JDK 21 이상 (`javac`, `java`가 PATH에 있을 것)
- 별도 빌드 도구나 라이브러리 불필요

## 실행

### Windows

```bat
run.bat
```

### macOS / Linux

```bash
./run.sh
```

### 수동 실행

두 스크립트 모두 아래와 동일한 일을 한다. **반드시 프로젝트 루트에서 실행해야 한다** — `data/` 경로가 현재 작업 디렉터리 기준 상대 경로다.

```bash
javac -encoding UTF-8 -d out $(find src -name "*.java")
java -cp out campusflow.Main
```

PowerShell:

```powershell
(Get-ChildItem -Recurse src -Filter *.java | ForEach-Object { $_.FullName }) | Set-Content sources.txt -Encoding ascii
javac -encoding UTF-8 -d out "@sources.txt"
java -cp out campusflow.Main
```

> PowerShell에서 `>` 리다이렉션으로 `sources.txt`를 만들면 UTF-8 BOM이 붙어 `javac`가 첫 파일명을 인식하지 못한다. 위처럼 `Set-Content -Encoding ascii`를 쓸 것.

IDE(Eclipse, IntelliJ)에서 `campusflow.Main`을 실행할 때는 **실행 구성의 작업 디렉터리를 프로젝트 루트로** 지정해야 한다.

## 사용법

| 버튼 | 동작 |
|---|---|
| 시작 | 1초마다 자동으로 15분씩 진행 |
| 일시정지 | 자동 진행 중지 |
| 다음 시간(+15분) | 한 틱 수동 진행 |
| 결과 저장 | 현재 시점 혼잡도를 `reports/result_{요일}_{HH-mm}.csv`로 저장 |

시뮬레이션은 월~금, 매일 09:00~18:00을 순환한다. 현실 1초가 캠퍼스 15분에 해당한다.

우측 패널에는 현재 요일·시각, LOW/MEDIUM/HIGH 집계, 병목 구간 목록, 학생 이동 로그(최대 25건)가 표시된다.

## 데이터 파일

모든 CSV는 **UTF-8**, 첫 줄은 헤더로 무시되며 `#`로 시작하는 줄은 주석이다.

### `data/buildings.csv`

```csv
buildingId,name,capacity,x,y
B01,기숙사,35,90,90
```

`x`, `y`는 실제 지리 좌표가 아니라 **지도 패널의 픽셀 좌표**다. 기본 패널 크기 760×480 안에 들어와야 화면에 보인다.

### `data/paths.csv`

```csv
from,to,distance,capacity
기숙사,학생회관,220,12
```

건물을 **이름**으로 참조한다. 방향이 없는 양방향 통로이며, `capacity`는 동시 통행 가능 인원이다.

### `data/students.csv`

```csv
studentId,name,major,startBuilding,speed
S001,박상원,컴퓨터공학,기숙사,1.3
```

`speed`(m/s)는 현재 저장만 되고 시뮬레이션에는 반영되지 않는다.

### `data/timetable.csv`

```csv
studentId,day,startTime,endTime,destination,subject
S001,월,09:30,12:20,인문관,자바프로젝트
```

`studentId`는 `students.csv`에 있는 학생이어야 한다 (없으면 해당 행 무시). `destination`은 `buildings.csv`에 있는 건물명이어야 하며, 없으면 로딩이 실패한다. 요일은 `월`~`금`, 시각은 `HH:mm` 형식이다.

`room` 컬럼을 넣어 7컬럼(`id, day, start, end, destination, room, subject`) 형태로도 쓸 수 있다.

### 아직 연결되지 않은 데이터

`data/`의 xlsx 3종은 **현재 어떤 코드도 읽지 않는다.** `DataLoader`는 CSV만 파싱한다.

| 파일 | 내용 |
|---|---|
| `26-2_최종_시간표_수정본.xlsx` | 2026-2학기 실 강의 1,661건 — 시간, 강의실, 제한인원 |
| `26-2_수강인원현황.xlsx` | 강좌별 실 수강인원 1,675건 |
| `synthetic_student_timetables.xlsx` | 합성 학생 8,096명 / 수강배정 49,142건 (실 수강인원과 차이 0) |

이 데이터를 층 단위로 연결하는 작업이 진행 중이다. 아래 참고.

## 진행 중 — 층 단위 세분화

현재 시뮬레이션 노드는 **건물**이고 데이터는 샘플(건물 7개, 학생 100명)이다. 이를 **층 노드 51개 + 실 강의 데이터 기반 학생 8,096명**으로 교체하는 작업이 진행 중이다.

핵심 규칙은 **강의실 호수의 첫 숫자가 층**이라는 것이다 (`본관 619` → 본관 6층, `인문 B129` → 인문 지하1층, `자연 B205` → 자연 지하2층).

### 데이터 추출

```bash
python tools/extract.py
```

xlsx 3종을 읽어 `data/generated/`에 CSV 6종을 만든다. 표준 라이브러리만 쓰므로 `pip install` 없이 동작한다 (`tools/xlsx_reader.py`가 xlsx를 직접 파싱).

| 산출물 | 행 수 | 내용 |
|---|---|---|
| `buildings.csv` | 11 | 건물 (좌표는 후속 작업이라 현재 0) |
| `floors.csv` | 51 | 층 노드 — 정원, 강의실 수 |
| `rooms.csv` | 345 | 강의실 (층 정원 산출 근거) |
| `links.csv` | 40 | 계단 간선 (건물 간 경로는 후속) |
| `students.csv` | 8,096 | 학생 |
| `timetable.csv` | 52,002 | 수업 배정 |

교시 → 실제 시각 매핑은 `data/periods.csv`에서 관리한다. **1교시 09:30-10:20 기준, 50분 수업 + 10분 휴식으로 60분 주기**이며 0교시는 09:00-09:30이다. 교시표가 바뀌면 이 파일만 고치면 되고 코드는 손대지 않는다.

수업은 09:00~22:20에 걸쳐 있고, 캠퍼스 전체 동시 수업 인원은 **화요일 10:30~11:20에 4,366명**으로 최대다.

### 화면 설계 목업

**[`docs/mockup.html`](docs/mockup.html)** 이 구현 목표 화면이다. 브라우저로 열면 실 데이터로 바로 동작한다.

```bash
python tools/build_mockup.py     # 재생성
```

- **건물 뷰 / 층 뷰** 전환 — 같은 시점을 두 granularity로 비교
- **수업 중 / 쉬는시간 이동** 전환 — 점유와 이동을 분리
- 캠퍼스 지도 — 선문대 안전보행지도 기준 실제 배치. 강의동·편의시설·생활관·셔틀 정류장·교문 구분
- 쉬는시간 건물 간 이동 플로우, 층 사이 계단 부하 게이지
- 교시 타임라인 스크러버와 재생 컨트롤

목업이 보여주는 핵심은 이것이다 — **건물 단위로 집계하면 어느 시간대를 찍어도 11개 건물이 전부 LOW로 나온다.** 본관 지하 1층이 정원을 꽉 채워도 본관 전체 정원 4,252로 나누면 23%이기 때문이다. 같은 순간을 층으로 내리면 HIGH가 드러난다.

| 시점 | 건물 단위 | 층 단위 |
|---|---|---|
| 월 14:30 | HIGH 0 (최고 42%) | **HIGH 2** — 본관-B1F 100%, 공학-1F 92% |
| 목 09:30 | HIGH 0 (최고 32%) | **HIGH 1** — 원화-1F 100% |

설계 내용, 데이터 스키마, 캠퍼스 배치, 단계별 커밋 계획은 **[docs/ARCHITECTURE.md §5](docs/ARCHITECTURE.md#5-목표-아키텍처--층-단위-세분화)** 에 정리되어 있다.

## 결과 리포트

`reports/result_{요일}_{HH-mm}.csv`:

```csv
day,time,targetType,target,count,capacity,level,bottleneck
월,09:30,BUILDING,인문관,24,32,MEDIUM,false
월,09:30,PATH,학생회관 → 공학관,9,10,HIGH,true
```

`reports/`와 `out/`은 `.gitignore` 대상이다.

## 혼잡도 기준

`현재 인원 / 수용 인원` 비율로 판정한다.

| 비율 | 레벨 | 표시 |
|---|---|---|
| `< 0.50` | `LOW` (여유) | 초록 |
| `0.50 ~ 0.80` | `MEDIUM` (보통) | 주황 |
| `>= 0.80` | `HIGH` (혼잡) | 빨강 |

`HIGH`인 통로가 병목 구간으로 집계된다. 임계값은 `CongestionAnalyzer`의 상수로 하드코딩되어 있다.

## 프로젝트 구조

```
CampusFlow/
├─ src/campusflow/
│  ├─ Main.java              진입점
│  ├─ model/                 도메인 (Building, Path, Campus, Student, Schedule, TimeTable, CongestionLevel)
│  ├─ algorithm/             RouteFinder (Dijkstra)
│  ├─ simulation/            SimulationEngine, CongestionAnalyzer, SimulationResult
│  ├─ io/                    DataLoader (CSV 읽기), ReportGenerator (CSV 쓰기)
│  └─ gui/                   CampusFlowFrame, CampusMapPanel
├─ data/                     입력 CSV / xlsx 데이터셋
├─ docs/ARCHITECTURE.md      아키텍처 설계 문서
├─ run.bat / run.sh          빌드 + 실행 스크립트
└─ CLAUDE.md                 Claude Code 작업 가이드
```

의존 방향은 `gui → simulation → algorithm → model`, `io → model` 단방향이다.

설계 배경, 데이터 흐름, 현재 구조의 한계와 개선 로드맵은 **[docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)** 에 정리되어 있다.
