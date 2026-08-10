# CampusFlow 아키텍처

시간표 데이터로 캠퍼스 인원 이동을 재현하고, 건물·경로별 혼잡도와 병목 구간을 찾아내는 Java Swing 데스크톱 시뮬레이터.

- 언어/런타임: Java 21 (외부 의존성 없음, JDK 표준 라이브러리만 사용)
- 실행 진입점: `campusflow.Main`
- 빌드: `javac` 직접 호출 (Maven/Gradle 미사용)

---

## 1. 레이어 구조

```
                    ┌─────────────────────────────┐
                    │  campusflow.Main            │  진입점
                    │  (EDT에서 부트스트랩)         │
                    └──────────────┬──────────────┘
                                   │
          ┌────────────────────────┼────────────────────────┐
          ▼                        ▼                        ▼
  ┌───────────────┐      ┌──────────────────┐      ┌─────────────────┐
  │  io           │      │  simulation      │      │  gui            │
  │  DataLoader   │─────▶│  SimulationEngine│◀────▶│ CampusFlowFrame │
  │  ReportGen    │◀─────│  CongestionAnal. │      │ CampusMapPanel  │
  └───────┬───────┘      │  SimulationResult│      └────────┬────────┘
          │              └────────┬─────────┘               │
          │                       │                         │
          │                       ▼                         │
          │              ┌──────────────────┐               │
          │              │  algorithm       │               │
          │              │  RouteFinder     │               │
          │              │  (Dijkstra)      │               │
          │              └────────┬─────────┘               │
          │                       │                         │
          └───────────────────────┼─────────────────────────┘
                                  ▼
                        ┌───────────────────┐
                        │  model            │  도메인
                        │  Campus  Building │
                        │  Path    Student  │
                        │  TimeTable        │
                        │  Schedule         │
                        │  CongestionLevel  │
                        └───────────────────┘
```

의존 방향은 `gui → simulation → algorithm → model`, `io → model` 단방향이다. `model`은 아무것도 의존하지 않는다.

### 패키지별 책임

| 패키지 | 클래스 | 책임 |
|---|---|---|
| `campusflow` | `Main` | CSV 로드 → 엔진 생성 → 프레임 표시. 예외는 `JOptionPane`으로 표시 |
| `model` | `Building` | 건물 노드. 수용 인원, 화면 좌표(x, y), 현재 인원, 혼잡률 |
| | `Path` | 건물 간 무향 간선. 거리(m), 통행 수용 인원, 현재 통행 인원 |
| | `Campus` | 건물·경로 그래프. 이름/ID 양방향 조회, 인접 리스트 |
| | `Student` | 학번, 이름, 전공, 보행 속도, 현재 위치, 개인 시간표 |
| | `Schedule` | 요일 + 시작/종료 시각(분) + 목적지 건물 + 강의실 + 과목 |
| | `TimeTable` | `Schedule` 목록. 요일·시각 정렬 유지, 활성/이동 스케줄 조회 |
| | `CongestionLevel` | `LOW` / `MEDIUM` / `HIGH` 열거형 |
| `algorithm` | `RouteFinder` | 거리 가중치 Dijkstra 최단 경로 + 경로 총거리 계산 |
| `simulation` | `SimulationEngine` | 틱 진행, 학생별 상태 판정, 인원 배치 |
| | `CongestionAnalyzer` | 혼잡률 → 레벨 변환, 병목 경로 추출 |
| | `SimulationResult` | 한 틱의 결과 스냅샷 (이동 로그, 병목, 변경 건물) |
| `io` | `DataLoader` | CSV 4종 파싱 → `CampusData(Campus, List<Student>)` |
| | `ReportGenerator` | 현재 시점 혼잡도를 `reports/result_*.csv`로 저장 |
| `gui` | `CampusFlowFrame` | 컨트롤 버튼, 상태 라벨, 로그 패널, 1초 `Timer` |
| | `CampusMapPanel` | 캠퍼스 지도 렌더링 (건물 원, 경로 선, 범례 자동 배치) |

