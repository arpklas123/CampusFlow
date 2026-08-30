# 1차 구현 결함 목록

1차 구현(층 노드 · 실 데이터 전환 · 캠퍼스 배치 · 출발 지점 도입까지)을 전수 검토해 정리한 결함 목록이다.

`docs/ARCHITECTURE.md §4 남은 한계`가 **알고 미룬 것**을 적는 곳이라면, 이 문서는 **모르고 남은 것**을 적는다. 설계 의도대로 동작하지 않거나, 의도는 있는데 그것을 지키는 장치가 없는 지점들이다.

## 검토 범위와 한계

- 대상: `src/campusflow` 전체 40개 파일 5,049줄, `data/generated` CSV 6종
- 방법: **정적 검토 + CSV 실데이터 대조.** 검토 환경에 JDK와 Python이 없어 `javac` · `campusflow.Verify` · `run-tests`를 **실행하지 못했다.** 따라서 아래 항목은 코드와 데이터를 읽어 도출한 것이며, 런타임으로 재현해 확인한 것이 아니다.
- 데이터로 확인한 사실: 시간표 요일은 월~토뿐이고 겹치는 수업 배정은 0건, 층 라벨은 `1`~`9`·`B1`·`B2`뿐, 보행 속도는 전원 1.3m/s 단일값, 시간표 없는 학생 0명, `WALK` 간선 46개 전부 `capacity 0`.

## 요약

| # | 결함 | 심각도 | 영역 |
|---|---|---|---|
| 1 | `RouteFinder` 캐시의 스레드 경쟁 — 순수성이 실제로 깨진다 | 심각 | `algorithm` · `gui` |
| 2 | CSV 이스케이프가 왕복하지 않는다 | 높음 | `io` |
| 3 | `DataLoader`가 망가진 행을 조용히 버린다 | 높음 | `io` |
| 4 | 통근 시간이 이동 창을 넘으면 학생이 순간이동한다 | 높음 | `simulation` |
| 5 | `advance()`가 죽은 코드인데 래핑 규칙이 하나 더 있다 | 중간 | `simulation` |
| 6 | `paintComponent` 안에서 `revalidate()`를 부른다 | 중간 | `gui` |
| 7 | 같은 요일에 배경 워커가 중복으로 뜬다 | 중간 | `gui` |
| 8 | 테스트 공백이 가장 어려운 로직에 뚫려 있다 | 중간 | `test` |
| 9 | 정리 수준 항목 10건 (문서 드리프트 3건은 이 커밋에서 해소) | 낮음 | 전역 |

---

## 1. `RouteFinder` 캐시의 스레드 경쟁 — 순수성이 실제로 깨진다

**심각도: 심각**

### 증상

같은 `(요일, 시각)`으로 계산한 결과가 달라질 수 있다. 이 프로젝트 전체가 딛고 선 순수성 가정이 무너지는 자리다.

### 위치

- `src/campusflow/algorithm/RouteFinder.java:86-107` — `previousByOrigin` / `distanceByOrigin`
- `src/campusflow/gui/CampusFlowFrame.java:340` (`refresh`) / `:362` (`requestSeries`)

### 원인

두 캐시가 평범한 `HashMap`이고 **지연 채움(lazy)** 인데, 두 스레드가 동시에 들어온다.

| 스레드 | 경로 |
|---|---|
| EDT | `CampusFlowFrame.refresh()` → `engine.snapshotAt()` → `planTransit` → `findRoute` → `resolve()` → **HashMap 쓰기** |
| 배경 (`SwingWorker`) | `requestSeries()` → `DaySeries.compute()` → 810회 `snapshotAt()` → **같은 HashMap 쓰기** |

겹치는 것이 예외적 상황이 아니라 **기본 동작**이다. 생성자가 `refresh()` 직후 `requestSeries()`를 부르고(`CampusFlowFrame.java:108-109`), 요일 버튼을 누를 때마다 워커가 새로 뜨는데 그 동안 재생 타이머는 계속 EDT에서 `snapshotAt`을 돌린다.

