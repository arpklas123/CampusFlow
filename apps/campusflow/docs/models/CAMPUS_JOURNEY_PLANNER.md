# 학교 그래프·시간표 기반 이동 계획 생성

2026-11-30 후속: 사건 앱의 최종 선택은 [현재 상태 ETA·실제 도착 시 선택](ELEVATOR_LIVE_CHOICE.md)을 따른다. 기존 고정 선택 API는 비교 기준으로 유지하며, 아래 고정 예상/사전 계획 설명은 해당 API 또는 이전 앱 단계의 범위다. 계단 계산·배차·초 단위 조회는 유지한다.

2026-11-29 후속: [보행·엘베 공통 시간축](WALK_ELEVATOR_TIMELINE.md)은 기존 처리율 입력과 실제 네트워크 운행을 선택적 생성자로 연결한다. 기존 자유 이동/평균 대기 모드 및 아래 과거 검증 범위와 구분한다.

2026-11-29 · #115 · #129 이후 확장. 별도 시나리오 CSV나 운영 상수를 추가하지 않는다. 등록된 학교 그래프·그룹·시간표를 사용하고 미확인 실행 조건은 기존 명시적 설정 객체로 받는다. Main/GUI·보행 병목·객실 면적 제한과는 아직 미연결이다.

## 필요한 입력

`CampusJourneyPlanner(network, planners, entranceOverrides, source)`를 생성하고 `createPlans(students, day, departureLeadSeconds)`를 호출한다.

- 네트워크/그룹은 기존 `ElevatorNetwork`다. 실제 공동 승강장/제어 그룹을 건물 이름으로 자동 추론하지 않는다.
- 모든 그룹에 `ModeChoicePlanner`와 명시적 실행/예측 설정이 필요하다. 그룹별 예상 대기와 예측 기준 호기는 달라도 되지만 계단 상행/하행 가중치는 공통이어야 한다. 누락·그룹 중복·다른 네트워크 객체는 거부한다.
- 출입층 지정 맵은 비어 있어도 된다. 건물 외부와 연결된 WALK의 해당 건물 쪽 Floor가 하나면 그것을 모델 출입층으로 사용한다. 없거나 서로 다른 층이 여러 개면 건물 간 이동 생성 시 명시적 지정을 요구한다. 1층을 숨은 기본값으로 넣지 않는다. 이 그래프상의 판단이 현장 출입 가능성 검증을 뜻하지 않는다.
- 출발 여유는 유한한 0 이상 초 단위 입력이다. 계획 출발은 `max(실행 시작, 직전 수업 종료, 수업 시작 - 출발 여유)`이며 실제 하차 지연은 기존 사건 엔진이 반영한다. 새로운 출발 분산/학번 기반 정책이나 10분 기본값을 만들지 않는다.

확인된 등록 사양은 정원/속도 등에서 사용한다. 문/승하차 시간·초기 위치·예상 대기·선호 계수는 등록 사양과 시간표로 정해지지 않으므로 입력 출처를 구분한다. 실제 자료가 없다고 0이나 제품 예시를 자동 주입하지 않는다.

## 계획 생성과 기록

같은 건물 이동은 그 건물의 그룹 후보를 비교한다. 건물이 다르면 출발 건물의 지정 출입층까지 이동 → 출입층 사이 WALK 최단 경로 → 도착 건물의 수업층 이동으로 나눈다.

`SegmentedJourneyPlan.Leg.choices()`는 해당 구간의 모든 명시적 그룹을 비교한다. 수단별 비용이 낮은 후보 → 동률 보행·계단 우선 → 그룹 ID 순이다. 그룹별 탈락/선택 비용은 `LegResult.getComparisons()`에 그룹 ID 순으로 남기고 기존 `getDecision()/getGroupId()`는 최종 선택 후보를 가리킨다. 그룹은 각 Decision 설정의 예측 호기에서 네트워크 등록부로 확인할 수 있다. 같은 계단 가중치가 아니면 비교를 거부한다.

활성 그룹이 없는 건물은 건물 내부의 WALK/STAIR만으로 가중 최단 경로를 탐색한다. `Leg.pedestrian()`으로 명시적 계단 경로를 보존하며 다른 건물 그룹을 가짜 비교 대상으로 붙이지 않는다. 기존 `Leg.walk()`는 계속 WALK만 허용한다. `PedestrianPathFinder`는 등록 간선·유한 비용·0 비용 경로를 다루고 도달 불가를 null로 반환한다. 같은 층은 유효한 빈 경로다.

새 API의 결과는 학생 입력 순서의 불변 `List<SegmentedJourneyPlan>`이다. 수업이 없는 학생도 빈 방문 계획으로 반환한다. 학생 ID 중복·시간표 중복/겹침·미등록 층·단절 경로·잘못된 시간/속도는 거부한다. 결과의 기존 `CampusJourneyPlan` 목록을 네트워크 생성자의 `CampusElevatorSimulation`에 전달한다.

```java
CampusJourneyPlanner planner = new CampusJourneyPlanner(network, groupPlanners,
        explicitEntranceOverrides, source);
List<SegmentedJourneyPlan> chosen = planner.createPlans(students, day, departureLeadSeconds);
List<CampusJourneyPlan> plans = new ArrayList<CampusJourneyPlan>();
for (SegmentedJourneyPlan result : chosen) plans.add(result.getPlan());
CampusElevatorSimulation simulation = new CampusElevatorSimulation(network, day, plans);
```

플래너 객체는 불변 입력만 보관하고 생성 호출마다 지역 경로 캐시/탐색 상태를 사용한다. 조회나 실제 미래 운행 결과로 선택을 바꾸지 않는다. 시간표/그래프는 로딩 완료 후 변경하지 않는 기존 계약을 따른다. 모든 출입구/그룹 조합을 탐색하는 전역 최적화나 실내 형상 모델은 아니다.

## 검증과 한계

`CampusJourneyPlannerTest`는 유일/다중 출입층, 명시적 출입층, 여러 그룹 비용/동률, 활성 그룹 없는 계단, 출발 시각, 실제 운행 연결과 입력/불변성 경계를 검사한다.

`campusflow.test.CampusJourneyPlannerDataCheck`는 기존 CSV의 학생 8,826명·활성 호기 13대를 로딩한다. 동일 정차층 집합으로 8개 검증용 가상 그룹을 만들고 초기 1층·시작 0·서비스 각 1초·계단 가중치 1·예상 대기 30초·출발 여유 600초를 명시해 새 API로 전 요일 계획을 생성/실행한다. 이 수치와 그룹은 검사 전용이며 실제 학교 제어 그룹/실측값/운영 기본값으로 승격하지 않는다.

2026-11-29 실행 결과: 월~금 수업 이동 13,089/14,167/10,310/11,942/2,499건, 토요일 0건, 합계 52,007건 모두 완료. 승차 14,763건, 6요일의 5분 간격 1,734시점에서 학생 수·호기별 큐/객실·정원 보존 통과. 이 결과는 고정 검증 설정의 연결 검사이며 학교의 실제 선택 비율·대기 예측·모든 설정의 성능 보증은 아니다.

현재 학교 층은 시간표 강의실 호수 기반이고 승강기 정차는 기존 승인 임시가정을 따른다. 건축물대장 개별 레코드와 정차층의 현장 확인은 후속이다. 그룹 등록/미확인 시간값의 확정, WALK 처리율/엘베 공통 시간축과 면적 제한(#131), GUI/Export 연결·현장 정확도 검증은 이번 범위 밖이다.
