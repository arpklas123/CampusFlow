# CampusFlow

구현·데이터에 참고한 자료와 근거의 한계는 [자료 출처 정리](docs/SOURCES.md)를 확인하세요. 공식 자료, 합성 데이터, 사용자 결정과 임시가정을 구분했습니다.

## 엘리베이터 평균 대기 모델

호기별 예상 소요시간으로 계단·엘리베이터 경로를 선택하고 승강장 대기와 이용 수요를 표시합니다.
`data/elevator_scenario.csv`의 조사 20대 중 13대를 임시가정(평균 대기 30초·문 개폐 및 승하차 8초·층고 4m·등록범위와 앱 등록층 교집합 전층 정차)으로 적용합니다. 건물·층 대응 미확정 3대와 단일 층 시설 4대는 비활성입니다.
실제 배차·만원 미탑승은 계산하지 않으며 정원은 참고 사양입니다.
[설정·실행·모델 범위](docs/ELEVATOR_MODEL.md)와 [공식 자료조사](docs/research/ELEVATOR_RESEARCH.md)를 확인하세요.

## 보행 병목·합류 대기 시나리오

길을 클릭하면 구간 밀도, 방향별 진입 수요, 공유 처리 용량, 대기 인원과 추가 지연을 확인할 수 있습니다.
빨강은 예측 진입 대기, 주황은 수요/용량 초과이며 실측 안전 판정이 아닙니다.
기본 설정은 **폭 3m·단위 폭당 초당 1명이라는 예시 가정**입니다.
`data/walk_scenario.csv`를 수정해 다시 실행하거나 `java -cp out campusflow.Main data/generated 다른시나리오.csv`로 비교합니다.
미정 구간은 원활로 판정하지 않습니다. [기준·논문·설정·한계](docs/BOTTLENECK_MODEL.md)를 먼저 확인하세요.

현재 테스트는 15묶음이며 기존 자유 이동 회귀와 새 시나리오 모델을 함께 검증합니다.


시간표 데이터 기반 캠퍼스 혼잡도 시뮬레이션 시스템.

학생들의 실제 수업 시간표를 읽어 캠퍼스 안의 이동을 재현하고, 시간대별로 어느 건물과 어느 통로가 붐비는지를 시각화한다. 시뮬레이터는 순수 Java + Swing으로 구현되어 있으며 **외부 라이브러리 의존성이 없다**.

출입구 카메라로 실측 인원을 얻는 모델은 같은 저장소의 [vision/](vision/README.md)에서 별도로 설계한다. 비전 모델의 실행 환경과 의존성은 시뮬레이터 빌드에 포함하지 않는다.

## 실외 보행로 표시 (2026-10-29)

길에 마우스를 올리거나 클릭하면 구간명·인원·거리와 시나리오 분석값을 확인할 수 있습니다.
보행망 도입 당시 사용한 파란 농도(1–49 / 50–149 / 150–299 / 300명 이상)는
자유 이동 기준선에서만 유지합니다. 현재 앱은 위의 병목·대기 시나리오 색상을 사용합니다.
실제 장소 32곳과 실외 합류/진입점 46곳을 구분합니다. 자세한 자료 근거와 한계는
[보행로 설계](docs/WALK_NETWORK.md)를 참고하세요.

## 주요 기능

- **층을 노드로 하는 캠퍼스 그래프** — 장소 78개(실제 장소 32 + 실외 합류/진입 46), 경로 노드 115개, 간선 127개(계단 37 + 보도 90)
- 생활관·교문·정류장에서 출발하는 **등교 동선** — 기숙사생 2,460명(27.9%)
- 2026-2학기 최종 시간표 기반 합성 학생 8,826명 / 대면 수업 구간 52,007행
- 학생 시간표에 따른 쉬는시간 이동 시뮬레이션
- Dijkstra 최단 경로 탐색 (출발지별 경로 캐시)
- 수용 인원 대비 `LOW` / `MEDIUM` / `HIGH` 3단계 혼잡도 분석
- 계단 병목 구간 자동 탐지
- Swing 층 스택 시각화
- 시뮬레이션 결과 CSV 리포트 저장