공유 가변 상태가 `RouteFinder` **하나뿐**이라 원인은 명확하다. 나머지는 모두 안전하다 — `Campus`는 로딩 후 불변, `Occupancy`는 스냅샷마다 새로 만드는 지역 객체, `CongestionAnalyzer`는 무상태다.

### 실패 양상

1. **잘못된 값** — `search()`가 만든 내부 맵이 안전하게 발행되지 않아, 읽는 쪽이 반쯤 초기화된 맵을 본다. `containsKey`가 `false`를 돌려주면 빈 경로가 되고, 그 학생은 `이동`이 아니라 `대기`로 세어진다. 예외가 나지 않으므로 **틀린 수치가 조용히 화면에 뜬다.**
2. **NPE** — 리사이즈 도중 `resolve()`가 `null`을 돌려주면 `previous.containsKey()`에서 터진다. 배경에서 터지면 "추이 계산 실패"로 삼켜지고(`CampusFlowFrame.java:387`), EDT에서 터지면 화면이 멈춘다.

### 왜 지금까지 안 걸렸나

`campusflow.Verify`도 `RegressionTest`도 **단일 스레드**다. 순수성 검사가 있지만 같은 스레드에서 두 번 부르는 형태라 이 경로를 절대 통과하지 않는다. `docs/ARCHITECTURE.md`에도 스레드 관련 서술이 한 줄도 없다.

### 제안

로딩 직후 **모든 출발 층을 미리 계산해 두고 이후 읽기 전용으로 굳힌다.** 층 노드가 72개뿐이라 워밍업 비용이 사실상 없고, `synchronized`를 거는 것보다 "로딩이 끝나면 캠퍼스는 불변"이라는 기존 설계 의도에도 맞는다.

---

## 2. CSV 이스케이프가 왕복하지 않는다

**심각도: 높음**

### 증상

`ReportGenerator`가 쓴 CSV를 `DataLoader`로 다시 읽으면 따옴표가 증발한다.

```
escape("자료\"구조")        →  "자료""구조"
splitCsvLine("자료""구조")  →  자료구조        ← 따옴표가 사라짐
```

### 위치

- `src/campusflow/io/ReportGenerator.java:80` — `escape()`는 `"` → `""` 로 내보낸다
- `src/campusflow/io/DataLoader.java:218-225` — `splitCsvLine()`은 `""`를 모른다. 따옴표를 만나면 그냥 `quoted` 플래그를 토글할 뿐이라, 연속된 두 개가 서로 상쇄되어 **글자가 없어진다**

포맷이 다른 정도가 아니라 **데이터가 손실된다.**

### 왜 지금까지 안 걸렸나

`src/campusflow/test/CsvTest.java:5-10`의 javadoc이 *"`ReportGenerator`가 쓰는 이스케이프와 짝이 맞아야 한다"* 라고 명시해 놓았는데, **정작 그 짝을 검사하는 케이스가 하나도 없다.** 실 데이터의 교과목명·강의실명에 `"`가 없어서 드러나지 않고 있을 뿐이다.

### 제안

`splitCsvLine`에서 인용부호 안의 `""`를 리터럴 `"` 한 개로 접는다. 함께 `escape` → `splitCsvLine` 왕복 검사를 `CsvTest`에 넣는다.

---

## 3. `DataLoader`가 망가진 행을 조용히 버린다

**심각도: 높음**

### 증상

CSV 한 줄이 잘려 있으면 아무 말 없이 건너뛴다. `links.csv`의 한 행이 손상되면 **간선이 하나 사라진 그래프로 시뮬레이션이 그대로 돈다.**

### 위치

`src/campusflow/io/DataLoader.java` — `if (row.length < N) continue;` 가 6군데(`:90`, `:97`, `:107`, `:124`, `:136`, `:152`, `:169`), `if (student == null) continue;` 가 `:171`.

### 원인