---

## 2. 데이터 흐름

### 2.1 기동 시퀀스

```
Main
 └─ DataLoader.load(File("data"))
     ├─ buildings.csv  → Campus.addBuilding()      건물 노드 등록
     ├─ paths.csv      → Campus.addPath()          간선 등록 (이름으로 건물 참조)
     ├─ students.csv   → new Student(...)          시작 건물 확인, studentsById 맵 구성
     └─ timetable.csv  → TimeTable.addSchedule()   studentId로 학생 찾아 스케줄 부착
 └─ new SimulationEngine(campus, students)
 └─ new CampusFlowFrame(engine).setVisible(true)
     └─ engine.simulateAt(현재시각) → refreshView()
```

`data/` 경로는 **현재 작업 디렉터리 기준 상대 경로**다. 그래서 `run.bat` / `run.sh`가 먼저 스크립트 위치로 `cd` 한다. IDE에서 실행할 때는 작업 디렉터리를 프로젝트 루트로 잡아야 한다.

### 2.2 시뮬레이션 틱

`CampusFlowFrame`의 `Timer`(1초)가 `engine.nextStep(15)`을 호출한다. 즉 **현실 1초 = 캠퍼스 15분**이다.

```
nextStep(15)
 └─ currentTimeMinutes += 15
     └─ 18:00 초과 시 09:00으로 되돌리고 요일 +1 (월~금 순환)
 └─ simulateAt(currentDay, currentTimeMinutes)
     ├─ campus.resetPeople()            모든 건물·경로 인원 0으로 초기화
     ├─ 학생마다:
     │    ① findActiveSchedule    수업 중?     → 강의 건물에 +1, 위치 갱신
     │    ② findMoveSchedule      수업 15분 전? → Dijkstra 경로 계산
     │    │                                       경로상 모든 건물 +1, 모든 간선 +1
     │    │                                       위치를 목적지로 갱신
     │    ③ 둘 다 아님              → 현재 위치에 +1 (대기)
     └─ CongestionAnalyzer.findBottleneckPaths() → 병목 목록
 └─ refreshView()  라벨/로그 갱신 + mapPanel.repaint()
```

### 2.3 혼잡도 판정

`CongestionAnalyzer`가 `현재 인원 / 수용 인원` 비율로 판정한다.

| 비율 | 레벨 | 색상 |
|---|---|---|
| `< 0.50` | `LOW` (여유) | 초록 `#48BB78` |
| `0.50 ~ 0.80` | `MEDIUM` (보통) | 주황 `#F5AB42` |
| `>= 0.80` | `HIGH` (혼잡) | 빨강 `#EF5952` |

`HIGH`인 `Path`가 곧 병목 구간이다. 임계값은 `CongestionAnalyzer`에 상수로 하드코딩되어 있다.

---

## 3. 데이터 포맷

모든 CSV는 UTF-8, 첫 줄은 헤더(무시), `#`로 시작하는 줄은 주석 취급.
`DataLoader.splitCsvLine()`이 큰따옴표 인용을 처리한다.

### `data/buildings.csv`
```
buildingId,name,capacity,x,y
B01,기숙사,35,90,90
```
`x`, `y`는 실제 좌표가 아니라 **`CampusMapPanel`의 픽셀 좌표**다. 패널 기본 크기 760×480 안에 들어와야 한다.

### `data/paths.csv`
```
from,to,distance,capacity
기숙사,학생회관,220,12
```
건물을 **이름**으로 참조한다. 무향 간선이며 양쪽 인접 리스트에 모두 등록된다.

### `data/students.csv`
```
studentId,name,major,startBuilding,speed
S001,박상원,컴퓨터공학,기숙사,1.3
```
`speed`(m/s)는 현재 필드로만 존재하고 **시뮬레이션에 반영되지 않는다**.

### `data/timetable.csv`
```
studentId,day,startTime,endTime,destination,subject
S001,월,09:30,12:20,인문관,자바프로젝트
```
`DataLoader.loadTimeTable()`은 컬럼 수에 따라 세 가지 형태를 받는다.

