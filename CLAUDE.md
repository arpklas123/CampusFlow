# CLAUDE.md

## 자료 출처 기록

- 문헌·공식 문서·외부 데이터·모델을 조사하거나 구현·설계에 참고하면 같은 작업에서 `docs/SOURCES.md`를 갱신한다. 기존 자료의 해석·적용 범위·확인 상태가 바뀐 경우에도 수정한다.
- 자료명·저자 또는 제공 기관·발행 연도/기준일·원문 URL 또는 보관 파일·확인일·적용한 코드/데이터/문서·적용 범위와 한계를 기록한다. 필요한 정보가 없으면 미확인으로 남기고 추정해서 채우지 않는다.
- 공식 자료, 파생·합성 데이터, 문헌 참고, 사용자 결정·임시가정을 구분한다. 원문 확인과 서지정보만 확인한 경우를 구분하고, 출처나 근거가 모호하면 무엇이 불명확한지 명시한다.
- 문헌의 개념을 참고한 사실을 프로젝트 수치의 검증 근거로 확대하지 않는다. 조사만 한 자료와 실제 구현에 적용한 자료를 구분하며, 출처가 바뀌면 관련 상세 조사 문서·설정의 근거도 함께 맞춘다.

## 브랜치와 PR 대상 (2026-11-11)

- 개발 통합 브랜치는 `develop`이다. 새 작업 브랜치는 최신 `origin/develop`에서 만든다.
- 기능·버그 수정·데이터·문서 작업 PR의 기본 대상(base)은 `develop`으로 지정한다. PR 생성 전 대상 브랜치를 확인한다.
- 작업 결과는 리뷰와 필요한 검증을 거쳐 `develop`에 통합한다. 커밋·푸시·머지는 사용자가 요청한 범위에서만 수행한다.
- `main`은 배포·안정 버전 브랜치로 유지한다. `develop`에서 `main`으로의 반영은 사용자가 명시적으로 요청했을 때만 진행한다.
- 기존 PR의 대상 변경이나 예외적인 `main` 직접 반영도 사용자 지시에 따른다. 기존 작업 브랜치나 미커밋 변경을 임의로 이동·초기화하지 않는다.

## 엘리베이터 평균 대기 모델 (2026-11-02)

호기별 입력은 `data/elevator_scenario.csv`다. 조사 20대 중 13대는 2026-11-04 사용자 승인 임시가정
(평균 대기 30초·문 개폐 및 승하차 8초·층고 4m·등록범위와 앱 등록층 교집합 전층 정차)으로 활성이다.
원화관 2대·이공학관-2 1대·단일 층 시설 4대는 비활성이다. 사용자 결정 없이 미확정 값을 0이나 추정 기본값으로 채우지 않는다.
병렬 간선은 선택한 Link 객체로 보존하고, 학생 속도별 시간 경로 캐시는 생성 때 완성한다.
승강장 대기는 이동 상태의 하위 집계이며 객실 이용 수요와 중복 계상하지 않는다.
평균 대기 모델의 정원은 참고 사양이다. 실제 배차·만원 미탑승·객실 점유율을 구현했다고 표시하지 않는다.
현재 테스트는 17묶음이다. 상세 입력·가정·제약은 `docs/ELEVATOR_MODEL.md`를 따른다.

이 파일은 Claude Code가 이 저장소에서 작업할 때 참고하는 가이드다.

공통 작업 지침은 `AGENTS.md`, 상세 설계는 `docs/ARCHITECTURE.md`, 결함 이력은 `docs/DEFECTS.md`를 함께 읽는다. 규칙이나 검증 절차가 바뀌면 `AGENTS.md`와 이 파일을 같이 갱신한다.

## 생활관 표시명 (2026-11-04, PR #68 수정안 구현)

`data/dorm_display_names.csv`는 화면용 번호와 근거만 관리한다. 장소명·건물/층 ID,
경로·학생 출발지·수용 인원은 바꾸지 않는다. `data/dorms.csv`의 `place`는 이번 작업에서
채우지 않는다. 파일 또는 개별 대응이 없으면 기존 이름을 쓴다. 화면에서는
`Place.getDisplayName()` / `CampusLayout.displayName()` / `linkDisplayName()`을 쓰고,
참조 키에는 기존 이름을 쓴다. Export는 `layout.places[].label`만 추가한다.