같은 파일 안에서 방어 강도가 갈린다. 층 참조가 깨지면 `"층이 참조하는 건물이 없습니다: B99"` 같은 한글 예외로 크게 터지는데, **행이 짧으면 아무 일도 없었던 것처럼 넘어간다.** 어느 쪽이 의도인지 코드에 남아 있지 않다.

함께 있는 문제:

| 항목 | 위치 | 내용 |
|---|---|---|
| 숫자 파싱에 맥락이 없다 | `:143`, `:158`, `:185` | `Integer.parseInt` / `Double.parseDouble`이 **영어 `NumberFormatException`** 을 그대로 던진다. 파일명도 줄번호도 없다 |
| enum 파싱을 감싸지 않았다 | `:91`, `:142` | `PlaceKind.valueOf` · `LinkType.valueOf`가 맨몸이다. 바로 위 `:113`에 `parseKind()`라는 한글 래퍼를 만들어 두고 **건물에만** 쓴다 |

### 제안

읽은 행 수와 유효 행 수를 세어 `"links.csv — 86행 중 85행 유효"` 식으로 남기기만 해도 대부분 잡힌다. 숫자·enum 파싱은 `parseKind()`처럼 파일명과 행 번호를 붙인 한글 예외로 감싼다.

---

## 4. 통근 시간이 이동 창을 넘으면 학생이 순간이동한다

**심각도: 높음**

### 증상

등교 동선의 뒷부분이 통째로 잘린다. **보도 간선 통행량이 과소 집계**되고, 이동 인원이 수업 정각에 뚝 끊긴다.

### 위치

- `src/campusflow/simulation/SimulationEngine.java:105` — `findActiveAt`을 가장 먼저 본다
- 같은 파일 `:228-252` — `planTransit`의 출발 시각 역산

### 원인

`snapshotAt`이 `findActiveAt`을 **최우선으로** 확인하기 때문에, 수업 시작 시각이 되면 아직 이동 중이든 아니든 무조건 강의실 층으로 계상된다. 그런데 `planTransit`은 출발 가능 시점을 `수업시작 - MOVE_WINDOW_MINUTES(10분)`으로 잡으므로,

```
소요시간 > 10분  →  latest < earliest  →  window = 0  →  도착 시각 > 수업 시작
```

이 되어 도착하지 못한 채 강의실에 나타난다.

### 실제로 발생하는 조합인가

발생한다. C동·D동 생활관이 각각 (117,712)·(152,745)로 캠퍼스 남단이고, `WALK` 간선은 평균 137m · 최대 312m다. 몇 홉만 거쳐도 **780m**(= 1.3m/s × 10분)를 넘긴다.

### 기존 과제와의 관계

`docs/ARCHITECTURE.md §6`에 *"고정 `MOVE_WINDOW_MINUTES` 대신 실제 소요 시간 기반으로 출발 시각 역산"* 이 미해결로 적혀 있다. **이슈 #14로 출발 지점이 캠퍼스 외곽으로 나가면서, 이것이 이론적 과제에서 현재 수치를 실제로 왜곡하는 결함으로 승격됐다.** 지금은 "도착이 수업 시작보다 늦은 학생 N명" 같은 경고조차 없다.

### 제안