| 컬럼 수 | 해석 |
|---|---|
| 7 이상 | `id, day, start, end, destination, room, subject` |
| 6 | `id, day, start, end, destination, subject` (room 없음) |
| 3 | `id, time, destination` (레거시 축약형, 요일은 "월" 고정) |

### 미연결 데이터셋

`data/`에 있는 xlsx 3종은 **아직 어떤 코드도 읽지 않는다.**

| 파일 | 내용 |
|---|---|
| `26-2_수강인원현황.xlsx` | 과목별 수강 인원 |
| `26-2_최종_시간표_수정본.xlsx` | 2026-2학기 실제 시간표 |
| `synthetic_student_timetables.xlsx` (2.9MB) | 합성 학생 시간표 |

`DataLoader`는 CSV만 파싱한다. xlsx를 쓰려면 **CSV로 변환하는 전처리 단계**를 두는 쪽이 낫다 — 순수 JDK로는 xlsx를 읽을 수 없어 Apache POI 의존성이 필요한데, 현재 무의존성 구조를 깨게 된다.

### 출력

`ReportGenerator`가 `reports/result_{요일}_{HH-mm}.csv`를 만든다. `reports/`는 `.gitignore` 대상이다.

```
day,time,targetType,target,count,capacity,level,bottleneck
월,09:30,BUILDING,인문관,24,32,MEDIUM,false
월,09:30,PATH,학생회관 → 공학관,9,10,HIGH,true
```

---

## 4. 설계 의도와 트레이드오프

### 지켜지고 있는 것

- **무의존성.** JDK만으로 빌드·실행된다. 빌드 도구 설치 없이 `run.bat` 하나로 돌아간다.
- **단방향 의존.** `model`이 최하위이고 상위 레이어를 참조하지 않아 도메인 로직 테스트가 쉽다.
- **렌더링과 판정 분리.** `CampusMapPanel`은 `CongestionAnalyzer`에게 레벨만 묻고 색을 칠한다. 임계값을 바꿔도 GUI는 손대지 않는다.
- **Java 5 스타일 익명 클래스.** 람다 없이 익명 내부 클래스로 통일되어 있다. 신규 코드도 이 스타일을 따르는 편이 일관적이다.

### 현재 구조의 한계

**① 시뮬레이션이 상태를 가진다 (재현 불가)**

`simulateAt()`은 `student.setCurrentBuilding()`으로 학생 위치를 영구 변경한다. 같은 시각을 두 번 호출하면 결과가 달라지고, 시간을 되감을 수 없다. 순수 함수 `(시각, 요일) → 스냅샷`으로 바꾸면 임의 시점 조회, 되감기, 테스트가 모두 가능해진다.

**② 이동 중 학생이 여러 건물에 동시 계상된다**

`markRoute()`는 경로상 **모든** 건물에 `addPeople(1)`을 한다. 기숙사→학생회관→공학관으로 이동하는 학생 1명이 건물 3곳의 인원에 각각 잡힌다. 건물 혼잡도가 실제보다 부풀려진다. 이동 중 인원은 경로(간선)에만 계상하는 것이 물리적으로 맞다.

**③ 보행 속도와 거리가 이동 시간에 반영되지 않는다**

`Student.walkingSpeed`와 `Path.distance`가 있는데도 이동은 **한 틱에 즉시 완료**된다. 준비 시간 `CLASS_PREPARE_MINUTES = 15`만 고정 적용된다. `거리 / 속도`로 소요 시간을 계산하면 장거리 이동이 여러 틱에 걸쳐 경로를 점유하게 되어 병목 탐지가 현실적으로 변한다.

**④ 성능이 학생 수에 선형 이상으로 반응한다**

- Dijkstra를 **학생마다 매 틱** 새로 돈다. 캠퍼스 그래프는 정적이므로 (출발, 도착) 쌍 경로를 캐싱하면 사실상 전부 없앨 수 있다.
- `TimeTable.addSchedule()`이 삽입할 때마다 리스트 전체를 정렬한다. 벌크 로드 후 한 번만 정렬하면 된다.

