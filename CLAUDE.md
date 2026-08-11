# CLAUDE.md

이 파일은 Claude Code가 이 저장소에서 작업할 때 참고하는 가이드다.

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
(Get-ChildItem -Recurse src -Filter *.java | ForEach-Object { $_.FullName }) | Set-Content "$env:TEMP\cf_sources.txt" -Encoding ascii
javac -encoding UTF-8 -d out "@$env:TEMP\cf_sources.txt"
```

주의할 점:

- **`-encoding UTF-8`은 필수다.** 소스에 한글 문자열이 많아 빠뜨리면 깨지거나 컴파일이 실패한다.
- **PowerShell의 `>` 리다이렉션으로 sources 목록을 만들지 말 것.** UTF-8 BOM이 붙어 `javac`가 `error: Invalid filename: ?C:\...`로 실패한다. `Set-Content -Encoding ascii`를 쓸 것.
- **실행은 프로젝트 루트에서.** `Main`이 `new File("data")`로 상대 경로를 쓴다.
- **GUI 앱이라 헤드리스 환경에서 실행 불가.** 검증은 컴파일까지만 하고, 실제 실행이 필요하면 사용자에게 요청할 것.

## 테스트

테스트가 없다. 테스트를 추가한다면 무의존성 원칙 때문에 JUnit을 바로 끌어올 수 없다 — 방식을 사용자와 먼저 합의할 것 (`docs/ARCHITECTURE.md` 5단계 참고).

순수 로직이라 GUI 없이 검증 가능한 대상: `RouteFinder`, `Schedule.parseTime/formatTime`, `CongestionAnalyzer`, `DataLoader.splitCsvLine`.

## 구조

```
src/campusflow/
├─ Main.java        진입점. EDT에서 로드 → 엔진 생성 → 프레임 표시
├─ model/           도메인. 아무것도 의존하지 않음
├─ algorithm/       RouteFinder — 거리 가중 Dijkstra
├─ simulation/      SimulationEngine, CongestionAnalyzer, SimulationResult
├─ io/              DataLoader (CSV 읽기), ReportGenerator (CSV 쓰기)
└─ gui/             CampusFlowFrame (컨트롤·로그), CampusMapPanel (지도 렌더링)
```

의존 방향은 `gui → simulation → algorithm → model`, `io → model` **단방향**이다. 이 방향을 역행하는 import를 넣지 말 것.

상세한 데이터 흐름과 설계 배경은 `docs/ARCHITECTURE.md`에 있다. 구조를 바꾸는 작업을 할 때는 먼저 읽을 것.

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

`data/`의 CSV 4종이 입력이다. 포맷은 `README.md` 참고.

- 좌표 `x`, `y`는 지도 패널의 **픽셀 좌표** (760×480 기준). 건물을 추가하면 이 범위 안에 넣을 것.
- `paths.csv`는 건물을 **이름**으로 참조한다. 이름이 틀리면 로딩 시 예외.
- `data/`의 xlsx 3종은 **어떤 코드도 읽지 않는다.** 순수 JDK로 xlsx를 못 읽기 때문. 연결은 `tools/`의 변환 스크립트로 CSV를 뽑아 커밋하는 방식으로 한다. **Apache POI를 본체에 넣지 말 것.**

## 진행 중인 전환 — 층 단위 세분화

건물 노드 → **층 노드**로 내리고, 샘플 데이터를 실 강의 데이터로 교체하는 작업이 진행 중이다. 설계 전문은 `docs/ARCHITECTURE.md §5`.

작업 전에 알아야 할 사실:

- **층 판별 규칙: 강의실 호수의 첫 숫자가 층이다.** `본관 619` → 6층, `공학 306A` → 3층(`A`는 분할 강의실 접미사), `인문 B129` → 지하1층, `자연 B205` → 지하2층. 실 데이터 전체에서 예외 없음.
- **층 정원 = 그 층 강의실 정원의 합.** 강의실 정원은 `제한인원`, `없음`(315건)이면 `수강인원현황.계`로 폴백. 조인 키는 `교과목번호 + 분반`. 한 강의실을 여러 강좌가 쓰면 최대값을 쓴다.
- **이동 없음 처리 대상**: `원격수업(녹화)`, `강의실없음`, 빈칸. 온라인 배정 6,744건도 제외.
- **`상담지도` 등 비강의 과목은 정원 산출에서 제외한다.** 지도교수 상담 배정이라 이동이 없는데 정원만 부풀렸다. 그 결과 본관 7·8·9층과 스포 3층은 **정원 0**이 되지만, 계단 연속성 때문에 **층 노드는 남긴다.**
- **`synthetic_student_timetables.xlsx`는 이미 완성된 산출물이다.** 재생성하지 말 것. `수강배정` 시트에 `수업시간`·`강의실`이 실 시간표와 조인된 상태로 들어있다.
- **교시 → 시각 매핑은 `data/periods.csv`로 외부화돼 있다. 코드에 상수로 박지 말 것.** 1교시 09:30-10:20 기준, 50분 수업 + 10분 휴식(60분 주기). 0교시는 09:00-09:30.
- **수업이 22:20까지 있다.** `SimulationEngine.DAY_END_MINUTES`가 18:00이라 야간 수업(9~13교시)이 범위 밖이다. 층 전환 시 함께 넓혀야 한다.
- 실 데이터 규모는 층 노드 51개 / 학생 8,096명 / 수업 배정 52,002행. 이 규모에서는 경로 캐싱과 `TimeTable` 벌크 로드가 필수다.

### 캠퍼스 배치

건물 위치와 보행로는 **선문대 장애학생 안전보행지도**에서 읽었다 (`docs/ARCHITECTURE.md §5.5`). 좌표는 지도 이미지 픽셀 기준이고 **미터 환산 축척은 미확정**이다.

- 데이터의 건물명 ↔ 지도상 명칭이 다르다: `본관`=대학본관, `학군`=학군단(ROTC), `야외`=운동장(서), `산학`=산학협력관(지도의 `글로컬산학협력관`이 **아님**).
- 생활관·편의시설·셔틀 정류장·교문은 **아직 그래프 노드가 아니다.** 목업에 좌표만 들어가 있다.

### 도구

```bash
python tools/extract.py         # xlsx 3종 → data/generated/ CSV 6종
python tools/build_mockup.py    # data/generated → docs/mockup.html (화면 설계 목업)
```

`docs/mockup.html`은 **구현 목표 화면**이다. GUI 작업 전에 반드시 브라우저로 열어볼 것. 직접 편집하지 말고 `tools/mockup_template.html`을 고친 뒤 재생성한다.

- `tools/xlsx_reader.py`가 `zipfile` + `ElementTree`만으로 xlsx를 읽는다. **openpyxl / pandas를 설치하거나 import하지 말 것** — 이 도구도 의존성 0을 유지한다.
- 산출물은 `data/generated/`에 **커밋한다.** 런타임은 여기서만 읽게 될 것이다.
- 기존 샘플 데이터(`data/buildings.csv`, `paths.csv`, `students.csv`, `timetable.csv`)는 `DataLoader` 전환(4단계) 전까지 **건드리지 말 것.** 지우면 현재 앱이 죽는다.
- 노드 id 형식은 `{건물명}-{층}F` — `본관-3F`, `인문-B1F`, `자연-B2F`.

**후속 결정 대기 — 임의로 정하지 말 것:**

| 항목 | 상태 |
|---|---|
| 거리 축척 (픽셀 → 미터) | 배치·보행로는 확보. 축척이 없어 `WALK` 간선 거리를 못 넣는다. 그전까지 층 그래프는 건물별 11개 조각으로 분리 |
| 생활관·정류장을 출발 노드로 | 하루 최대 이동량이 통째로 등교(4,217명)인데 출발지 없이 강의동 1층에서 발생 |
| 층간 이동 세분화 (엘리베이터 등) | 지금은 계단 단일 간선만. 거리 4m / 수용 40명도 임시값 |

작업은 **커밋을 잘게 나눈다.** 한 번에 전부 바꾸지 말 것.

## 작업 시 알아둘 것

**시뮬레이션이 상태를 가진다.** `SimulationEngine.simulateAt()`이 `student.setCurrentBuilding()`으로 학생 위치를 영구 변경한다. 같은 시각을 두 번 호출하면 결과가 다르다. 시간 되감기나 임의 시점 조회 기능을 추가하려면 이 구조를 먼저 손봐야 한다.

**이동 중 학생이 여러 건물에 중복 계상된다.** `markRoute()`가 경로상 모든 건물에 `addPeople(1)`을 한다. 건물 혼잡도 수치를 다루는 작업이라면 이걸 의도된 동작으로 착각하지 말 것.

**설정값이 흩어져 있다.**

| 값 | 위치 |
|---|---|
| 혼잡도 임계값 (0.50 / 0.80) | `CongestionAnalyzer` |
| 수업 준비 시간 (15분) | `SimulationEngine.CLASS_PREPARE_MINUTES` |
| 시뮬레이션 시간대 (09:00~18:00) | `SimulationEngine.DAY_START_MINUTES` / `DAY_END_MINUTES` |
| 틱 간격 (15분) | `CampusFlowFrame.STEP_MINUTES` |
| 타이머 주기 (1초) | `CampusFlowFrame`의 `Timer` 생성자 |
| 지도 색상 · 크기 | `CampusMapPanel` 상수, `toColor()` |

**성능 주의점.** `RouteFinder`가 학생마다 매 틱 Dijkstra를 새로 돌고, `TimeTable.addSchedule()`이 삽입할 때마다 전체 정렬을 한다. 학생 100명 규모에서는 문제없지만 대규모 데이터셋을 연결한다면 둘 다 먼저 손봐야 한다.

**Swing은 EDT에서만.** `Main`이 `SwingUtilities.invokeLater()`로 시작한다. 백그라운드 작업을 추가한다면 UI 갱신은 EDT로 되돌릴 것.

## Git

- 기본 브랜치는 `main`. private 저장소.
- `out/`, `reports/`, `sources.txt`, `*.class`는 `.gitignore` 대상 — 커밋하지 말 것.
- 커밋 메시지는 한글로 작성되어 있다.