시뮬레이션은 **순수 함수**다. 같은 (요일, 시각)이면 언제나 같은 결과가 나오고, 시간을 되감거나 임의 시점을 조회할 수 있다.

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

### 두 개의 뷰

| 뷰 | 내용 |
|---|---|
| **건물 뷰** | 캠퍼스 지도. 건물 원의 색이 혼잡도, 크기가 정원. 건물 사이 곡선은 그 순간 이동 중인 인원, 건물 위 옅은 원(`↕n`)은 그 건물 안에서 층을 옮기는 인원. 건물을 클릭하면 층 뷰로 넘어간다 |
| **층 뷰** | 건물별 층 스택. 굵은 막대가 층 점유율, 그 사이 가는 막대가 계단 통행량. 건물을 고르면 그 건물만 크게 본다 |

수업과 이동을 별도 화면으로 나누지 않는다. 같은 순간에 어떤 학생은 강의실에 있고 어떤 학생은 계단에 있다.

### 타임라인

1분 단위 스크러버다. 클릭하거나 드래그해서 아무 시각으로나 갈 수 있다.

- **면적** — 캠퍼스 내 인원 (수업 + 대기)
- **선** — 이동 인원. 쉬는시간마다 솟는다

### 컨트롤

| 버튼 | 동작 |
|---|---|
| 요일 탭 | 월~토 직접 선택 |
| ◀ / ▶ | 1분씩 이동 |
| 재생 · 배속 | 1× / 4× / 12× |
| 결과 저장 | 현재 시점 혼잡도를 `reports/result_{요일}_{HH-mm}.csv`로 저장 |

하루 범위는 데이터에서 계산한다 (현재 **09:13~22:20**, 야간 수업 포함). 시작은 가장 이른 대면 수업에서 가장 오래 걸리는 등교만큼 당긴 값이다.
우측 패널에는 캠퍼스 내 인원, 수업·대기·이동 인원, 층 혼잡도 집계, 계단 통행, 혼잡 상위 층이 표시된다.

## 검증

GUI 없이 콘솔에서 확인할 수 있다.

```powershell
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
java -cp out campusflow.Verify
```

로딩 시간, 그래프 규모, **순수성**(같은 시각을 두 번 계산하면 동일), **되감기**(앞으로 갔다 돌아와도 동일), 대표 시점의 혼잡도와 병목, 틱당 계산 시간을 출력한다.

```
로딩 514ms
  장소(실외 포함) 78 / 경로 노드 115 / 간선 127 / 학생 8826
  시간대 09:13 ~ 22:20
순수성 검사(월 14:30 두 번 계산): 동일
되감기 검사: 동일
틱 81회 계산 516ms (평균 6ms)
```

규모 수치는 `data/generated`와 `RegressionTest`의 고정값에 맞춘 것이고, **소요 시간은 예시라 환경에 따라 다르다.**

## 테스트

```bat
run-tests.bat        :: Windows
```
```bash
./run-tests.sh       # macOS/Linux
```

무의존성 원칙 때문에 JUnit을 쓸 수 없어 `main()` 기반 자체 러너다. 실패가 있으면 종료 코드 1로 끝난다. **프로젝트 루트에서 실행해야 한다** — 데이터를 읽는 묶음이 있다.

```
[통과] 시각 변환 (Schedule)                    1449개 검사    42ms
[통과] 혼잡도 임계값 (CongestionAnalyzer)          12개 검사     9ms
[통과] CSV 파싱 (DataLoader.splitCsvLine)      30개 검사    28ms
[통과] 경로 탐색 (RouteFinder)                   16개 검사    65ms
[통과] 층 판별 규칙 (rooms.csv 전수)               310개 검사    33ms
[통과] 참조 무결성 · 그래프 연결성                   60324개 검사   445ms
[통과] 회귀 고정값 (추출 산출물)                       16개 검사   244ms

묶음 13/13 통과 · 검사 71139개 · 5264ms
```