현재 학생 100명 규모에서는 문제가 없지만, `synthetic_student_timetables.xlsx`(17k행) 규모를 연결하려면 둘 다 걸린다.

**⑤ 설정값이 코드에 흩어져 있다**

`MEDIUM_THRESHOLD` / `HIGH_THRESHOLD`(CongestionAnalyzer), `CLASS_PREPARE_MINUTES` / `DAY_START` / `DAY_END`(SimulationEngine), `STEP_MINUTES`(CampusFlowFrame)가 각각 다른 클래스의 상수다. 시나리오를 바꾸려면 재컴파일해야 한다.

**⑥ 테스트가 없다**

`RouteFinder`(Dijkstra), `Schedule.parseTime/formatTime`, `CongestionAnalyzer.toLevel`, `DataLoader.splitCsvLine`은 모두 순수 로직이라 GUI 없이 검증 가능한데 테스트가 한 줄도 없다.

**⑦ 자잘한 정확성 문제**

| 위치 | 내용 |
|---|---|
| `SimulationEngine:44` | `activeSchedule` 분기에서 목적지 건물 null 체크 없이 `addPeople()` 호출. 이동 분기(`:58`)에는 있어 비대칭 |
| `SimulationEngine:36` | `simulateAt(day, time)`이 `currentTimeMinutes`만 갱신하고 `currentDayIndex`는 안 바꿔 상태가 어긋남 |
| `SimulationEngine:90` | `> DAY_END_MINUTES`라 18:00 정각에는 요일이 넘어가지 않음 |
| `Campus:17` | 건물 이름이 중복되면 `buildingsByName`에서 조용히 덮어써짐 |
| `ReportGenerator:33` | 건물·경로 이름에 쉼표가 있으면 CSV가 깨짐 (이스케이프 없음) |

---

## 5. 목표 아키텍처 — 층 단위 세분화

현재 시뮬레이션의 노드는 **건물**이다. 이걸 **층**으로 내린다. 그리고 가짜 샘플 데이터(기숙사·학생회관 등 7개 건물, 학생 100명)를 **실제 2026-2학기 강의 데이터**로 교체한다.

### 5.1 왜 층인가

건물 단위로는 "공학관이 붐빈다"까지밖에 못 나온다. 실제 병목은 건물 안에서 생긴다 — 본관 619호(정원 200)와 712호(정원 325)로 사람이 몰리는 시간대에 진짜 막히는 곳은 **계단**이다. 층을 노드로 만들면 "본관 2층→3층 계단"이 병목으로 잡힌다.

### 5.2 층 판별 규칙

실 강의 데이터의 `강의실` 컬럼은 `"건물 호수"` 형식이고, **호수의 첫 글자가 층**이다.

```
"본관 619"    → 건물=본관, 호수=619,  층=6
"공학 306A"   → 건물=공학, 호수=306A, 층=3       (A는 분할 강의실 접미사)
"자연 104B"   → 건물=자연, 호수=104B, 층=1
"야외 102G"   → 건물=야외, 호수=102G, 층=1
"인문 B129"   → 건물=인문, 호수=B129, 층=지하1   (B 다음 숫자가 지하 층수)
"자연 B205"   → 건물=자연, 호수=B205, 층=지하2
```

지하도 같은 규칙이다 — `B` 뒤의 첫 숫자가 지하 몇 층인지를 가리킨다. 자연관만 `B1xx`와 `B2xx`가 함께 있어 지하 2개 층으로 갈라진다.

`26-2_최종_시간표_수정본.xlsx` 전체에서 이 규칙이 예외 없이 성립한다. 파싱 대상이 아닌 값은 세 종류뿐이다.

| 값 | 건수 | 처리 |
|---|---|---|
| `원격수업(녹화)` | 72 | 이동 없음 — 노드에 계상하지 않음 |
| `강의실없음` | 36 | 이동 없음 |
| 빈칸 | 84 | 이동 없음 |

