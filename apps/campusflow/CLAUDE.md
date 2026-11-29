# Claude Code 작업 안내

이 문서의 프로젝트 루트는 `apps/campusflow`이며 루트 공통 규칙과 [앱 지침](AGENTS.md)을 함께 따른다. Java 실행과 데이터/도구 경로는 앱 안에 유지한다. 공통 출처와 결함 기록은 저장소 루트 docs에 있다.

공통 작업 규칙은 [루트 AGENTS.md](../../AGENTS.md), Java 도메인 규칙은 [앱 AGENTS.md](AGENTS.md)를 따른다. 브랜치·PR·출처 기록·빌드·코드 스타일·불변성·인원 보존·오류 처리 규칙을 이 안내에서 복제하지 않는다. 공통 규칙을 바꾸면 루트 안내를, 도메인 규칙을 바꾸면 앱 안내를 함께 점검한다.

## 먼저 읽을 문서

1. [문서 체계와 우선순위](README.md#문서-체계와-읽는-순서)
2. [공통 작업 지침](AGENTS.md)
3. [현재 아키텍처](docs/architecture/ARCHITECTURE.md)와 해당 [모델](../../docs/README.md#현재-기준-문서)
4. [품질·해소 기록](../../docs/quality/DEFECTS.md), [자료 출처](../../docs/data/SOURCES.md)

현재 구현은 기준 develop의 코드·설정·데이터로 확인한다. archive는 당시 경위이며 현재 작업 지시가 아니다. main은 배포·안정 버전이고 사용자 명시 요청 없이 반영하지 않는다.

## 작업 중 확인할 사항

- JDK 21 표준 라이브러리, UTF-8, 프로젝트 루트 실행을 유지한다. 외부 의존성 추가는 사용자와 먼저 결정한다.
- 람다·스트림·다이아몬드 연산자를 새로 도입하지 않는다. 익명 내부 클래스·명시적 제네릭·한글 사용자 메시지를 유지한다.
- 모델은 로딩 뒤 읽기 전용이며 Floor·Link는 등록 객체 동일성으로 구분한다. 경로·시간 캐시는 생성 시 완성하고 조회 중 변경하지 않는다.
- 수업·전후 체류·간선 이동·진입/승강장 대기를 중복 집계하지 않는다. 승강기 수요를 실제 객실 점유율·만원 판정으로 쓰지 않는다.
- 실제 시계와 GUI 커서를 구분하고 Swing 변경은 EDT에서 한다. 하루 추이는 배경 계산, 동일 요일 중복 방지·실패 해제를 유지한다.
- 생성 CSV는 손으로 고치지 않는다. 합성 원천·엑셀·추출 흐름은 [데이터](docs/data/DATA.md)와 [원천 README](data/simulation_source/README.md)를 따른다.
- 생활관 표시명은 내부 ID나 출발지 배분을 바꾸지 않는다. dorms.csv의 place를 채우는 작업은 별도 모델 변경이다.
- 기본 WALK capacity 0은 미정이며 별도 시나리오 처리율과 구분한다. 정원 0인 이동층도 정상 입력이다.
- 계단 개수·등가 거리·용량·행동 상수를 현장 검증값으로 단정하지 않는다. 새로운 조사·해석은 같은 작업에서 SOURCES.md에 근거와 한계를 기록한다.
- JSON은 Json.quote로 인용하고 CSV 이스케이프와 섞지 않는다. 오류에는 파일명·행 번호를 유지한다.

## 빌드와 검증

```powershell
javac -encoding UTF-8 -d out @(Get-ChildItem -Recurse src -Filter *.java | ForEach-Object { $_.FullName })
java -cp out campusflow.test.TestRunner
java -cp out campusflow.Verify
```

현재 러너는 24묶음이다. 헤드리스의 JFrame 생략과 실제 실행 범위를 기록한다. 회귀 고정값은 의도한 변화가 확인된 경우에만 이유와 함께 갱신한다. 실패 재현·해소 기록은 품질 문서에서 관리하며 과거 기록은 지우지 않는다.

단일 호기 가상 운행 코어는 [모델 문서](docs/models/SINGLE_CAR_ELEVATOR_MODEL.md)와 [앱 지침](AGENTS.md)의 별도 API 범위를 따른다. 초기 조건·시간·근거를 명시적으로 받고, 사건을 생성 시 계산한 뒤 읽기 전용으로 조회한다. 객실 정원·미탑승 처리는 이 코어의 기능이며 기존 평균 대기 앱에는 아직 연결하지 않았다.

## 화면·출력 자료

[목업](docs/mockup.html)은 엔진 Export 결과와 템플릿으로 생성한다. GUI 작업 전에 브라우저로 확인하고 HTML을 직접 수정하지 않는다. 생성 순서·데이터와 화면의 역할은 [아키텍처](docs/architecture/ARCHITECTURE.md#화면과-출력)를 따른다. 비전·DB 도구는 각 폴더의 README에서 별도 안내한다.

[캠퍼스 시간축 어댑터](docs/models/CAMPUS_ELEVATOR_TIMELINE.md)는 명시적 학생/당일 시간표/경로/계획 출발을 같은 차량 사건 큐로 계산한다. 실제 하차 뒤 다음 보행·수업을 연결하지만 기존 Main/GUI와 보행 처리율 모델에는 아직 통합하지 않았다.

[호기 그룹 배차 기준](docs/models/ELEVATOR_GROUP_DISPATCH.md)은 요청별 미완료 작업량과 현재 위치만으로 배정하는 별도 합성 시나리오 API다. 그룹 생성자의 캠퍼스 동적 시간축은 모든 차량·학생·배차를 같은 사건 큐로 연결한다. 실제 버튼 호출 통합·재배정·Main/GUI 통합으로 확대하지 않는다.

## 계단·엘리베이터 선택 API (2026-11-29)

[선택 모델](docs/models/ELEVATOR_MODE_CHOICE.md)의 명시적 방향 가중치·고정 예상 대기·예측 기준 호기를 사용한다. 계획 생성 시 경로를 선택하며 실제 시간은 기존 한 그룹 사건 엔진이 계산한다. 가중 비용을 실제 속도로 쓰거나 예상 대기를 실제 대기에 더하지 않는다. 후보는 보행·계단 또는 WALK 접근/한 번 승차/WALK 이탈이다. 복수 그룹은 아래 구간 계획 API로 연결한다. 단일 선택기 내부의 혼합 승차·Main/GUI 연결은 후속이다. 기본 수치·난수 이용 비율은 없다.

## 복수 그룹·구간 계획 API (2026-11-29)

[복수 그룹 모델](docs/models/MULTI_GROUP_ELEVATOR_MODEL.md)의 ElevatorNetwork는 같은 캠퍼스·시작 시각·중복 없는 그룹/호기를 명시적으로 등록한다. SegmentedJourneyPlan은 등록 그룹별 선택과 명시적 WALK 경로를 조립한다. CampusElevatorSimulation 네트워크 생성자는 모든 그룹·학생을 같은 사건 큐로 계산해 실제 지연을 다음 구간에 전파한다. 운영 그룹/출입층/실외 경로 자동 추론·보행 병목·Main/GUI 통합은 후속이며 각 선택기의 비용·예상/실제 시간 분리 계약을 유지한다.
