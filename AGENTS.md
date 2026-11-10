# CampusFlow 작업 지침

이 저장소 전체에 적용한다. 상세 도메인 규칙은 `CLAUDE.md`, 설계는 `docs/ARCHITECTURE.md`, 결함 이력과 현재 상태는 `docs/DEFECTS.md`를 먼저 확인한다. 공통 규칙이 바뀌면 이 파일과 `CLAUDE.md`를 함께 갱신한다.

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
현재 테스트는 **16묶음**이다. 상세 기준·근거·제약은 [병목 모델](docs/BOTTLENECK_MODEL.md)을 따른다.

## 실외 보행로 업데이트 (2026-10-29)

실제 장소 32곳 + 합류점 35곳 + 대표 진입점 11곳 = 장소 레코드 78개,
PR #54 통합 후 경로 노드 115개, 간선 127개(계단 37·보도 90), 강의층 48개, 학생 8,826명이다.
`JUNCTION` / `ENTRANCE`는 정원 0인 실외 경로 노드이며 강의동·층 집계에서 제외한다.
`campus_walks.csv`의 선택적 `via` 열은 `x:y;x:y` 꺾임점이다. 합류점은 별도 노드로 등록한다.
지도와 목업은 실제 Link 점유를 같은 형상에 표시한다. 자유 이동 기준선은 고정 인원 색, 시나리오는 별도 병목 상태 색을 사용한다.
보도 용량은 계속 0(미정), 지도 위치와 출입구는 근사값이다. 세부 근거·한계는 [보행로 설계](docs/WALK_NETWORK.md)를 따른다.
보행망만 반영한 당시 테스트는 14묶음이었다. 기존 2026-09-09의 13묶음 결과는 당시 이력으로 보존한다.

## 프로젝트와 작업 범위

- 시간표 기반 캠퍼스 혼잡도 Java Swing 시뮬레이터다. JDK 표준 라이브러리만 사용하며 Maven/Gradle은 없다. 외부 의존성 추가는 사용자와 먼저 결정한다.
- 기존 코드 스타일을 따른다. 익명 내부 클래스와 명시적 제네릭 타입을 쓰고 람다·스트림·다이아몬드 연산자를 새로 도입하지 않는다. 사용자에게 보이는 문자열은 한글로 쓴다.
- `git status`와 현재 브랜치를 먼저 확인한다. 사용자의 변경을 되돌리지 않는다. 커밋·푸시·머지는 요청 범위에 따르며 머지 대상을 추정하지 않는다.
- `.env`의 비밀값을 출력하거나 커밋하지 않는다. `out/`, `build/`, `reports/`, `sources.txt`, `*.class` 등 생성 파일은 추적 여부와 `.gitignore`를 확인한다.

## 빌드와 검증

프로젝트 루트에서 실행한다. UTF-8 인코딩은 필수다.

```powershell
javac -encoding UTF-8 -d out @(Get-ChildItem -Recurse src -Filter *.java | ForEach-Object { $_.FullName })
java -cp out campusflow.test.TestRunner
java -cp out campusflow.Verify
```

- GUI 실행은 `run.bat`, 전체 재컴파일와 테스트는 `run-tests.bat`이다. Unix용 `.sh`도 있다.
- 현재 테스트는 16묶음이다. 2026-09-09 검증은 13/13, 71,139개 검사 통과이며 JFrame 검사도 실행했다. 헤드리스 환경에서는 JFrame 검사만 생략되므로 이를 결과에 명시한다.
- 수정 후 컴파일·관련 테스트·`Verify`를 실행한다. 회귀 고정값은 의도한 동작 변경일 때만 이유와 함께 바꾼다.
- `Assertions.fail`은 한 건을 센다. 이미 센 검사와 요약 진단은 `recordFailure`를 사용하며 출력 제한으로 검사 횟수를 누락하지 않는다.
- 실패 재현과 해소 근거를 `docs/DEFECTS.md`에 남긴다. 과거 기록을 지우지 말고 해소 기록을 절 머리에 추가한다.