`"원화 604,원격수업(녹화)"`처럼 쉼표로 복수 지정된 경우는 각각 분리해 실물 강의실만 취한다.

### 5.3 노드 구성 (실 데이터 기준)

건물 11개, 강의실 345개, **층 노드 51개**. 아래는 `tools/extract.py`의 실제 산출값이다.

| 건물 | 층 노드 | 정원 합 | 층별 정원 |
|---|---|---|---|
| 본관 | 10 | 4,252 | B1:150 1:130 2:729 3:660 4:450 5:561 6:200 7:325 8:537 9:510 |
| 인문 | 5 | 3,358 | B1:482 1:846 2:636 3:821 4:573 |
| 공학 | 7 | 2,568 | 1:488 2:98 3:418 4:525 5:342 6:599 7:98 |
| 원화 | 6 | 1,882 | 1:15 2:245 3:485 4:211 5:328 6:598 |
| 자연 | 6 | 1,324 | B2:70 B1:15 1:182 2:470 3:306 4:281 |
| 보건 | 5 | 1,208 | 1:151 2:125 3:345 4:324 5:263 |
| 스포 | 5 | 1,036 | B1:76 1:177 2:322 3:286 4:175 |
| 산학 | 3 | 668 | 1:229 2:284 3:155 |
| 체육 | 2 | 281 | 1:206 2:75 |
| 학군 | 1 | 100 | 1:100 |
| 야외 | 1 | 50 | 1:50 |

**층 정원 = 그 층 강의실 정원의 합.** 강의실 정원은 `제한인원`을 쓰되, `없음`인 429건은 `26-2_수강인원현황.xlsx`의 `계`(실 수강인원)로 대체한다. 두 파일은 `교과목번호 + 분반`으로 조인한다. 양쪽 모두 없는 12건은 정원 0으로 둔다.

한 강의실을 여러 강좌가 쓰는 경우 **그 강의실을 쓰는 가장 큰 강좌의 정원**을 강의실 정원으로 본다.

### 5.4 그래프 구조

```
Campus
 └─ Building × 11
     └─ Floor × N          ← 시뮬레이션 노드. id = "본관-3F", capacity = 층 정원 합
         └─ Room × M       ← 정원 산출용 참조 데이터. 노드가 아님

간선 2종
 ├─ 수직 (건물 내)  Floor(N) ↔ Floor(N+1)     계단
 └─ 수평 (건물 간)  Building A 1F ↔ Building B 1F
```

- **수직**: 인접 층만 연결한다. 계단/엘리베이터를 구분하지 않고 단일 간선으로 둔다. 지하는 `B ↔ 1F`로 잇는다.
- **수평**: 건물 간 이동은 1층을 경유한다. 즉 `본관 3F → 공학 5F`의 경로는 `본관3F → 본관2F → 본관1F → 공학1F → … → 공학5F`가 된다.

### 5.5 시간 모델

`수업시간` 컬럼은 `"월4,5 수6"` 형식이다 — 요일 + 교시 목록이 공백으로 구분된 여러 블록.

```
"화1,2,3"        → 화요일 1·2·3교시 연강
"월4,5 수6"      → 월요일 4·5교시 + 수요일 6교시
"수7,8 금4-원격수업(녹화)"  → 수 7·8교시 대면 + 금 4교시 원격
"원격수업"        → 요일 토큰 없음. 이동 없음
```

데이터에 **0교시부터 13교시**까지 등장한다. 교시 → 실제 시각 매핑은 **`data/periods.csv`로 외부화**한다. 코드에 상수로 박지 않는다 — 학교별/학기별로 달라지는 값이기 때문이다.

**1교시 09:30-10:20 기준, 50분 수업 + 10분 휴식으로 60분 주기.** 0교시는 1교시 이전 09:00-09:30 구간(30분)으로 둔다.

```csv
period,startTime,endTime
0,09:00,09:30
1,09:30,10:20
2,10:30,11:20
...
13,21:30,22:20
```