## 보행 병목 시나리오 업데이트 (2026-10-29, #58)

앱과 Export는 `data/walk_scenario.csv`의 폭·처리율·근거·시간창으로 결정론적 점 대기 모델을 사용한다.
기본 폭 3m·단위 폭당 1명/초는 현장 미검증 가정이며 논문의 권장값이 아니다.
밀도는 간선 내부 이동만, 진입 대기는 노드에 별도 집계하되 이동 상태에 포함한다.
수요/용량 > 1은 병목 예상, 대기 발생은 예측 정체, 용량 자료 누락은 미정이다.
입장 용량은 WALK 양방향 공유이며 `Link.capacity`(동시 점유, WALK=0)와 구분한다.
늦은 도착은 후속 이동에 반영한다. 모델은 생성 후 읽기 전용이며 임의 시점·동시 조회를 유지한다.
현재 테스트는 **17묶음**이다. 상세 기준·근거·제약은 [병목 모델](docs/BOTTLENECK_MODEL.md)을 따른다.

## 실외 보행로 업데이트 (2026-10-29)

실제 장소 32곳 + 합류점 35곳 + 대표 진입점 11곳 = 장소 레코드 78개,
PR #54 통합 후 경로 노드 115개, 간선 127개(계단 37·보도 90), 강의층 48개, 학생 8,826명이다.
`JUNCTION` / `ENTRANCE`는 정원 0인 실외 경로 노드이며 강의동·층 집계에서 제외한다.
`campus_walks.csv`의 선택적 `via` 열은 `x:y;x:y` 꺾임점이다. 합류점은 별도 노드로 등록한다.
지도와 목업은 실제 Link 점유를 같은 형상에 표시한다. 자유 이동 기준선은 고정 인원 색, 시나리오는 별도 병목 상태 색을 사용한다.
보도 용량은 계속 0(미정), 지도 위치와 출입구는 근사값이다. 세부 근거·한계는 [보행로 설계](docs/WALK_NETWORK.md)를 따른다.
보행망만 반영한 당시 테스트는 14묶음이었다. 기존 2026-09-09의 13묶음 결과는 당시 이력으로 보존한다.

## 프로젝트 개요

시간표 데이터로 캠퍼스 인원 이동을 재현하고 건물·통로별 혼잡도와 병목 구간을 찾는 Java Swing 데스크톱 시뮬레이터.

**핵심 제약: 외부 의존성이 없다.** JDK 표준 라이브러리만 사용하고 빌드 도구(Maven/Gradle)도 쓰지 않는다. 라이브러리를 추가하기 전에 반드시 사용자에게 확인할 것.

## 빌드 · 실행

```bat
run.bat          :: Windows — out/ 삭제 후 전체 컴파일 + 실행
```
```bash
./run.sh         # macOS/Linux — 동일
```

컴파일만 확인할 때 (PowerShell):

```powershell
javac -encoding UTF-8 -d out @(Get-ChildItem -Recurse src -Filter *.java | ForEach-Object { $_.FullName })
```

주의할 점:

- **`-encoding UTF-8`은 필수다.** 소스에 한글 문자열이 많아 빠뜨리면 깨지거나 컴파일이 실패한다.
- PowerShell에서는 위처럼 파일 경로 배열을 직접 넘기면 BOM이나 한글 경로의 ASCII 손실을 피할 수 있다.
- **실행은 프로젝트 루트에서.** `Main`이 `data/generated`를 상대 경로로 읽는다. 인자로 다른 경로를 줄 수도 있다.
- GUI는 헤드리스에서 못 띄우지만, 아래 점검용 진입점은 콘솔에서 돌아간다.

## 검증

```powershell
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
java -cp out campusflow.Verify
```

`campusflow.Verify`가 GUI 없이 전수 데이터를 로드하고 확인한다 — 로딩 시간, 그래프 규모, **순수성**(같은 시각 두 번 계산 시 동일), **되감기**(앞으로 갔다 돌아와도 동일), 대표 시점의 혼잡도와 병목, 틱당 계산 시간.