당장은 `Verify`에 **도착 지연 학생 수**를 집계해 표면화한다. 근본 해결은 소요 시간 기반 출발 역산이며, 계단 용량 정의(이슈 #9)와 함께 풀어야 수치가 온전해진다.

---

## 5. `advance()`가 죽은 코드인데 래핑 규칙이 하나 더 있다

**심각도: 중간**

`SimulationEngine.advance()`(`:206`)는 어디서도 호출되지 않는다(정의 1곳뿐). 문제는 여기가 하루 끝을 `>= dayEndMinutes`로 감는데, 실제로 쓰이는 `CampusFlowFrame.step()`(`:325`)은 `> dayEndMinutes`라는 점이다 — **같은 개념에 규칙이 둘이다.** 나중에 누가 `advance()`를 쓰기 시작하면 하루 경계가 1분 어긋난다.

함께 죽어 있는 API: `Transit.getTotalDistance()` · `Transit.getDestination()` · `Building.getGroundFloor()` · `Student.getMajor()` · `Student.getGrade()` · `SimulationEngine.snapshot()`(`advance()`에서만 호출).

---

## 6. `paintComponent` 안에서 `revalidate()`를 부른다

**심각도: 중간**

`src/campusflow/gui/FloorStackPanel.java:344-349`의 `syncHeight()`가 그리는 도중에 `setPreferredSize` + `revalidate`를 한다(`:143`, `:271`에서 호출). 그리기 중에 레이아웃을 흔드는 전형적인 Swing 안티패턴이라 재그리기 루프가 날 수 있다.

카드 높이는 `cardHeight()`로 이미 계산 가능하므로, **그리기 전에 전체 높이를 확정**하고 `paintComponent`는 그리기만 하도록 분리한다.

---

## 7. 같은 요일에 배경 워커가 중복으로 뜬다

**심각도: 중간**

`월 → 화 → 월` 로 빠르게 누르면 아직 `seriesCache`에 들어가지 않은 월요일에 대해 `SwingWorker`가 **두 개** 뜬다(`CampusFlowFrame.java:313`, `:362`). `requestSeries`가 캐시 적중만 확인하고 **진행 중 여부는 보지 않기** 때문이다.

2초짜리 계산이 중복되는 것 자체보다, **결함 1의 경쟁 상태를 그만큼 더 자주 만든다**는 점이 문제다. 계산 중인 요일 집합을 하나 들고 있으면 해소된다.

---

## 8. 테스트 공백이 가장 어려운 로직에 뚫려 있다

**심각도: 중간**

묶음 7개가 경계값·CSV·경로·무결성은 잘 덮는다. 문제는 덮이지 않은 자리가 하필 가장 까다로운 곳이라는 점이다.

| 미검사 대상 | 왜 필요한가 |
|---|---|
| `SimulationEngine`의 다섯 갈래 인원 배치 | `earliestDeparture` · `isAtOrigin` · `LINGER_MINUTES` 경계는 **이 코드베이스에서 가장 추론하기 어려운 로직**인데, `RegressionTest`의 실 데이터 집계값 대조뿐이다. `RouteTest`가 작은 캠퍼스를 손으로 만들어 최단경로를 검사하듯 같은 방식이 가능하다 |
| `Transit.getLinkAt` 경계 | 출발 시각 정각, 도착 정각, `duration == 0`, 간선 1개 |
| `DataLoader` 실패 경로 | `IntegrityTest` javadoc이 직접 *"`DataLoader`의 로딩 시 검증이 유일한 방어선"* 이라 써 놓고, **그 방어선을 검사하지 않는다.** 파일 없음 · 참조 끊김 · 짧은 행 |
| `escape` ↔ `splitCsvLine` 왕복 | 결함 2가 사는 자리다 |
| `Occupancy` 단독 | 층·간선 누적, 건물 합산 |

부수적으로 `Assertions.fail()`은 `total`을 올리지 않아, 직접 `fail()`을 부르는 반복 검사에서 검사 횟수 집계가 어긋난다.

---

## 9. 정리 수준 항목

**심각도: 낮음**

| 항목 | 위치 | 내용 |
|---|---|---|
| **화면·소스 주석 드리프트** — 미해소 | `CampusMapPanel.java:346`, `:38`, `CampusLayout.java:14`, `SimulationEngine.java:235` | 화면에 *"거리 축척 미확정"* 을 찍고 주석은 *"보행로는 아직 `Link`가 아니다"*, *"건물 간 `WALK` 간선이 아직 없어"* 라고 한다. **넷 다 사실이 아니다** — 축척 1.1063 m/px 확정, `WALK` 46개 존재. **소스 수정이라 문서 동기화 PR 범위 밖이며 그대로 남아 있다** |
| ~~`ARCHITECTURE.md §4` 드리프트~~ | `docs/ARCHITECTURE.md` | **해소 — 문서 동기화 PR.** 남은 한계 ①·③·⑥을 「해소된 한계」로 옮기고 이유를 남겼다. §3·§5.5·§5.8·§5.12·§6·§7의 축척·`WALK`·좌표·시간대 서술도 함께 고쳤다 |
| ~~`CLAUDE.md` 설정값·규모 드리프트~~ | `CLAUDE.md` | **해소 — 문서 동기화 PR.** 틱 5분→1분, 타이머 1초→200ms÷배속, 규모 51층/56간선→72층/86간선, 비강의 노드 서술을 고쳤다 |
| ~~`README.md` 규모 드리프트~~ | `README.md` | **해소 — 문서 동기화 PR.** 보도 16→46개, `Verify` 예시 출력, 비강의 지점의 노드 여부를 고쳤다 |
| 뺄셈 비교자 | `CampusMapPanel.java:233`, `StatsPanel.java:277`, `Verify.java:110` | `b.getValue() - a.getValue()` 형태. 다른 비교자는 전부 `Integer.compare` / `Double.compare`다. 값이 작아 지금은 안전하지만 일관성이 없다 |
| `equals`/`hashCode` 부재 | `Floor.java`, `Link.java` | `Occupancy`와 `RouteFinder`가 이것들을 **맵 키로** 쓰므로 "id당 인스턴스 하나"가 사실상 불변식인데, `Campus.addFloor`의 중복 id 검사에만 암묵적으로 기대고 있다. 반면 `Campus.addBuilding`은 **이름 중복만 막고 id 중복은 조용히 덮어쓴다** |
| 층 추가마다 재정렬 | `Building.java:36-47` | `addFloor`가 매번 정렬하고, 그 비교자가 `getLevel()` → `Integer.parseInt(label)`이라 라벨이 예상 밖이면 로딩 중 영어 예외로 터진다. 현 데이터는 깨끗함을 확인했다 |
| 그리기 루프 안의 할당 | `CampusMapPanel.java:133` | `Campus.getBuildings()`가 호출마다 새 `ArrayList`+래퍼를 만드는데 `radiusOf()`가 건물마다 그걸 다시 순회한다 → 재그리기 1회에 32×32. 최대 정원은 한 번만 구하면 된다 |
| JSON 문자열 접합 | `Export.java:90-120` (`appendFloors` 외 4개) | 이름에 `"`가 들어가면 깨진 JSON이 나온다 |
| import 스타일 불일치 | `Occupancy.java:40`, `Verify.java`, `CampusMapPanel.java:160` | `campusflow.model.Building`, `java.util.*`, `campusflow.model.PlaceKind`를 인라인 정규화 이름으로 쓴다 |

---

## 조치 순서

| 순서 | 결함 | 근거 |
|---|---|---|
| 1 | **1. 스레드 경쟁** | 설계의 근간(순수성)을 깨고, 틀린 수치가 조용히 나온다. 해법도 단순하다 |
| 2 | **3. 조용한 행 폐기** | 앞으로의 모든 디버깅 비용을 좌우한다. 데이터 산출물이 바뀔 때마다 필요하다 |
| 3 | **2. CSV 왕복** | 손실 버그이고 수정 범위가 좁다. 8번의 왕복 검사와 함께 처리한다 |
| 4 | **4. 순간이동** | 수치 왜곡이 크지만 근본 해결은 이동 모델 개편(§6)과 묶인다. 우선 `Verify`에 표면화만 한다 |
| 5 | 5 · 6 · 7 | 정리 및 안정화 |
| 6 | 8 · 9 | 회귀 방지와 문서 정합 |

## 이 문서를 갱신하는 방법

- 결함을 해소하면 **지우지 말고** 해당 절 머리에 `해소 — <커밋 요약>` 을 붙여 남긴다. 왜 그런 코드였는지가 다음 사람에게 필요하다.
- 이 문서는 손으로 관리한다. 산출물이 아니다.
- 검토 환경에 JDK가 없어 실행 검증을 못 했다. **JDK가 있는 환경에서 `run-tests`와 `campusflow.Verify`를 돌려 각 항목을 재현 확인하고, 확인된 것은 그 사실을 적어 둘 것.**