교시 분포에 점심시간에 해당하는 공백이 없어(4교시 523건 / 5교시 464건) 4·5교시도 정규 수업으로 처리한다.

연강은 하나의 구간으로 묶는다. `"화1,2,3"` → 09:30~12:20. 교시가 연속하지 않으면 별도 구간으로 나눈다.

> **주의.** 이 매핑에서 수업은 **09:00~22:20**에 걸친다. 반면 `SimulationEngine`의 `DAY_END_MINUTES`는 18:00이라 야간 수업(9~13교시)이 시뮬레이션 범위 밖이다. 4단계에서 시간대를 넓혀야 한다.

### 5.6 데이터 파이프라인

xlsx는 런타임이 읽지 않는다. **빌드 전 변환 → CSV 커밋 → 런타임은 CSV만** 구조를 유지한다 (순수 JDK 원칙 보존).

```
data/26-2_최종_시간표_수정본.xlsx      ─┐
data/26-2_수강인원현황.xlsx            ─┤                        ┌─ buildings.csv    11행
data/synthetic_student_timetables.xlsx ─┼─▶ tools/extract.py ─▶  ├─ floors.csv       51행
data/periods.csv  (수기 관리)          ─┘      (표준 라이브러리)   ├─ rooms.csv       345행
                                                                 ├─ links.csv        40행
                                                                 ├─ students.csv  8,096행
                                                                 └─ timetable.csv 52,002행
                                                                    → data/generated/
```

`tools/xlsx_reader.py`가 `zipfile` + `ElementTree`만으로 xlsx를 읽는다 (xlsx는 XML을 담은 zip이다). openpyxl / Apache POI 없이 동작하므로 도구 쪽에도 의존성이 없다.

**산출물은 `data/generated/`에 커밋한다.** 기존 샘플 데이터(`data/buildings.csv` 등)는 4단계에서 `DataLoader`를 전환할 때까지 그대로 둬서 현재 앱이 계속 돌아가게 한다.

`synthetic_student_timetables.xlsx`는 **이미 완성된 산출물**이다. 재생성할 필요가 없다.

| 시트 | 내용 |
|---|---|
| `요약` | 학생 8,096명, 수강배정 49,142건, 시간충돌 0건, seed 20260808 |
| `학생` | 8,096행 — 학과, 학년, 복수전공, 수강과목수 |
| `수강배정` | 49,142행 — student_id, 교과목코드, 분반, **수업시간**, **강의실**, 온라인여부 |
| `강좌인원검증` | 실 수강인원 대비 생성 인원 **차이 0** |
| `학생수검증` | 학과·학년별 기준 학생수 대비 차이 0 |

`수업시간`과 `강의실`이 실 시간표에서 이미 조인된 상태라, 추출만 하면 된다. 온라인 배정 6,744건은 이동 대상에서 제외한다.

### 5.7 새 데이터 스키마

노드 id는 `{건물명}-{층}F` 형식이다 — `본관-3F`, `인문-B1F`, `자연-B2F`.

**`data/generated/buildings.csv`** — 건물
```csv
buildingId,name,x,y
B01,본관,0,0
```
`x`, `y`는 **후속 작업이라 현재 전부 0이다.** 실제 캠퍼스 배치를 받으면 채운다.

**`data/generated/floors.csv`** — 층 노드
```csv
floorId,buildingId,floor,capacity,roomCount
본관-3F,B01,3,660,16
자연-B2F,B05,B2,70,1
```

**`data/generated/rooms.csv`** — 강의실 (층 정원의 산출 근거)
```csv
floorId,building,room,capacity
본관-6F,본관,619,200
```

**`data/generated/links.csv`** — 간선
```csv
type,from,to,distance,capacity
STAIR,본관-2F,본관-3F,4,40
```
현재 `STAIR` 40개뿐이다. 건물 간 `WALK` 간선은 좌표·거리 자료를 받은 뒤 추가한다. 층이 하나뿐인 학군·야외는 계단 간선이 없다.