## 유지할 동작

- 의존 방향은 `gui → simulation → algorithm → model`, `io → model`이다. 운영 코드가 테스트에 의존하면 안 된다.
- 모델은 로딩 후 변경하지 않는다. `RouteFinder` 캐시는 생성 시 계산하고 읽기 전용이다. `snapshotAt(day, minutes)`는 조회 순서와 동시 실행에 관계없이 같은 결과를 내야 한다. 난수를 도입하지 않는다.
- 노드는 `Floor`이며 `Building` 집계는 층 합산이다. `Floor`와 `Link`는 등록 객체 동일성으로 구분한다. 건물 ID·이름과 층 ID 중복은 상태 변경 전에 거부하고 간선은 등록된 층 객체를 참조해야 한다.
- 시각은 자정 기준 분이며 변환은 `Schedule`을 쓴다. 커서는 GUI에만 있고 하루 끝 정각을 포함한다. 제거된 엔진 커서 API를 되살리지 않는다.
- 수업 중·출발 전·이동 중·도착 후 대기·미계상의 다섯 상태를 유지한다. 출발 시각은 실제 소요 시간에서 역산하고 분산은 학번으로 결정한다.
- 층 정원 0과 보도 용량 0은 정상 값이다. 보도 용량 0은 미정이며 병목 판정에서 제외한다. 100% 초과 층 점유율을 임의로 제한하지 않는다.
- Swing 변경은 EDT에서 한다. 하루 추이는 배경에서 계산하고 `pendingSeries`로 동일 요일 중복을 막는다. 성공·실패 모두 진행 상태를 해제한다.
- `paintComponent`에서 `setPreferredSize`나 `revalidate`를 호출하지 않는다. 크기와 선택 변경 때 높이를 갱신한다.
- CSV 오류는 파일명·행 번호를 포함해 보고한다. JSON 문자열은 `Json.quote`로 인용하며 CSV 이스케이프를 재사용하지 않는다.

## 데이터와 문서

- `data/generated/` CSV는 `tools/extract.py` 산출물이다. 손으로 고치지 않는다. 합성 엑셀은 `data/simulation_source/`의 원천 CSV에서 재생성할 수 있다.
- `data/campus_places.csv`, `data/campus_walks.csv`, `data/dorms.csv`는 수기 자료다. 축척은 1px = 1.1063m이며 현재 장소 78곳, 경로 노드 115개, 간선 127개(계단 37·보도 90), 학생 8,826명이다.
- Java 앱과 `tools/extract.py`는 외부 의존성이 없다. 선택적 원천 데이터 시뮬레이터와 합성 엑셀 생성기는 `requirements-simulation.txt`의 Python 패키지를 사용한다. xlsx는 `tools/peek_xlsx.py`로 확인한다.
- 목업은 엔진의 `campusflow.Export` 결과를 표시한다. `docs/mockup.html`을 직접 수정하지 않고 `tools/mockup_template.html`과 생성 도구를 사용한다.
- 결함 1~9는 해소 기록이 있다. 보행로 형상·용량, 계단 용량 해석, 생활관 동 대응, 통학생 배분은 별도의 결정 대기 사항이며 임의로 확정하지 않는다. 엘리베이터는 2차 범위다.

## 합성 수강 자격 보정

가상 세부전공은 원천 재적 자료의 실측값이 아니다. 개설 전공별 완료 인원 비중과 학번 CRC32로 배분하며 가정과 근거를 원천 보고서에 남긴다. 학군후보생 자격은 유학생 여부로 대체하지 않는다. 원천 또는 생성 규칙 변경 시 `python tools/test_simulation_eligibility.py`를 실행하고 합성 엑셀·앱 CSV·회귀 기준·현재 수치 문서를 함께 갱신한다.
