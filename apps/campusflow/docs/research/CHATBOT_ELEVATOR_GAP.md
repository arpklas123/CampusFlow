# 챗봇 엘리베이터 연결 현황 조사

## 후속 구현 상태 (2026-12-01)

[전체 요약·범위 순위·엘베 현황 계약](../models/CHATBOT_CAMPUS_VIEWS.md)에서 1차 연결을 구현했다. 아래 표는 PR #143의 조사 당시 간극이며 현행 미연결 목록으로 읽지 않는다. 현재 elevator 의미 명령→등록 호기/소속 검증→같은 엔진 상태→상세 카드/건물 이동을 제공한다. 평균 모드 수요와 사건 탑승을 구분한다. 임의 호출 ETA·실 DB 대응 검증은 이번에 추가하지 않았다.

확인일: 2026-12-01. PR #143 작업 트리의 코드 정적 조사이며 추가 연결 구현·DB 검증은 하지 않았다.

## 이미 연결된 부분

- 사건 모드 엔진은 호기별 상태를 `SimulationSnapshot.getElevatorStates()`로 제공한다.
- `ElevatorCarSnapshot`에는 탑승 인원, 대기 인원, 등록/유효 정원, 방향, 운행 단계, 현재/목표 층, 연속 위치, 선택적 면적 점유율이 있다. 이동 중 현재 층은 null이며 면적 미적용 점유율은 NaN이다.
- `StatsPanel`은 사건 모드에서 이 스냅샷의 탑승/유효 한도·대기를 표시한다. 평균 모드는 `Occupancy.getElevatorDemand/getElevatorQueued`를 사용한다. 평균 모드 이용 수요를 실제 객실 탑승으로 해석하면 안 된다.
- `CampusFlowFrame`은 사건 모드 초 단위 재생을 사용한다. 챗봇 조회는 질문 시점을 분의 00초로 고정하는 기존 통합 계약을 따른다.

## 챗봇에 빠졌던 부분 — PR #143 조사 당시

| 계층 | 코드상 상태 | 추가 연결 시 필요한 일 |
| --- | --- | --- |
| 의미 기능 | `SemanticPrompt`에 엘베 전용 조회를 unsupported로 명시. `SemanticConversation`은 elevator 설명만 제공 | 조회 가능한 의미 기능과 조건 정의 |
| 대상/검증 | `QueryCondition.Target`은 FLOOR/STAIR/WALK만 있음. `QueryJsonParser`와 `QueryValidator`도 이 범위 | 건물·호기 식별, 모드/시각/미활성 호기 검증 |
| 서비스 | `QueryService`는 층/계단/보행로 행을 구성하며 엘베 상태를 읽지 않음 | 같은 엔진 스냅샷에서 호기별 결과 구성 |
| 카드 | 기존 조회 결과/카드 계약에 엘베 전용 행이 없음 | 탑승/대기/유효 정원·운행 상태 표기와 화면 이동 연결 |
| 출처 | `QueryDataContext`는 엘베 간선을 DB 간선 ID 검증에서 제외함 | 별도 호기 ID·프로젝트 설정 출처를 구분하고 기존 DB 간선으로 가장하지 않기 |

건물 인원·층별 순위는 이미 사건 엔진을 읽는다. 엘리베이터의 이동 영향 자체가 챗봇 계산에서 빠진 것은 아니다. 엘베 전용 질문의 대상과 표시 경로가 빠져 있다.

## 예상 대기시간은 별도 범위

`GroupElevatorSimulation.Session.estimate(now, hypothetical)`는 운행 생성 중 상태를 복제해 가상 호출의 탑승/하차를 예측하는 내부 경로다. 현재 스냅샷에 예상 대기시간 필드가 공개돼 있는 구조가 아니다. 과거 임의 시점에 채팅으로 “3층에서 7층 가려면 얼마나 기다려?”를 물으려면 출발/도착층·접근 시각·요청 방향과 당시 상태 복원/읽기 전용 예측 API를 검토해야 한다. 완료된 운행의 실제 대기 기록을 당시 예측값으로 대신 쓰면 미래 정보가 섞일 수 있다.

연결을 진행한다면 먼저 기존 스냅샷만으로 가능한 탑승/대기/호기 상태 조회를 검토하고, ETA는 따로 설계하는 편이 범위가 작다. 이는 작업 순서 제안이며 이번 PR의 구현 범위가 아니다.

근거 파일: `src/campusflow/simulation/SimulationSnapshot.java`, `Occupancy.java`, `elevator/ElevatorCarSnapshot.java`, `elevator/GroupElevatorSimulation.java`, `query/{SemanticPrompt,SemanticConversation,SemanticQueryAdapter,QueryCondition,QueryJsonParser,QueryValidator,QueryService,QueryDataContext}.java`, `src/campusflow/gui/{CampusFlowFrame,StatsPanel}.java`. 경로는 apps/campusflow 기준. 실측·한국어 모델 정확도나 실제 DB 대응을 검증한 자료가 아니다.
