# 복수 그룹과 건물 간 구간 계획

2026-11-29 후속: [자동 계획 API](CAMPUS_JOURNEY_PLANNER.md)는 기존 그래프/시간표로 구간을 만들고 그룹 후보 비교·계단 대체 경로를 연결한다. 별도 시나리오 CSV를 추가하지 않으며 아래 이전 단계의 제약과 구분한다.

2026-11-29 · #115 · 선행 #128 선택 정책. `elevator`의 `3fe947f`에서 확장했다. 등록 그룹과 이동 구간을 명시하는 별도 API이며 운영 CSV·Main/GUI에는 자동 적용하지 않는다.

## 등록과 시간축

`ElevatorNetwork(Campus, List<ElevatorGroup>, source)`는 같은 Campus 객체의 비어 있지 않은 그룹 목록과 근거를 받는다. 그룹 ID 중복·같은 호기의 이중 소유·다른 캠퍼스·서로 다른 시작 시각을 거부한다. 목록을 복사하고 그룹 ID 순 불변 맵으로 저장한다. 그룹 내부에는 기존의 동일 정차층 집합 계약이 유지된다. 서로 다른 그룹은 건물·정차층 집합·호기 수·사양이 달라도 된다. **같은 시작 시각은 이번 실행의 명시적 제약이며 실제 학교 운행 시간표를 검증한 결과가 아니다.**

`CampusElevatorSimulation(network, day, plans)`는 모든 그룹의 내부 세션에 하나의 `SingleCarSimulation.Timeline`을 전달한다. 학생 활동·그룹 배차·차량 도착/문/승하차를 같은 시간순 큐로 처리하고 큐가 끝난 뒤 그룹별 결과를 동결한다. 완료된 그룹의 결과를 만든 다음 다른 그룹을 따로 실행해 과거를 재구성하지 않는다. 수요가 없는 그룹도 초기 위치의 빈 결과를 남기고 차량 종료 시각을 다른 그룹의 종료로 늘리지 않는다.

계획 ElevatorLink의 소유 호기로 등록 그룹을 찾는다. 실제 요청 순간에는 기존 그룹 정책(미완료 요청/정원 → 직접 주행 → 호기 ID)이 실제 호기를 선택한다. 한 호기를 두 그룹에 넣을 수 없어 선택 그룹이 모호해지지 않는다. 그룹 이름이나 건물 이름으로 자동 추정하지 않는다. 미등록 호기의 계획 간선은 사건 실행 전에 거부한다.

같은 시각의 기존 이벤트 종류·요청 ID·호기 ID 순서를 전 그룹에 적용한다. 하차에서 만든 후속 호출은 원인 하차 뒤 생성되지만 다른 차량의 같은 시각 미처리 하차를 미리 읽지 않는다. 실제 하차 시각 이후에 다음 보행과 호출을 등록하므로 한 건물의 만차/운행 지연이 다음 건물까지 전파된다. 조회 시에는 사건을 실행하지 않는다.

`getGroupSimulations()`는 그룹 ID 순 불변 결과 맵이다. 한 그룹만 있는 네트워크에서는 기존 `getGroupSimulation()`도 사용할 수 있고, 복수 그룹에서는 이를 호출하면 명시적으로 거부한다. 기존 단일 호기 생성자/조회는 유지되며 단일 호기 모드의 그룹 맵은 비어 있다.

## 구간별 선택과 계획 조립

`SegmentedJourneyPlan(network, student, day, List<Visit>)`는 요일의 모든 수업에 대해 출발 시각과 순서 있는 구간을 받는다. `Visit`의 마지막 구간은 그 수업층에 도착해야 한다. 각 구간의 출발층은 직전 구간의 목적층이며 다음 수업 이동은 직전 수업층에서 시작한다.

- `Leg.choice(destination, planner)`: 등록한 그룹 객체의 `ModeChoicePlanner`로 보행·계단/한 번 승차를 비교한다. 가중치·예상 대기·예측 기준 호기는 기존 명시적 입력이다. 계단을 골라도 어느 그룹과 비교했는지 기록한다.
- `Leg.walk(destination, route)`: 호출자가 지정한 등록 WALK 간선 목록이다. 연속성·목적층·물리 시간·평균 대기 0을 검증하고 STAIR/ELEVATOR나 등록되지 않은 간선을 거부한다. 같은 층의 빈 보행 경로와 0거리 보행은 허용한다.