검사 개수와 소요 시간은 **예시다.** 데이터 규모가 바뀌면 `IntegrityTest`처럼 전수 대조하는 묶음의 검사 수가 함께 변한다.

층 판별 규칙은 `tools/extract.py`(Python)에 있고 런타임 Java에는 없다. `FloorRuleTest`가 규칙을 한 번 더 적어 두고 `rooms.csv` 전수와 대조하는 구조라, 추출 쪽 규칙을 고치면 이쪽도 같이 고쳐야 한다. 어긋나면 걸리도록 일부러 그렇게 두었다.

## 데이터 파일

런타임 입력은 `data/generated/`의 CSV 6종이다. 모두 **UTF-8**, 첫 줄은 헤더로 무시되며 `#`로 시작하는 줄은 주석이다.

이 파일들은 `tools/extract.py`가 xlsx 원본에서 뽑아 커밋해 둔 **산출물**이다. 손으로 고치지 말고 스크립트를 고쳐 재생성한다.

### `buildings.csv`

```csv
buildingId,name,kind,x,y
B01,인문,LECTURE,656,326
P01,N동,DORM,222,448
```

`x`, `y`는 안전보행지도 이미지 픽셀 좌표다. 미터 환산 축척은 **1픽셀 = 1.1063m**이다 (아래 [거리 축척](#거리-축척) 참고).

`kind`는 `LECTURE` / `DORM` / `FACILITY` / `STOP` / `GATE` / `FIELD` 6종이다. **강의동만 노드인 게 아니다** — 생활관·정류장·교문은 학생이 출발하는 지점이고, 편의시설·운동장은 보행로가 갈라지는 분기점이라 노드가 없으면 통행이 어디서 겹치는지 알 수 없다. 강의동 11 · 생활관 8 · 편의시설 6 · 정류장 3 · 교문 2 · 운동장 2 = 32개.

비강의 노드는 **층이 하나뿐이고 정원이 0**이다. 층 뷰와 층 혼잡도 집계는 `Building.isLecture()`로 걸러 강의동만 다룬다.

### `floors.csv` — 시뮬레이션 노드

```csv
floorId,buildingId,floor,capacity,roomCount
본관-3F,B02,3,660,16
자연-B2F,B05,B2,70,2
```

`floorId`는 `{건물명}-{층}F` 형식이다. `capacity`는 그 층 강의실 정원의 합이며, 강의가 없는 층은 **0**이다 (노드로는 남는다).

### `rooms.csv`

```csv
floorId,building,room,capacity
본관-6F,본관,619,200
```

층 정원의 산출 근거다. 시뮬레이션 노드는 아니다.

### `links.csv` — 간선

```csv
type,from,to,distance,capacity
STAIR,본관-2F,본관-3F,20,80
WALK,본관-1F,원화-1F,184,0
```

`STAIR`는 건물 내 인접 층, `WALK`는 건물 간 1층 연결이다. 계단 37개 + 보도 90개 = 127개.

`WALK`의 `capacity` **0은 '용량 미정'**이다. 안전보행지도의 적색 동선은 보행 전용로인데 국가 데이터에 없다 — 브이월드 보도구간 레이어는 캠퍼스를 덮지 않고, 도로중심선의 도로폭은 차도 기준이라 그대로 쓸 수 없다. `CongestionAnalyzer.getRatio()`가 `capacity <= 0`을 `0.0`으로 돌려주므로 **보도는 병목 판정에서 빠진다.** 거리는 정상이라 경로 탐색과 이동 시간은 그대로 계산된다.

`WALK` 거리는 정류장·교문·편의시설 같은 지점을 따라간 보행로 길이다. **그 지점들도 전부 시뮬레이션 노드다** — 생활관·정류장·교문은 학생이 출발하는 곳이고, 편의시설·운동장은 보행로가 갈라지는 분기점이라 노드가 없으면 통행이 어디서 겹치는지 알 수 없다 (이슈 #14).

### 거리 축척

**1픽셀 = 1.1063m.** 안전보행지도의 건물 픽셀 좌표와 브이월드 POI의 실제 위경도를 짝지어 2D 유사변환(축척·회전·평행이동)을 최소제곱으로 적합해 얻었다.

```bash
python MapApi/campus_scale.py     # 재확인 (VWORLD_API_KEY 필요)
```

대응점 8쌍에 파라미터 4개라 과결정이다. `스포`·`학군`·`야외`는 브이월드 POI DB에 없어 빠졌다.

| 항목 | 값 |
|---|---|
| 축척 | 1.1063 m/px |
| 회전 | 1.58° (지도가 거의 정북 정렬) |
| RMS 잔차 | 16.5m (최대 33.1m — 산학) |
| 축척 안정성 | 1.0838 ~ 1.1273 m/px, 폭 3.93% |

개별 건물 잔차는 지도 자체의 왜곡이지 매칭 오류가 아니다. 건물을 하나씩 빼고 재적합해도 축척은 ±2% 안에 머문다 — 300m 구간에서 약 12m, 도보 9초 차이다.

**보행로 형상이 더 큰 오차원이다.** `campus_walks.csv`에 꺾임점이 없어 46개 구간을 전부 직선으로 근사한다. 실제 보도는 건물을 돌아가므로 이 거리들은 하한값이다.

### `students.csv`

```csv
studentId,name,major,grade,startFloorId,speed
20260000001,20260000001,간호학과,1,학생회관앞-1F,1.3
```

합성 데이터라 이름이 없어 학번으로 대체했다.

`startFloorId`는 **생활관 또는 캠퍼스 진입 지점**이다. 합성 원본의 기숙사 배정 2,460명을 그대로 적용하고, 통학생 6,366명의 진입 지점만 학번 CRC32로 결정한다.

```
기숙사생 2,460명 (27.9%) · 통학생 6,366명
  서문        진입  1,319명      A동      생활관  308명
  동문        진입  1,317명      B동      생활관  308명
  본관앞      진입  1,287명      C동      생활관  308명
  학생회관앞  진입  1,230명      D동      생활관  308명
  체육관앞    진입  1,213명      기타 생활관 1,228명
```

동별 수용 인원은 `data/dorms.csv`(수기 관리)에서 검증한다. **101~108동이 지도의 어느 건물인지는 아직 확인되지 않아**, 지도상 출발 위치는 8개 생활관에 균등 배분한 대용값이다. 숫자 동별·성별 배정은 합성 엑셀에 보존되어 있다.

### `timetable.csv`

```csv
studentId,day,startTime,endTime,floorId,room,subject
20260000001,화,09:30,11:20,보건-5F,503,간호실무영어
```

연강은 하나로 합쳐져 있다. 요일은 `월`~`토`.

### `data/periods.csv` — 교시 매핑 (수기 관리)

```csv
period,startTime,endTime
1,09:30,10:20
```

**1교시 09:30-10:20 기준, 50분 수업 + 10분 휴식으로 60분 주기**이며 0교시는 09:00-09:30이다. 교시표가 바뀌면 이 파일만 고치면 되고 코드는 손대지 않는다.

### 원본 데이터와 생성 결과

Java `DataLoader`는 CSV만 파싱한다. 아래 xlsx 3종은 `tools/extract.py`가 읽어 `data/generated/`를 만든다.

| 파일 | 내용 |
|---|---|
| `26-2_최종_시간표_수정본.xlsx` | 2026-2학기 최종 강좌 1,527건 — 시간, 강의실, 제한인원 |
| `26-2_수강인원현황.xlsx` | 최종 시간표와 일치하는 학과보정 수강인원 1,527건 — `완료` 51,953석 |
| `synthetic_student_timetables.xlsx` | 합성 학생 8,826명 / 수강배정 46,968건 |

합성 배정의 기준·제외 강좌·충족률은 [`data/simulation_source/README.md`](data/simulation_source/README.md)에 정리했다. 최종 시간표에서 제거된 39개 분반(완료 886석)은 수강인원현황에서도 제거했다.

학생 8,826명 중 496명은 앱의 대면 시간표가 없다. 46명은 신청 과목 자체가 없고, 450명은 신청 과목은 있으나 대면 수업 구간이 없다. 이들은 학생 명부에는 포함되지만 현재 엔진에서 수업·등교 이동을 만들지 않는다.

층 단위 연결은 끝났다 — `tools/extract.py`가 이 xlsx들을 읽어 `data/generated`의 CSV 6종을 만들고, 런타임은 그 CSV만 읽는다. 순수 JDK로는 xlsx를 못 읽기 때문이며, **Apache POI를 본체에 넣지 않는다.** 아래 참고.

## 층 단위 세분화

시뮬레이션 노드는 **건물이 아니라 층**이다. 건물 단위로 집계하면 국소 포화가 평균에 묻혀 병목이 원리적으로 잡히지 않기 때문이다.

핵심 규칙은 **강의실 호수의 첫 숫자가 층**이라는 것이다 (`본관 619` → 본관 6층, `인문 B129` → 인문 지하1층, `자연 B205` → 자연 지하2층).

### 데이터 추출

```bash
python tools/extract.py
```

xlsx 3종을 읽어 `data/generated/`에 CSV 6종을 만든다. 표준 라이브러리만 쓰므로 `pip install` 없이 동작한다 (`tools/xlsx_reader.py`가 xlsx를 직접 파싱).

| 산출물 | 행 수 | 내용 |
|---|---|---|
| `buildings.csv` | 78 | 장소 — 실제 장소 32 + 실외 합류/진입 46 |
| `floors.csv` | 115 | 경로 노드 — 강의동 48 + 비강의 21 + 실외 46(각 1층, 정원 0). 중간층 2개는 이동용 정원 0 노드 |
| `rooms.csv` | 295 | 강의실 (층 정원 산출 근거) |
| `links.csv` | 127 | 계단 37 + 보도 90 |
| `students.csv` | 8,826 | 학생 |
| `timetable.csv` | 52,007 | 대면 수업 구간. 과목 신청 건수와는 다름 |

원본 xlsx를 직접 확인해야 하면 `tools/peek_xlsx.py`를 쓴다. xlsx는 zip 압축이라 편집기로 열면 바이너리만 보인다.

```bash
python tools/peek_xlsx.py                                   # data/ 의 xlsx 와 시트 목록
python tools/peek_xlsx.py data/26-2_최종_시간표_수정본.xlsx   # 시트별 행·열 수와 헤더
python tools/peek_xlsx.py <파일> <시트>                      # 앞 20행을 표로
python tools/peek_xlsx.py <파일> <시트> --rows 0 --csv       # 전체를 CSV 로
```

시트 이름은 앞부분만 적어도 잡힌다 (`수강` → `수강배정`).

교시 → 실제 시각 매핑은 `data/periods.csv`에서 관리한다. **1교시 09:30-10:20 기준, 50분 수업 + 10분 휴식으로 60분 주기**이며 0교시는 09:00-09:30이다. 교시표가 바뀌면 이 파일만 고치면 되고 코드는 손대지 않는다.

대면 수업은 09:30~22:20에 걸쳐 있고, 캠퍼스 전체 동시 수업 인원은 **화요일 10:30~11:20에 4,395명**으로 최대다.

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

목업이 보여주는 핵심은 이것이다 — **건물 단위로 집계하면 어느 시간대를 찍어도 11개 건물이 전부 LOW로 나온다.** 본관 지하 1층이 정원을 꽉 채워도 본관 전체 정원 2,582로 나누면 6%이기 때문이다. 같은 순간을 층으로 내리면 HIGH가 드러난다.

| 시점 | 건물 단위 | 층 단위 |
|---|---|---|
| 월 14:30 | HIGH 0 (최고 42%) | **HIGH 2** — 본관-B1F 100%, 공학-1F 92% |
| 목 09:30 | HIGH 0 (최고 32%) | **HIGH 1** — 원화-1F 100% |

설계 내용, 데이터 스키마, 캠퍼스 배치, 단계별 커밋 계획은 **[docs/ARCHITECTURE.md §5](docs/ARCHITECTURE.md#5-목표-아키텍처--층-단위-세분화)** 에 정리되어 있다.

## 결과 리포트

`reports/result_{요일}_{HH-mm}.csv`:

```csv
day,time,targetType,target,count,capacity,ratio,level,bottleneck
월,14:30,BUILDING,본관,594,2582,0.230,LOW,false
월,14:30,FLOOR,본관-B1F,150,150,1.000,HIGH,false
월,14:30,STAIR,본관 2F→3F,101,40,2.525,HIGH,true
```

`reports/`와 `out/`은 `.gitignore` 대상이다.

## 혼잡도 기준

`현재 인원 / 수용 인원` 비율로 판정한다.

| 비율 | 레벨 | 표시 |
|---|---|---|
| `< 0.50` | `LOW` (여유) | 초록 |
| `0.50 ~ 0.80` | `MEDIUM` (보통) | 주황 |
| `>= 0.80` | `HIGH` (혼잡) | 빨강 |

`HIGH`인 간선이 병목 구간으로 집계된다. 임계값은 `CongestionAnalyzer`의 상수로 하드코딩되어 있다.

## 프로젝트 구조

```
CampusFlow/
├─ src/campusflow/
│  ├─ Main.java              진입점
│  ├─ Verify.java            헤드리스 점검용 진입점
│  ├─ model/                 도메인 — 전부 불변
│  │                         Campus Building Floor Link LinkType
│  │                         Student TimeTable Schedule Days CongestionLevel
│  ├─ algorithm/             RouteFinder (Dijkstra + 경로 캐시)
│  ├─ simulation/            SimulationEngine Occupancy SimulationSnapshot CongestionAnalyzer
│  ├─ io/                    DataLoader (CSV 읽기), ReportGenerator (CSV 쓰기)
│  └─ gui/                   CampusFlowFrame TimelinePanel
│                             CampusMapPanel FloorStackPanel StatsPanel Theme
├─ data/
│  ├─ generated/             런타임 입력 CSV 6종 (tools/extract.py 산출물)
│  ├─ periods.csv            교시 매핑 (수기 관리)
│  ├─ campus_places.csv      캠퍼스 배치 (수기 관리)
│  ├─ campus_walks.csv       보행로 (수기 관리)
│  └─ *.xlsx                 원본 데이터셋
│  └─ test/                  TestRunner + 검사 묶음 13개
├─ data/
│  └─ dorms.csv              생활관 수용 인원 (수기 관리)
├─ tools/                    xlsx → CSV 추출, 목업 생성
├─ docs/ARCHITECTURE.md      아키텍처 설계 문서
├─ docs/DEFECTS.md           1차 구현 결함 목록
├─ docs/mockup.html          화면 설계 목업
├─ run.bat / run.sh          빌드 + 실행 스크립트
├─ run-tests.bat / .sh       테스트 스크립트
└─ CLAUDE.md                 Claude Code 작업 가이드
```

의존 방향은 `gui → simulation → algorithm → model`, `io → model` 단방향이다. `test`는 예외로 전부에 의존하지만 아무것도 `test`에 의존하지 않는다.

가변 상태는 `Occupancy` 하나뿐이다. 모델은 전부 불변이고 인원을 들고 있지 않다.

## 문서

| 문서 | 내용 |
|---|---|
| **[docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)** | 설계 배경, 데이터 흐름, 층 단위 설계, 남은 과제와 로드맵 |
| **[docs/DEFECTS.md](docs/DEFECTS.md)** | 1차 구현 전수 검토에서 나온 결함 9건 — 증상·원인·제안과 조치 순서 |
| **[docs/PHASE_1_5.md](docs/PHASE_1_5.md)** | 2차 층간 이동 확장 전에 필요한 1.5차 구현 범위와 완료 조건 |
| **[docs/mockup.html](docs/mockup.html)** | 구현 목표 화면. GUI 작업 전에 브라우저로 열어볼 것 |

문서의 역할은 서로 다르다. `ARCHITECTURE.md`가 **알고 미룬 것**, `DEFECTS.md`가
**모르고 남은 것**을 기록하며, `PHASE_1_5.md`는 다음 구현에 들어가기 위한 작업 범위와
완료 조건을 고정한다.