**`data/generated/students.csv`** — 학생
```csv
studentId,name,major,grade,startFloorId,speed
SIM26-01-1-0001,SIM26-01-1-0001,사학과,1,인문-3F,1.3
```
합성 데이터라 이름이 없어 학번으로 대체했다. `startFloorId`는 **주중 가장 이른 수업이 열리는 층**이다 — 기숙사·정문 같은 출발지 정보가 원본에 없기 때문이다.

**`data/generated/timetable.csv`** — 수업 배정
```csv
studentId,day,startTime,endTime,floorId,room,subject
SIM26-01-1-0001,월,09:00,10:50,인문-3F,343,고고학의 이해
```

### 5.8 추출 시 버려지는 데이터

| 사유 | 건수 |
|---|---|
| 온라인 강의 (`온라인여부=Y`) | 6,744 |
| 강의실이 `원격수업(녹화)` / `강의실없음` / 빈칸 | 1,073 |
| 복수 강의실 지정 — 첫 번째만 사용 | 904 |

수강배정 49,142건 중 대면 41,325건이 남고, 연강을 하나로 묶고 요일별로 나눠 **수업 배정 52,002행**이 된다. 학생은 8,096명 전원이 대면 수업을 최소 1개 이상 가져 아무도 탈락하지 않는다 (학생당 평균 6.4개, 최소 1개, 최대 14개).

### 5.9 추출 결과 검증

층 정원 대비 주간 최대 점유율. 층 단위로 내리자 병목이 실제로 드러난다.

| 층 | 최대 점유 | 비율 | 시점 |
|---|---|---|---|
| 원화-1F | 15 / 15 | 100% | 화 12:30 |
| 본관-B1F | 150 / 150 | 100% | 월 09:30 |
| 공학-1F | 449 / 488 | 92% | 월 14:30 |
| 본관-6F | 166 / 200 | 83% | 수 11:30 |
| 인문-B1F | 384 / 482 | 80% | 목 13:30 |
| 원화-4F | 168 / 211 | 80% | 화 10:30 |

51개 층 중 최대 점유 기준 **HIGH 4개 / MEDIUM 13개 / LOW 30개**. 캠퍼스 전체 동시 수업 인원은 **화요일 10:30~11:20에 4,366명**으로 최대다.

정원을 넘는 층은 없다 — 정원 자체가 그 층 강의실의 최대 강좌 정원 합이라 당연한 결과이며, 데이터 일관성 확인용 지표다. 실제 혼잡은 여기에 **이동 중 인원**이 얹혀야 드러나고, 그건 층 그래프 전환(3단계) 이후에 나온다.

### 5.10 단계별 적용 순서

한 번에 하지 않는다. 커밋을 나눈다.

| 단계 | 내용 | 상태 |
|---|---|---|
| 1 | 문서 정리 (README / CLAUDE.md / 본 문서) | 완료 |
| 2 | `tools/extract.py` — xlsx → CSV 추출, `data/periods.csv` 외부화 | 완료 |
| 3 | `model`에 `Floor` 도입, `Campus`를 층 그래프로 전환 | 다음 |
| 4 | `DataLoader` 신규 스키마 대응, 전수(8,096명) 로딩 | |
| 5 | 성능 — 경로 캐싱, `TimeTable` 벌크 로드 (전수 규모에서 필수) | |
| 6 | GUI — 건물 뷰 / 층 뷰 전환 | |

재추출은 언제든 가능하다.

```bash
python tools/extract.py
```

**후속 결정 대기 (미착수)**

- **건물 좌표와 건물 간 경로·거리** — 실제 캠퍼스 배치 자료를 받아 `buildings.csv`의 `x`, `y`와 `links.csv`의 `WALK` 행에 반영. 그전까지 층 그래프는 건물별로 11개 조각으로 분리되어 있고 건물 간 이동은 계산되지 않는다.
- **층간 이동 세분화** — 지금은 계단 단일 간선(거리 4m, 수용 40명)이고 값도 임시다. 엘리베이터 분리와 층별 계단 수용량 차등은 나중에.
- **시뮬레이션 시간대 확장** — 수업이 22:20까지 있는데 `DAY_END_MINUTES`가 18:00이다.