**코드를 고쳤으면 이걸 돌려볼 것.** 컴파일만으로는 잡히지 않는 회귀가 여기서 걸린다.

## 테스트

```bat
run-tests.bat        :: Windows
```
```bash
./run-tests.sh       # macOS/Linux
```

`campusflow.test.TestRunner`가 묶음 17개를 돌린다. 무의존성 원칙 때문에 JUnit을 못 써서 `main()` 기반 자체 러너다 (이슈 #13). 실패가 있으면 **종료 코드 1**로 끝난다. 헤드리스 환경에서는 JFrame 검사를 생략하고 JPanel 그리기 검사는 유지한다.

| 묶음 | 대상 |
|---|---|
| `ScheduleTest` | `parseTime` / `formatTime`, 하루 전 구간 왕복 |
| `CongestionTest` | 임계값 경계 0.50 / 0.80, **용량 0 방어** |
| `CsvTest` | `DataLoader.splitCsvLine` 인용부호·쉼표 |
| `RouteTest` | Dijkstra 최단 경로, 경로 없음, 같은 노드, null |
| `FloorRuleTest` | 호수 → 층 규칙을 `rooms.csv` **전수 대조** |
| `IntegrityTest` | 참조 무결성, 그래프 연결성 |
| `RegressionTest` | 추출 산출물 고정값, 순수성, 되감기 |
| `LoaderFailureTest` | 잘린 행·잘못된 값·참조·중복 등록·파일 없음 |
| `InvariantTest` | 이동 시간·인원 상한·경로 |
| `ConcurrencyTest` | 경로 캐시 동시 조회 |
| `BoundaryTest` | 다섯 갈래 배치·체류·이동 경계·점유 합산 |
| `ModelSafetyTest` | 등록 무결성·JSON 문자열·검사 횟수 |
| `ElevatorTest` | ?? ????? ????? ????????? |
| `WalkQueueTest` | 시나리오 로딩·합류/양방향 대기·인원 보존·지연·보고서 |
| `ElevatorTest` | 호기 입력·속도별 수단 선택·평균 대기·보존·보고서·그리기 |
| `WalkNetworkTest` | 실외 합류·지도 대응·형상·인원 보존 |
| `DormDisplayNameTest` | 생활관 번호·폴백·CSV 오류·원래 ID·지도와 통계 표시 |
| `GuiStateTest` | 층 화면 높이·중복 워커·정방향/역방향 시간 경계 |

주의할 점:

- **데이터를 읽는 묶음이 있어 프로젝트 루트에서 실행해야 한다.**
- 층 판별 규칙은 `tools/extract.py`(Python)에 있고 런타임 Java에는 없다. `FloorRuleTest`가 규칙을 한 번 더 적어 두고 산출물과 대조하는 구조라, **추출 쪽 규칙을 고치면 이쪽도 같이 고쳐야 한다.** 어긋나면 걸리도록 일부러 이렇게 뒀다.
- `RegressionTest`의 고정값이 깨졌다고 무조건 버그는 아니다. 의도한 변경이면 값을 갱신하고 **이유를 커밋 메시지에 남길 것.**
- 첫 실패에서 멈추지 않는다. 한 번 돌려 깨진 곳을 전부 보는 편이 데이터 회귀에 낫기 때문이다.
- `same` / `near` / `truth` / `fail`은 검사 한 건을 센다. `counted`로 이미 센 검사의 진단이나 출력 제한 요약은 `recordFailure`를 사용한다.

## 구조

```
src/campusflow/
├─ Main.java        진입점. EDT에서 로드 → 엔진 생성 → 프레임 표시
├─ Verify.java      헤드리스 점검용 진입점
├─ model/           도메인. 아무것도 의존하지 않음. 전부 불변
│   Campus  Building  Floor  Link  LinkType
│   Student  TimeTable  Schedule  Days  CongestionLevel
├─ algorithm/       RouteFinder — 거리 가중 Dijkstra + 출발지별 경로 캐시
├─ simulation/      SimulationEngine  Occupancy  SimulationSnapshot  CongestionAnalyzer
├─ io/              DataLoader (CSV 읽기), ReportGenerator (CSV 쓰기), Json (문자열 인용)
├─ gui/             Theme (색·서체)
│   CampusFlowFrame   창 셸 — 뷰 전환, 요일 탭, 재생 컨트롤
│   TimelinePanel     1분 단위 스크러버 (면적=수업+대기, 선=이동)
│   CampusMapPanel    건물 뷰 — 캠퍼스 지도, 이동 곡선
│   FloorStackPanel   층 뷰 — 건물 그리드 / 층 상세
│   StatsPanel        우측 요약
└─ test/            TestRunner 진입점, TestSuite/Assertions 규약
    ScheduleTest  CongestionTest  CsvTest  RouteTest
    FloorRuleTest  IntegrityTest  RegressionTest
    LoaderFailureTest  InvariantTest  ConcurrencyTest
    BoundaryTest  ModelSafetyTest  GuiStateTest
```

의존 방향은 `gui → simulation → algorithm → model`, `io → model` **단방향**이다. 이 방향을 역행하는 import를 넣지 말 것. `test`는 예외로 전부에 의존하지만 **아무것도 `test`에 의존하지 않는다** — 잎으로만 둘 것.

**노드는 `Floor`다.** `Building`은 층을 담는 그릇이자 지도 좌표의 보유자일 뿐 시뮬레이션 노드가 아니다. 건물 단위 수치가 필요하면 소속 층을 합산해서 얻는다.

**조회 중 가변 상태는 `Occupancy` 하나뿐이다.** 대기 시나리오는 생성 중 이벤트를 계산한 후 불변 기록으로 보관한다. 모델은 전부 불변이고 인원을 들고 있지 않다. 그래서 `SimulationEngine.snapshotAt(day, minutes)`가 순수 함수이고, 스냅샷 여러 개를 나란히 놓고 비교할 수 있다. **모델에 가변 필드를 다시 넣지 말 것** — 되감기와 임의 시점 조회가 바로 깨진다.

상세한 데이터 흐름과 설계 배경은 `docs/ARCHITECTURE.md`에 있다. 구조를 바꾸는 작업을 할 때는 먼저 읽을 것.

**결함 이력은 `docs/DEFECTS.md`에 있다.** 1~4는 앞선 수정, 5~9는 2026-09-09 후속 수정으로 해소했다. 최초 재현 기록은 삭제하지 않고 보존했으므로 현재 상태는 문서 상단과 각 절의 해소 기록을 읽는다. 테스트 13/13, 71,139개 검사와 `Verify`를 확인했다. 새 결함을 발견하면 별도로 추가한다. 보행로 용량·생활관 대응 등 결정 대기 항목은 여전히 남아 있다.

## 코드 컨벤션

기존 코드 스타일을 따를 것:

- **람다 / 스트림을 쓰지 않는다.** 콜백과 `Comparator`는 전부 익명 내부 클래스로 되어 있다 (Java 5 스타일). 이 일관성을 유지할 것.
- **제네릭 다이아몬드 연산자를 쓰지 않는다.** `new ArrayList<Building>()` 형태로 타입을 명시한다.
- 필드는 가능한 한 `final`, getter만 노출하고 setter는 꼭 필요한 곳에만.
- 컬렉션 getter는 `Collections.unmodifiableXxx()`로 감싸서 반환한다.
- **사용자 노출 문자열은 한글.** 예외 메시지, GUI 라벨, 로그 모두.
- 클래스명·메서드명·변수명은 영어. 축약하지 않는다 (`currentTimeMinutes`, `destinationBuildingName`).
- 시각은 **자정 기준 분 단위 `int`**로 다룬다. 변환은 `Schedule.parseTime()` / `Schedule.formatTime()`만 쓴다.

## 데이터

**런타임 입력은 `data/generated/`의 CSV 6종**이다 — `buildings`, `floors`, `rooms`, `links`, `students`, `timetable`. 포맷은 `README.md` 참고.

- 이 CSV들은 `tools/extract.py`가 xlsx 원본에서 뽑아 커밋해 둔 **산출물**이다. 손으로 고치지 말고 스크립트를 고쳐 재생성할 것.
- `data/`의 xlsx 3종은 **런타임이 읽지 않는다.** 순수 JDK로 xlsx를 못 읽기 때문. **Apache POI를 본체에 넣지 말 것.**
- 구 샘플 데이터(`data/buildings.csv`, `paths.csv` 등)는 전환 완료로 제거되었다.

## 층 단위 데이터 규칙

설계 전문은 `docs/ARCHITECTURE.md §5`. 작업 전에 알아야 할 사실:

- **층 판별 규칙: 강의실 호수의 첫 숫자가 층이다.** `본관 619` → 6층, `공학 306A` → 3층(`A`는 분할 강의실 접미사), `인문 B129` → 지하1층, `자연 B205` → 지하2층. 실 데이터 전체에서 예외 없음.
- **층 정원 = 그 층 강의실 정원의 합.** 강의실 정원은 `제한인원`, `없음`(279건)이면 `수강인원현황.계`로 폴백. 조인 키는 `교과목번호 + 분반`. 한 강의실을 여러 강좌가 쓰면 최대값을 쓴다.
- **이동 없음 처리 대상**: 온라인 단독·원격·강의실 없음. 합성 배정 5,022건은 대면 이동을 만들지 않는다. 혼합 수업에서는 대면 교시만 남긴다.
- **`상담지도`·`영성생활지도` 등 비강의 과목은 정원 산출에서 제외한다.** 지도에 없는 비강의 과목 강의실은 새 건물·층 노드를 만들지 않는다.
- **`synthetic_student_timetables.xlsx`는 `data/simulation_source/`에서 만든 산출물이다.** `학생`·`수강배정` 시트에 8,826명·46,968개 과목 신청이 있다. 원천 CSV의 `세부전공`은 엑셀의 `가상세부전공` 열로 보존한다. 자격 회귀 검사는 `python tools/test_simulation_eligibility.py`로 실행하며, 재생성 순서는 해당 폴더 README를 따른다.
- **교시 → 시각 매핑은 `data/periods.csv`로 외부화돼 있다. 코드에 상수로 박지 말 것.** 1교시 09:30-10:20 기준, 50분 수업 + 10분 휴식(60분 주기). 0교시는 09:00-09:30.
- **하루 시간대는 데이터에서 계산한다.** `SimulationEngine`이 로드된 시간표의 최소 시작·최대 종료로 현재 09:13~22:20을 잡는다. 시작은 가장 이른 수업(09:30)에서 **가장 오래 걸리는 등교(17분)만큼** 당긴 값이다. 상수로 박지 말 것.
- 현재 데이터 규모는 장소 78개 / 경로 노드 115개(강의동 48 + 비강의 21 + 실외 46) / 간선 127개(계단 37 + 보도 90) / 학생 8,826명 / 대면 수업 구간 52,007행이다. 고정값은 `RegressionTest`가 들고 있다.

### 캠퍼스 배치

건물 위치와 보행로는 **선문대 장애학생 안전보행지도**에서 읽어 `data/campus_places.csv` / `data/campus_walks.csv` 에 넣었다. **손으로 관리하는 파일이며 산출물이 아니다.**

좌표는 지도 이미지 픽셀 기준이고 **미터 환산 축척은 1픽셀 = 1.1063m**다. 브이월드 POI의 실좌표와 짝지어 2D 유사변환을 적합해 얻었다 (`MapApi/campus_scale.py`, 대응점 8쌍, RMS 잔차 16.5m). 축척 상수는 `tools/extract.py`의 `PIXEL_TO_METER`에 있고 근거는 그 주석에 적혀 있다. **다시 재지 말고 그 값을 쓸 것.**

Swing(`CampusMapPanel`)과 목업이 **같은 파일을 읽는다.** 어느 한쪽에 좌표를 하드코딩하지 말 것 — 배치가 갈라진다.

- 데이터의 건물명 ↔ 지도상 명칭이 다르다: `본관`=대학본관, `학군`=학군단(ROTC), `야외`=운동장(서), `산학`=산학협력관(지도의 `글로컬산학협력관`이 **아님**).
- 생활관·편의시설·셔틀 정류장·교문도 **전부 그래프 노드다** (이슈 #14). 다만 층 뷰로 내려갈 것이 없어 지도에서 클릭 대상은 아니다 — `CampusMapPanel.findBuildingAt()`이 `isLecture()`로 거른다.

### 도구

```bash
python tools/extract.py         # xlsx 3종 → data/generated/ CSV 6종
java -cp out campusflow.Export  # 엔진 → build/simdata.json (1분 단위 전체)
python tools/build_mockup.py    # simdata.json → docs/mockup.html (화면 설계 목업)
python tools/build_spec.py      # data/generated → docs/design-spec.html (설계서)
python tools/peek_xlsx.py       # xlsx 원본을 콘솔에서 확인 (인자 없으면 시트 목록)
```

**xlsx 원본은 편집기로 열지 말 것.** zip 압축이라 바이너리가 쏟아진다. 내용을 봐야 하면 `tools/peek_xlsx.py`를 쓴다 — 시트 목록, 표 형태 미리보기, `--csv` 로 뽑아내기까지 된다.

**목업은 수치를 계산하지 않는다.** `campusflow.Export`가 엔진으로 뽑은 값을 끼워넣기만 한다. 목업에 자체 계산 로직을 넣지 말 것 — 그렇게 했다가 엔진과 수치가 어긋난 적이 있다.

`docs/mockup.html`은 **구현 목표 화면**이다. GUI 작업 전에 반드시 브라우저로 열어볼 것. 직접 편집하지 말고 `tools/mockup_template.html`을 고친 뒤 재생성한다.

- `tools/xlsx_reader.py`가 `zipfile` + `ElementTree`만으로 xlsx를 읽는다. Java 앱과 `tools/extract.py`에는 openpyxl / pandas를 도입하지 말 것. 선택적 `tools/simulate_sunmoon_2026_2.py`와 `tools/build_synthetic_workbook.py`만 `requirements-simulation.txt`의 공개 Python 패키지를 사용한다.
- 산출물은 `data/generated/`에 **커밋한다.** 런타임은 여기서만 읽는다.
- 노드 id 형식은 `{건물명}-{층}F` — `본관-3F`, `인문-B1F`, `자연-B2F`.

**후속 결정 대기 — 임의로 정하지 말 것:**

| 항목 | 상태 | 이슈 |
|---|---|---|
| 보행로 통행 용량 | 거리 축척은 확정(1.1063 m/px), `WALK` 간선 90개 생성됨. **용량만 미정이라 `capacity 0`으로 두었고 보도는 병목 판정에서 빠진다** | #8 |
| 보행로 형상 | 합류망과 꺾임점 90구간을 반영했다. **실측·출입구·통행 가능 여부의 정밀 확인은 대기** (`docs/WALK_NETWORK.md`) | #8 |
| 계단 용량의 정의 | `links.csv`의 40은 '동시 점유' 기준. 통과량 기준으로 볼지 결정 필요 | #9 |
| 생활관 동 번호 ↔ 지도 건물 | 수용 인원은 확보(2,460명). **어느 동이 지도의 어느 건물인지 미확인**이라 8개 동 균등 배분 중 | #14 |
| 통학생 진입 지점 배분 | 교문 2곳·정류장 3곳에 **균등 배분**한다. 셔틀 배차 자료가 없어 정한 가정값 | #14 |
| 엘리베이터 | 평균 대기 모델·호기 입력 구현. 정차 층·시간 가정 확정 후 활성화. 실제 배차는 후속 범위 | #62 |

작업은 **커밋을 잘게 나눈다.** 한 번에 전부 바꾸지 말 것.

## 작업 시 알아둘 것

**설정값이 흩어져 있다.**

| 값 | 위치 |
|---|---|
| 혼잡도 임계값 (0.50 / 0.80) | `CongestionAnalyzer` |
| 이동 시작 가능 시점 (수업 10분 전) | `SimulationEngine.MOVE_WINDOW_MINUTES` |
| 출발 분산 폭 (3분) | `SimulationEngine.DEPARTURE_SPREAD_MINUTES` |
| 수업 후 머무는 시간 (5분) | `SimulationEngine.LINGER_MINUTES` |
| 틱 간격 (1분) | `CampusFlowFrame.STEP_MINUTES` |
| 타이머 주기 (200ms ÷ 배속) | `CampusFlowFrame`의 `Timer` 생성자 |
| 화면 색·서체 | `gui/Theme` — 값이 `docs/mockup.html` 과 같아야 한다 |
| 재생 배속 | `CampusFlowFrame.SPEEDS` |
| 계단 거리·용량·개수 | `tools/extract.py`의 `STAIR_DISTANCE` / `STAIR_CAPACITY` / `STAIRS_PER_BUILDING` |
| 거리 축척·보도 용량 | `tools/extract.py`의 `PIXEL_TO_METER` / `WALK_CAPACITY` |
| 통학생 진입 지점 | `tools/extract.py`의 `COMMUTER_ENTRANCES` |
| 생활관 수용 인원 | `data/dorms.csv` (수기 관리) |

설정 외부화는 아직 안 되어 있다 (`docs/ARCHITECTURE.md §6` 3단계).

**인원 배치는 다섯 갈래다.** 수업 중(강의 층) / 출발 전(직전 강의 층) / 이동 중(간선) / 도착 후 대기(다음 강의 층) / 그 외(미계상). 앞의 넷이 이어져 있어야 층 인원이 쉬는시간에 끊기지 않는다. **수업 중일 때만 세는 식으로 되돌리지 말 것.**

**층 점유율이 100%를 넘을 수 있다.** 대기 인원은 복도에 있는데 분모는 좌석 수다. 오류가 아니라 복도 혼잡 신호다. 이걸 버그로 보고 상한을 씌우지 말 것.

**정원 0은 정상 입력이다.** 현재 강의동에는 해당 층이 남아 있지 않지만 비강의 노드는 정원 0이며, 후속 시간표에서 강의동의 정원 0인 층도 생길 수 있다. `CongestionAnalyzer.getRatio()`가 나눗셈을 방어한다.

**층 그래프는 하나로 이어져 있다.** 현재 경로 노드 115개 전부가 한 연결 요소다. `본관-3F → 공학-5F`가 계단 → 도보 → 계단으로 나온다. `campusflow.Verify`가 이걸 확인한다.

**보도 간선의 `capacity`는 0이다 — '용량 미정'이라는 뜻.** 정원 0인 층과 같은 취급이라 `getRatio()`가 `0.0`을 돌려주고 병목 판정에서 빠진다. 나누기 전에 반드시 확인할 것 — `Verify`가 이걸 안 하다가 `9223372036854775807%`를 찍은 적이 있다. 임의로 값을 채워 넣지 말 것 (#8). 별도 시나리오 처리율은 위 #58 기준에 따라 출처를 명시한다.

**노드는 강의동만이 아니다.** 캠퍼스의 32개 장소가 전부 그래프 노드다 — 강의동 11 · 생활관 8 · 편의시설 6 · 정류장 3 · 교문 2 · 운동장 2. 생활관·정류장·교문은 학생이 출발하는 지점이고, 시설·운동장도 진입로 끝에 두며, 공용 길의 분기는 별도 실외 합류점에서 처리한다. **비강의 노드는 층이 하나뿐이고 정원이 0이다.** 강의동만 대상으로 해야 하는 계산은 `Building.isLecture()`로 거를 것 — 층 뷰 그리드와 층 혼잡도 집계가 그렇게 하고 있다.

**학생 출발 지점은 생활관 또는 캠퍼스 진입 지점이다.** 합성 원본에서 기숙사생 2,460명(8,826명의 27.9%)과 통학생 6,366명이 정해져 있다. 통학생의 교문·정류장 출발지는 학번 CRC32로 결정한다 — **파이썬 내장 `hash()`는 실행마다 값이 달라지므로 쓰지 말 것.**

**생활관 동 번호 ↔ 지도 건물 대응은 아직 미확인이다.** `data/dorms.csv`의 `place` 열이 비어 있어 지도상 위치만 8개 생활관에 균등 배분한다. 숫자 동별 인원·성별은 합성 원본에서 정확히 검증한다. 103동(792명)·104동(656명)의 실제 위치가 등교 병목을 크게 바꿀 수 있다. 확인되면 `place`를 모두 채우고 재추출한다.

**계단 수는 실측 반영되어 있다.** 선문대는 본관만 계단 2개이고 나머지 10개 건물은 하나다. `tools/extract.py`의 `STAIRS_PER_BUILDING` 참고. 간선을 늘리지 않고 용량에 곱하는 방식이다.

**엘리베이터는 2차 구현이다.** 1차 개발 범위에 넣지 말 것.

**출발 시각은 소요 시간에서 역산한다.** `departure = max(직전수업종료, min(이동창, 수업시작 − 소요))`. 이동 창을 고정으로 쓰면 먼 곳에서 오는 학생이 도착하지 못한 채 강의실로 계상된다 (`docs/DEFECTS.md` 결함 4). **늦출 여유가 없을 때는 출발이 앞으로 흩어진다** — 안 그러면 전원이 같은 순간에 도착해 계단 부하가 3배로 부푼다.

**`RouteFinder`는 생성 시점에 굳는다.** 두 캐시를 생성자에서 전부 계산하고 `unmodifiableMap`으로 감싼다. **조회가 내부 상태를 바꾸면 안 된다** — 지연 채움이던 시절 EDT와 `SwingWorker`가 같은 `HashMap`에 동시에 써서 순수성이 깨졌다 (`docs/DEFECTS.md` 결함 1).

**시뮬레이션에 난수를 넣지 말 것.** 출발 시각 분산은 학번 해시에서 결정적으로 뽑는다. 난수를 쓰면 순수성이 깨져 되감기와 임의 시점 조회가 무너진다.

**하루 추이 계산은 배경 스레드에서.** 810분을 1분 단위로 훑으면 2초 가까이 걸린다. `CampusFlowFrame`이 `SwingWorker`로 계산하고 요일별로 캐시한다. EDT에서 직접 돌리지 말 것.

**Swing은 EDT에서만.** `Main`이 `SwingUtilities.invokeLater()`로 시작한다. 백그라운드 작업을 추가한다면 UI 갱신은 EDT로 되돌릴 것.

**시간 커서는 GUI만 관리한다.** 엔진은 `snapshotAt`으로 조회한다. 제거된 `advance` / `snapshot` / `moveTo`를 다시 도입하지 않는다. GUI는 하루 끝 정각을 포함하고 그 다음 분에 다음 요일로 넘어간다.

**동일 요일의 배경 계산은 하나만 실행한다.** `pendingSeries`와 캐시는 EDT에서만 접근하고 완료·실패 모두 진행 상태를 해제한다. 다른 요일의 실패 메시지가 현재 화면을 덮지 않도록 한다.

**그리기 중에는 레이아웃을 바꾸지 않는다.** 층 화면 높이는 크기·선택 변경 때 계산한다. 지도 최대 정원은 로딩된 모델로 생성 시 한 번 구한다.

**등록 객체 동일성을 지킨다.** `Campus`는 건물 ID·이름과 층 ID 중복을 변경 전에 거부한다. 간선은 등록된 층 인스턴스를 참조한다. `Floor` / `Link`에 ID 기반 `equals/hashCode`를 무심코 넣으면 병렬 간선이나 다른 그래프의 객체가 합쳐질 수 있다. 층 라벨은 생성 시 검증하고 숫자 변환은 한 번만 한다.

**JSON 문자열은 `Json.quote`를 거친다.** 따옴표·역슬래시·제어문자·서로게이트를 처리한다. CSV 이스케이프와 혼용하지 않는다. CSV 모델 검증 오류에는 파일명과 행 번호를 유지한다.

## Git

- private 저장소. 개발 작업의 기준과 PR 기본 대상은 `develop`이다. `main`은 배포·안정 버전 브랜치이며 반영은 사용자 명시 요청에 따른다.
- `out/`, `reports/`, `sources.txt`, `*.class`는 `.gitignore` 대상 — 커밋하지 말 것.
- 커밋 메시지는 한글로 작성되어 있다.

## 합성 수강 자격 보정

가상 세부전공은 원천 재적 자료의 실측값이 아니다. 개설 전공별 완료 인원 비중과 학번 CRC32로 배분하며 가정과 근거를 원천 보고서에 남긴다. 학군후보생 자격은 유학생 여부로 대체하지 않는다. 원천 또는 생성 규칙 변경 시 `python tools/test_simulation_eligibility.py`를 실행하고 합성 엑셀·앱 CSV·회귀 기준·현재 수치 문서를 함께 갱신한다.