학교의 두 건물 이동은 다음처럼 구성할 수 있다. 아래 변수는 호출자가 명시한 등록 객체·경로·설정이며 자동 기본값이 아니다.

```java
ElevatorNetwork network = new ElevatorNetwork(campus, Arrays.asList(groupA, groupB), source);
SegmentedJourneyPlan chosen = new SegmentedJourneyPlan(network, student, day,
        Arrays.asList(new SegmentedJourneyPlan.Visit(departureSeconds, Arrays.asList(
                SegmentedJourneyPlan.Leg.choice(entranceA, plannerA),
                SegmentedJourneyPlan.Leg.walk(entranceB, outdoorWalkLinks),
                SegmentedJourneyPlan.Leg.choice(classroomFloorB, plannerB)))));
CampusElevatorSimulation simulation = new CampusElevatorSimulation(network, day,
        Arrays.asList(chosen.getPlan()));
```

`getResults()`는 수업 순서 → 구간 순서의 불변 `LegResult` 목록이다. 결과는 출발/목적층·선택 비교 그룹 ID·기존 Decision/비용 분해·선택 등록 경로를 보존한다. 명시적 보행 구간의 그룹 ID/Decision은 null이다. 기존 `CampusJourneyPlan`의 학생 ID·수업과 함께 해석한다. 실제 배정 호기·시간은 실행 결과의 Step/Journey에서 조회한다.

구간 경계·출입층·실외 WALK 경로는 호출자가 지정한다. 출입층 1층을 코드 기본값으로 넣거나 학교 전체의 그룹을 자동 추론하지 않는다. 각 선택 구간은 고정된 경계에서 독립적으로 최소 비용을 고르고, 이를 연결한 결과가 모든 가능한 그룹/출입구 조합의 전역 최적 경로라는 주장은 하지 않는다. 선택은 계획 생성 시 고정되며 앞 구간의 실제 지연을 보고 예상 대기나 경로를 재계산하지 않는다. 가중 비용/예상 대기는 실제 시간에 가산하지 않는다.

## 합성 수계산과 검증

두 건물 각각 1/3층, 층간 8m, 속도 1m/s, 정원 각 1명인 호기 2대씩, 문 열림/닫힘·1인 승차/하차 각 1초, 실외 보행 5초를 입력한다. A 그룹은 3층, B 그룹은 1층에서 시작한다.

- 학생 P/Q는 하행 13초 + 보행 5초 + 상행 13초로 31초 도착한다. 세 번째 R은 A 정원 대기와 B 재픽업을 거쳐 61초 도착한다.
- 하행 가중치 0.1/상행 1이면 A 하행 계단의 선택 비용 4와 실제 40초를 구분한다. A 계단 40 + 보행 5 + B 승차 13 = 실제 58초이고 A 차량은 무수요다.
- 서비스 각 11초, 한 대씩, 가중치 10이면 첫 도착은 63 + 5 + 63 = 131초다. 계획된 다음 출발 60초는 실제 도착 131초로 지연되고 이후 반대 건물 요청에도 전파된다.
- 0초 보행으로 A 하차와 B의 다른 승객 하차가 모두 13초일 때, A 하차에서 생긴 B 호출은 B의 미처리 하차를 미래 정보로 읽지 않는다. 그 배정 직전 B 미완료 요청은 1명이다.

모두 합성 회귀 입력/결과이며 현장 측정치가 아니다. `MultiGroupElevatorTest`는 위 수계산, 0 서비스/0 보행, 복수 학생·그룹 순서 독립, 미래 학생 불변, 호기별 큐/객실·정원·학생 수 보존, 기존 한 그룹과 일치, 입력 오류와 불변 결과, 4스레드 되감기 조회를 검사한다.

## 남은 범위

운영 데이터의 실제 그룹/출입구 대응, 등록 API의 CSV 로더, 실외 보행 경로 자동 생성, 구간 경계/경로의 전역 탐색, 보행 처리율 병목, Main/GUI, 대기 중 재선택·과거 관측 기반 예측·접근성 제약, 버튼 통합/재배정은 후속이다. 본관처럼 정차층이 다른 호기들을 하나의 그룹으로 합치지 않는다. 전 캠퍼스 8,826명 성능이나 현장 선택률·실제 배차 정확도는 이번 검사로 검증하지 않았다. 근거 상태는 [공통 출처](../../../../docs/data/SOURCES.md)의 복수 그룹 연결 기록을 따른다.