---

## 6. 공통 리팩터링 과제

층 단위 전환과 별개로, 아래는 어느 구조에서든 필요하다.

### 1단계 — 시뮬레이션 순수화

```java
// 현재: 엔진이 학생 위치를 들고 있고 호출할 때마다 변한다
engine.nextStep(15);

// 목표: 시각을 주면 스냅샷이 나온다. 상태 없음.
SimulationSnapshot snapshot = engine.snapshotAt(Day.MON, 570);
```

- `Student.currentBuilding` 제거 → 위치는 스냅샷 안에서만 계산
- `Building.currentPeople` / `Path.currentPeople` 제거 → 카운트는 `Occupancy` 맵으로 분리
- `model`은 순수 불변 데이터가 되고, 가변 상태는 `simulation`에 격리

이것만 해도 되감기, 임의 시점 조회, 스냅샷 비교 테스트가 전부 열린다.

### 2단계 — 이동 모델 현실화

- 이동 중 학생은 **경로에만** 계상 (건물 중복 계상 제거)
- 이동 소요 시간 = `경로 거리 / 보행 속도`, 여러 틱에 걸쳐 경로 점유
- `CLASS_PREPARE_MINUTES` 고정값 대신 실제 소요 시간 기반으로 출발 시각 역산

### 3단계 — 설정 외부화

`data/config.properties` 하나로 모으고 `SimulationConfig`가 읽는다.

```properties
congestion.medium=0.50
congestion.high=0.80
simulation.stepMinutes=15
simulation.dayStart=09:00
simulation.dayEnd=18:00
```

### 4단계 — 성능

층 노드 50개 × 학생 8,096명 규모에서는 선택이 아니라 필수다.

- `RouteFinder`에 노드 쌍 경로 캐시. 층 그래프는 정적이고 노드가 50개뿐이라 전쌍 최단경로를 최초 1회 계산해두면 런타임 Dijkstra가 사라진다
- `TimeTable`에 벌크 추가 + 마지막 1회 정렬 경로 추가 (현재는 삽입마다 전체 정렬)

### 5단계 — 테스트

빌드 도구가 없으므로 두 선택지가 있다.

- **(a)** JUnit 5 콘솔 런처 jar 하나를 `lib/`에 두고 `run-tests.bat`로 실행. 무의존성 원칙은 깨지지만 런타임 의존은 아님
- **(b)** `campusflow.test` 패키지에 `main()` 기반 자체 assert 러너. 의존성 0 유지

프로젝트 성격(수업 과제 / 무의존성 유지)을 감안하면 **(b)**가 현실적이다.

층 전환 후 우선 검증할 것: 호수 → 층 파싱, `수업시간` 파싱, 교시 → 시각 변환, 층 정원 집계.

---

## 7. 확장 시 참고

| 하고 싶은 것 | 손댈 곳 |
|---|---|
| 교시 시각 변경 | `data/periods.csv` — 코드 변경 불필요 |
| 건물 좌표·건물 간 경로 | `data/buildings.csv`, `data/links.csv`의 `WALK` 행 |
| 층 정원 조정 | `tools/extract.py`의 정원 산출 규칙 → `data/floors.csv` 재생성 |
| 혼잡도 임계값 변경 | `CongestionAnalyzer`의 두 상수 |
| 틱 간격 변경 | `CampusFlowFrame.STEP_MINUTES` (캠퍼스 시간) / `Timer` 생성자 인자 (실제 시간) |
| 시뮬레이션 시간대 변경 | `SimulationEngine.DAY_START_MINUTES` / `DAY_END_MINUTES` |
| 지도 색상·크기 | `CampusMapPanel`의 상수 및 `toColor()` |
| 리포트 컬럼 추가 | `ReportGenerator.saveCsv()` |
| 새 CSV 입력 추가 | `DataLoader.load()`에 로더 메서드 추가 |
