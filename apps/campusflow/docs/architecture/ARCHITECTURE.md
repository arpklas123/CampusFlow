# CampusFlow 현재 아키텍처

## 예측 혼잡 완화 알림 부가 모듈 (2026-12-09)

CampusFlowFrame → NotificationController/NotificationDialog/NotificationTray → notification.CongestionMonitor → 기존 SimulationEngine/CongestionAnalyzer 읽기 전용 API로 연결한다. 화면 재생 커서와 실제 Clock은 독립이며 엔진·수식·데이터 경로는 유지한다. 로컬 설정 저장/잠금은 NotificationSettingsStore가 맡는다. windowOpened에서 초기화하고 dispose/기존 종료 정리에서 감시·설정 잠금·트레이를 해제한다. 알림창의 확인은 관리창만 닫는다. 메인 창 X는 NotificationCloseDialog에서 트레이로 숨기기/앱 종료/취소를 선택하며, 숨기기 성공 전에는 작업을 중단하지 않는다. 상세 정책·지원 범위는 [알림 계약](../models/CONGESTION_NOTIFICATIONS.md)을 따른다.

2026-12-09 피드백6: FloorStackPanel은 전체 층 막대 안에 여유/보통/혼잡을, 상세 층/계단에는 상태·점유율을 함께 표시한다. 기존 CongestionAnalyzer와 CongestionLevel.getDescription을 사용하며 정원0은 미정으로 유지한다. CampusMapPanel의 건물 툴팁은 기존 건물 클릭 판정과 같은 좌표 변환으로 공식 표시명·상태·점유율·인원/정원을 보여준다. 지도 기본 숫자는 유지하고 기존 보행로 툴팁도 유지한다. 전체 건물 층 목록은 층·계단만 표시하며 승강기 영역의 높이를 잡지 않는다. 개별 건물 상세의 승강기·대기·운행 표시는 유지한다. 통계/챗봇·엔진 계산·UI 재생·데이터는 바꾸지 않는다.

2026-12-08 비교 시점: SemanticQueryAdapter는 compare/series 후속의 point_changes를 이전 시점 번호에 적용해 미변경 요일·시각·다른 시점을 보존한다. 최초 points는 질문 순서를 따르도록 모델에 명시하며 시간순으로 정렬하지 않는다. 기준·요일·일자 이동 없는 clock:reference는 screen 축약으로 정규화하고 모호한 명시 날짜는 추정하지 않는다. 전체/부분 교체 충돌과 잘못된 번호는 기존1회 보정 경계에서 처리한다. 상세 규격·실 API 검증 한계는 의미 계약/공통 결함 기록을 따른다.

2026-12-08 구절 검증 보강: SemanticConversation은 최상위/changes의 discarded를 같은 메타데이터로 정규화하며 충돌 값은 거부한다. QueryPrompt는 공백 차이를 원문 구간에 대응하고 보호 토큰 전체를 포함한 구절만 제외한다. 구조화된 정정에서 명시적으로 해제된 이전 선택층이나 새 시각이 원문에 확인된 교체 전 시각은 중복 대조하지 않는다. 문장별 부정 표현 해석은 추가하지 않으며 상세 한계와 실 API 잔여 결함은 의미 계약/공통 DEFECTS를 따른다.

2026-12-08 의미 해석 후속: SemanticConversation은 최근6턴/1000자 이내 질문·당시 화면·실행 여부를 확정 조회와 분리해 보관한다. 모델이 discarded로 표시한 취소/인용 토큰은 QueryPrompt가 원문 위치를 검증하며, 나머지 장소·명시 층·시각은 실제 실행 조건과 대조한다. 일치하는 시간 중복과 단일 JSON 코드 블록은 의미 계층에서 정규화한다. 일반 실행/등록값 검증과 최대1회 보정은 유지하며 상세 경계·검증 한계는 의미 계약을 따른다.


2026-12-07 같은 조건 재확인: SemanticQueryAdapter는 검증된 정정 조건이 기존 조건과 같아도 QueryFlow로 실행한다. 동일성만으로 오류를 만들던 분기와 그 보정의 action 제한을 제거했고, 실제 오류 보정은 기존 action별 실행 검증과 최대1회 상한을 유지한다.

2026-12-07 LLM 의미 계약: 건물 내 순위는 rank+metric으로 인원수/점유율 기준을 구분한다. floor_scope와 floor의 범위 일치를 검사하고 새 execute의 이전 층 참조를 금지한다. 같은 층 후속은 revise로 보존하고 건물 변경은 층 재명시/전체 범위 해제가 필요하다. 구체적인 검증 실패를 최대1회 재해석에 전달하며 마지막 성공 조회와 직전 실패 질문을 분리한다. [상세 계약](../models/CHATBOT_SEMANTIC_CONVERSATION.md)을 따르고 엔진·UI·외부 의존성은 변경하지 않는다.

2026-12-06 Export 출입층: 지도와 JSON Export는 모델 CampusLayout.resolveWalkFloor를 공유해 실제 외부 WALK 연결층을 찾는다. 원화관처럼 입구가2층인 설정도 같은 Link/인덱스로 표시·내보내며1층으로 고정하지 않는다. 서로 다른 출입층이 있으면 기존 지도처럼 명시적으로 거부한다. 원천 데이터/출입층 설정·JSON 스키마·운행 수치는 변경하지 않는다.

2026-12-06 재생 배속: 두 화면 모드 모두 앱 1×는 실제 1초당 시뮬레이션 1분이다. 기본 선택은 1×이며 0.5×·1×·2×·5×를 순환한다. 100ms마다 단조 경과시간×60×선택 배속으로 화면 커서를 진행한다. 사건 모드는 기존 초 단위 기록을 조회하고 평균 대기 모드는 초 커서를 누적한 뒤 해당 분의 기록을 조회한다. 배속은 엔진의 이동·배차·문 시간을 바꾸지 않는다. 아래 과거의 초기4배·실제1초당1초 및 평균 모드 고정 틱 설명보다 이 정책을 우선한다.

2026-12-05 플로팅 챗봇 헤더 드래그: 헤더 아이콘·제목·시점 영역에서 이동하며 현재 세션의 위치를 보존한다. 작은 창에서는 부모 높이의 20%(최대120px)를 세로 이동 공간으로 확보하고 팝업을 대시보드 경계 안으로 제한한다.

원화관 입구 운영 설정(2026-12-02): 선택적 data/campus_entrances.csv가 명시한 강의동의 외부 WALK 끝점을 등록 출입층으로 대응시킨다. DataLoader.loadModel의 CSV/DB 공통 단계에서 적용하므로 DB 원본/생성 CSV를 수정하지 않고 같은 모델을 만든다. 거리·용량·DB link ID는 유지하고 학생/시간표의 층번호는 바꾸지 않는다. 이 설정도 Main.settingsVersion에 포함한다. 부분 데이터셋에 없는 건물은 적용하지 않으며 중복/없는 층/소속 불일치/근거 누락은 입력 오류로 거부한다. 지도는 실제 WALK 간선이 연결한 유일 출입층을 사용한다. 원화관은 외부→2층 로비, 1층은 계단, 승강기 두 대는2~6층이다.

지도 범례는 오른쪽 아래 버튼으로 접기/펼치기를 전환하고 실제 보이는 영역만 지도 입력에서 제외한다. 운행/보행망 안내는 지도 안의 배지 대신 층 뷰 버튼 옆 회색 JLabel에 같은 스냅샷 문구와 툴팁으로 표시한다.

2026-12-02 지도 조작: CampusMapPanel은 전체 맞춤 배율을 기준으로 50~400% 확대/축소와 왼쪽·가운데 버튼 드래그 이동을 제공한다. 휠은 포인터 아래 배치 좌표를 유지하고 버튼은 화면 중심에서 확대한다. 화면 변환을 그리기·건물/보행로 선택에 함께 적용하며 4px 이상 드래그는 클릭으로 처리하지 않는다. 확대 비율·범례는 화면에 고정하고 전체 맞춤으로 배율/이동량을 초기화한다. 스냅샷 갱신은 뷰를 유지하며 챗봇의 지도 이동은 선택 대상이 화면 밖이면 보이는 위치로 이동한다. 엔진 좌표·인원·시각·선택 의미는 변경하지 않는다.

2026-12-02 층 상세 UI: FloorStackPanel의 집중 보기는 층 점유 카드·층 사이 계단 카드·호기별 수직 승강로를 같은 층 중심선으로 정렬한다. 실제 등록된 모든 호기를 표시하고, 차량 위치만 기존 연속 층 좌표로 보간한다. 탑승/유효 한도·방향/문 단계·대기는 같은 스냅샷 값이며 운행 정보 미제공이면 위치를 만들어 그리지 않고 수요/미제공을 표시한다. 등록 정원 없는 층/계단은 점유율 미정이다. 작은 창에서는 필요한 가로/세로 스크롤을 제공하며 paint 중 레이아웃을 변경하지 않는다. 전체 건물 요약과 계산 모델은 유지한다.

2026-11-30 #141: [LLM 중심 대화 계약](../models/CHATBOT_SEMANTIC_CONVERSATION.md)은 자유 문장/맥락을 SemanticConversation의 LLM action 해석으로 넘기고, Java의 실행 검증·기존 QueryService/ChatAnswer·수치 카드/이동을 재사용한다. 기존 룰 기반 API와 앱 경로를 구분한다. 범용 도구 루프·계산 엔진 변경은 포함하지 않는다.

2026-11-30 통합: [챗봇·사건 모드 연결](../models/ELEVATOR_CHAT_INTEGRATION.md)은 ApplicationOptions→CSV/DB 로더→Main.createEngine→기존 스냅샷/QueryService를 사용한다. GUI의 분 질의와 초 재생은 정각 정렬/초 커서 동기화로 연결하고 표시 요일은 develop의 월~금 정책을 따른다. 사건 모드의 표시 시작은 최소09:00이며 실제 출발/미계상은 보존한다. 현재34묶음이며 PR #138의 통합 계약이다.

2026-11-30 후속: [현재 상태 기반 선택](../models/ELEVATOR_LIVE_CHOICE.md)은 createLivePlans/LiveJourneyPlan→CampusElevatorSimulation.createLive의 실제 CHOICE→현재 그룹의 독립 예측→기존 가중치 비교를 연결한다. 기존 고정 계획 API는 유지한다. Builder가 보관한 진행 사건의 잔여를 재사용하고 대기자 목적층은 공개 방향 끝층으로 근사하며, 미래 공통 큐/실제 콜백은 복제하지 않는다. 기존 배차/계단 계산·생성 후 불변 조회는 유지하며 현재 러너는31묶음이다.

2026-11-30 후속: [초 단위 Swing 재생](../models/ELEVATOR_SECONDS_PLAYBACK.md)은 SimulationEngine.snapshotAtSeconds → EventCampusSimulation → 학생/보행/칸의 동일 시각 조회를 사용한다. GUI 초 커서와 System.nanoTime 경과시간×배속은 계산 사건을 변경하지 않으며 위치만 실제 이동 구간에서 연속 계산한다. 기본 평균 대기 모드/분 단위 추이·Export는 유지한다. 현재 러너는30묶음이다.

2026-11-29 후속: [Main·GUI·Export 연결](../models/ELEVATOR_APP_TIMELINE.md)은 `--elevator-events`에서 ElevatorEventLoader/AreaLoader → SimulationEngine/EventCampusSimulation → CampusJourneyPlanner → CampusElevatorSimulation의 주간 사건 기록을 기존 Occupancy·WalkMetrics와 불변 호기 상태로 변환한다. 층/통계 화면은 실제 모델 탑승과 유효 한도를 표시한다. 기본 실행은 유지하며 현재 러너는29묶음이다. 아래 이전 단계의 미연결/테스트 수는 당시 기준이다.

2026-11-29 [객실 면적 제한](../models/ELEVATOR_AREA_LIMIT.md): 불변 면적 프로필을 실행 설정에 선택적으로 연결하고 단일 코어/그룹 배차가 같은 유효 한도를 쓴다. 스냅샷은 등록 정원/유효 한도/면적 점유율을 구분한다. [학교 호기별 입력](../models/SCHOOL_ELEVATOR_AREA_SCENARIO.md)은 io의 CSV 로더 → model의 불변 프로필 맵 → simulation의 명시적 변환으로 연결한다. 재게시 파생 면적/1인0.21㎡ 가정/사용자 선택 순간 상한80%이며 실측/기본값이 아니다. 현재 러너는 28묶음이다. Main/GUI 연결은 후속이다.

2026-11-29 [보행·엘베 공통 시간축](../models/WALK_ELEVATOR_TIMELINE.md): 네트워크/WalkScenario 생성자가 보행 진입 예약과 실제 그룹/차량 사건을 같은 Timeline에서 처리한다. WalkAdmission은 생성 중 자원이고 WalkFlowTimeline은 완료된 기록의 읽기 전용 조회다. WALK_QUEUE와 승강장/객실을 구분한다. 현재 러너는 26묶음이며 Main/GUI·객실 면적 제한은 후속이다.

2026-11-29 [자동 계획 API](../models/CAMPUS_JOURNEY_PLANNER.md): CampusJourneyPlanner가 등록 그룹/선택 설정과 시간표/그래프에서 구간을 생성한다. PedestrianPathFinder가 보행 및 미활성 건물의 계단 경로를 계산하고 SegmentedJourneyPlan이 그룹 비교/선택 기록과 기존 실행 계획을 만든다. 현재 러너는 25묶음이며 이전 단계의 현재 수치는 당시 기준이다.

## 복수 그룹·구간 계획 API (2026-11-29)

`ElevatorNetwork`는 같은 시작 시각의 명시적 그룹과 호기 단일 소유를 등록한다. `SegmentedJourneyPlan`은 각 선택 구간과 명시적 WALK 경로를 기존 `CampusJourneyPlan`으로 조립한다. `CampusElevatorSimulation` 네트워크 생성자는 모든 그룹 세션에 공통 Timeline을 주어 실제 하차 → 보행 → 다른 그룹 호출을 같은 큐에서 처리한 뒤 그룹별 불변 결과로 동결한다. 기존 단일/한 그룹 API는 유지한다. 출입층/그룹 자동 추론·실외 경로 생성·Main/GUI·보행 병목은 후속이다. [복수 그룹 모델](../models/MULTI_GROUP_ELEVATOR_MODEL.md)을 따르며 현재 러너는 24묶음이다. 아래 이전 단계의 제약은 당시 API 범위다.

## 계단·엘리베이터 선택 API (2026-11-29)

`ModeChoicePlanner`는 한 그룹에 대해 보행·계단 경로와 WALK 접근/한 번 승차/WALK 이탈 경로를 생성하고 명시적 예상 비용으로 선택한다. `ModeChoiceJourneyPlan`은 선택 기록과 기존 `CampusJourneyPlan`을 만들어 `CampusElevatorSimulation`에 전달한다. 경로 탐색은 선택 전용이며 기존 `RouteFinder`의 평균 대기 경로와 캐시를 변경하지 않는다. 고정 예상 대기/방향 가중치와 실제 사건 시간을 분리하며 임의 조회·동시 호출에 공유 가변 상태를 사용하지 않는다. Main/GUI·복수 그룹·보행 병목은 아직 미통합이다. 계약·예시는 [선택 모델](../models/ELEVATOR_MODE_CHOICE.md)을 따른다. 현재 러너는 23묶음이며 아래 과거 기준 표와 구분한다.

## C920 두 대의 3차원 출입 측정 검토

2026-11-15 후속: Grounding DINO tiny의 문 후보 검출과 영상 윤곽·스테레오 기하 검사·운영자 승인 경로를 추가했다. 초기 설정용이며 Pi 라이브 추론과 분리된다. [자동 문 설정](../../../vision/docs/AUTO_DOOR.md)을 따른다. 생성 이미지 기능 시험은 확인했으나 실제 문 탐지 정확도는 여전히 미검증이다.

사용자 지정 장비는 C920 두 대와 Raspberry Pi 5 8GB다. [측정 아키텍처](../../../vision/docs/ARCHITECTURE.md)에 따라 2026-11-15 Python 실행 코어를 구현했다. YOLOX-tiny HumanArt·RTMPose-s·ByteTrack과 좌우 대응·삼각측량·문 통과면 판정·SQLite 저장을 연결했으며 노캠 합성 입력, 녹화 재생, 보정, 수동 문 등록과 실험용 라이브 경로를 제공한다. 실행은 [절차서](../../../vision/docs/RUNBOOK.md), 검증 범위는 [결과](../../../vision/docs/TEST_RESULTS.md)를 따른다. 문 자동 인식, 현장 정확도와 Pi 5 처리 성능은 미검증이며 Java 시뮬레이터와 별도 비전 처리의 경계는 유지한다.

기준: 2026-11-11 develop `18b9a73`. 이 문서는 현재 구조와 설계 이유를 설명한다. 요구 범위는 [요구사항](../requirements/REQUIREMENTS.md), 입력·출력 형식은 [데이터](../data/DATA.md), 가정의 근거는 [출처](../../../../docs/data/SOURCES.md)를 따른다. 과거 전환 과정과 비교표는 [정리 전 설계 기록](../archive/plans/FLOOR_MODEL_TRANSITION.md)에 보존한다.

## 레이어와 책임

계산의 중심 의존 방향은 `gui → simulation → algorithm → model`이다. CSV 로더는 model을 구성하고 ReportGenerator는 계산된 스냅샷을 출력한다. 운영 코드가 test 패키지에 의존해서는 안 된다. Java 앱은 JDK 표준 라이브러리만 사용한다.

| 영역 | 책임 |
| --- | --- |
| Main | CSV·지도·승강기·보행 설정 로딩 → 엔진 구성 → EDT의 프레임 표시 |
| model | Campus·Building·Floor·Link·Elevator·시간표·시나리오. 로딩 뒤 읽기 전용으로 취급 |
| algorithm / RouteFinder | 학생 속도별 Dijkstra 비용·선택 간선·물리 거리 캐시 |
| simulation / SimulationEngine | 이동 계획·하루 범위·요일/시각 스냅샷 |
| QueuedSimulation | 요일별 결정론적 이벤트 사전 계산과 조회 기록 |
| Transit | 한 번 이동의 선택 Link 목록·간선별 누적 시간·현재 간선/승강장 위치 |
| Occupancy / WalkMetrics | 스냅샷의 층·간선·노드 대기와 보행 분석 집계 |
| CongestionAnalyzer | 건물·층·계단 점유율 판정. 보행 시나리오와 승강기 수요 판정은 분리 |
| io | DataLoader·WalkScenarioLoader·ElevatorLoader·ReportGenerator·Json |
| gui | 프레임·지도·층·통계·질의응답·시간 탐색. 커서는 GUI에만 존재 |
| Export | 엔진 계산 결과를 목업용 JSON으로 출력 |
| test | 자체 러너 17묶음. 운영 코드의 의존 대상이 아님 |

앱 안의 `pipeline/`은 CSV 검증·PostgreSQL 적재, 별도 앱 `apps/vision/`은 사람 탐지 모델과 출력 계약을 다룬다. GUI의 DB 직접 조회·비전 실시간 연동이 구현됐다는 뜻은 아니다.

## 기동과 데이터 흐름

1. `DataLoader.load(data/generated)`가 기본 그래프·학생·시간표를 읽고 등록 무결성을 검사한다.
2. 지도는 `data/campus_places.csv`·`campus_walks.csv`와 선택적 생활관 표시명 CSV를 사용한다. 표시명은 계산용 식별자를 바꾸지 않는다.
3. `ElevatorLoader`가 활성 호기의 모든 정차 층 쌍을 등록한다. 잘못된 파일은 전체 검증 단계에서 거부해 부분 등록을 남기지 않는다.
4. `WalkScenarioLoader`가 폭·처리율·시간창을 읽는다. 시나리오 용량과 Link의 동시 점유 capacity를 구분한다.
5. `SimulationEngine`이 필요한 속도별 경로 캐시를 생성하고 이동·대기 이벤트를 사전 계산한다.
6. `CampusFlowFrame`이 동일 엔진의 스냅샷을 지도·층·통계에 표시한다. `DaySeries`는 배경에서 계산한다.

기본 CSV 그래프는 115개 Floor·127개 Link이며 기본 승강기 15대의 간선 207개를 추가하면 334개다. 데이터 행 수·생성 순서는 [데이터 안내](../data/DATA.md)에 모은다. 하루 조회는 기본적으로 09:00부터 가능하다. 등교나 이동이 그보다 일찍 시작되는 데이터는 해당 시점까지 포함하며, 종료 시각은 시간표와 실제 이동 종료를 반영한다.

## 그래프와 등록 규약

노드는 `Floor`다. `Building`은 층 집계와 지도 위치를 담는다. 강의실은 층 정원의 산출 근거이며 별도 경로 노드가 아니다. 실외 JUNCTION·ENTRANCE와 비강의 장소도 정원 0인 Floor로 연결한다.

Floor·Link는 등록 객체 동일성으로 구분한다. Campus는 건물 ID·이름과 층 ID 중복, 등록되지 않은 층 인스턴스의 간선 참조를 변경 전에 거부한다. 동일 층 쌍의 STAIR·ELEVATOR와 여러 호기의 병렬 간선을 보존한다.

계단은 인접 층을 잇고, WALK는 합류점·대표 진입점 기반 실외망을 잇는다. ElevatorLink는 호기의 등록 정차 층 쌍을 직접 연결해 한 번의 탑승에 평균 대기를 한 번만 적용한다. 계단 개수 입력은 용량 배수에 사용하며 현장 확인된 시설 수로 단정하지 않는다.

## 경로와 소요 시간

`Link.getTravelMinutes(speed)`가 이동 시간 계산을 맡는다. STAIR·WALK는 유효 속도 `max(0.1, speed)`를 사용한다. ELEVATOR는 평균 대기 + 문 개폐·승하차 + 층 높이 차이/정격속도다.

`getRoutingCost(speed)`는 학생별 시간 비교를 위한 등가 비용이다. STAIR·WALK는 기존 거리 비용을 유지해 동률 변화를 줄이고 승강기는 고정 시간을 포함한다. 계단의 20m는 물리 길이가 아닌 등가 거리다.

RouteFinder는 모든 출발 층의 선택 Link와 물리 거리를 생성 시 계산하고 조회에서는 변경하지 않는다. 승강기가 있으면 엔진은 실제 학생들의 서로 다른 속도별 캐시를 미리 만든다. `findLinks`가 선택된 간선 객체를 반환하므로 Floor 쌍으로 이동 수단을 다시 추측하지 않는다. GUI의 계단 조회도 종류를 지정한다.

Transit은 간선별 소요 시간을 누적한다. 같은 시각에 이동자는 실제 간선 하나 또는 승강장 대기 위치에만 집계한다. 평균 대기·시간 비용·입력 제약의 상세는 [엘리베이터 모델](../models/ELEVATOR_MODEL.md)을 따른다.

### 별도 단일 호기 운행 코어

`simulation.elevator.SingleCarSimulation`은 명시적으로 주어진 단일 호기·수요·실행 설정을 생성 시 사건 계산하고, 승차/하차 완료 구간과 차량 상태를 읽기 전용으로 조회한다. 방향·정원·만원 미탑승·문/승하차 시간을 처리하지만 Main/기존 SimulationEngine에는 연결하지 않았다. 운영 CSV의 평균 대기 및 현재 경로 캐시는 그대로다. [단일 호기 모델](../models/SINGLE_CAR_ELEVATOR_MODEL.md)에 정책·정보 경계·0초 서비스·동시 사건·조회 규칙을 기록한다. `ElevatorRide.earliestNextRequestSeconds`는 후속 입력용 보조 계산이다. `CampusElevatorSimulation`은 등록 학생·당일 시간표·명시적 경로/계획 출발을 같은 내부 사건 큐에서 실행하는 [캠퍼스 어댑터](../models/CAMPUS_ELEVATOR_TIMELINE.md)다. 실제 보행 완료/하차 뒤 다음 호출을 생성해 차량 상태를 유지하고 지각을 후속 일정에 전파한다. 그룹 생성자도 같은 사건 큐에서 실제 보행/하차를 후속 배차로 연결한다. 보행 처리율 병목·복수 그룹·수단 선택·Main/GUI 연결은 후속 범위다.

### 별도 가상 그룹 배차

`GroupElevatorSimulation`은 동일 정차층의 명시적 `ElevatorGroup`에 승객별 요청을 미완료 작업량/정원·직접 주행 시간·ID 순으로 배정한다. 모든 차량·학생 활동·그룹 배차를 공통 Timeline의 시간/종류/요청 ID/호기 ID/순번으로 처리해 미래 완료 정보로 과거 배차를 결정하지 않는다. 각 차량 코어를 유지하고 생성 후 불변 배정/차량 결과를 제공한다. [그룹 정책](../models/ELEVATOR_GROUP_DISPATCH.md)은 요청별 배정·대기 인원 관측의 가상 가정을 명시한다. `CampusElevatorSimulation(ElevatorGroup, 요일, 계획)`은 같은 그룹 세션에 동적 학생 호출을 연결한다. Step은 계획 대표 간선과 실제 배정 호기의 등록 간선을 구분하고 스냅샷은 실제 간선으로 집계한다. 실제 버튼 통합/재배정·복수 그룹·수단 선택·Main/GUI는 미연결이다.

## 상태·대기와 조회 순수성

학생 상태는 수업 중 / 출발 전 / 이동 중 / 도착 후 대기 / 미계상의 다섯 가지다. 층 점유는 수업과 전후 체류, 이동은 간선 이동과 진입·승강장 대기로 구성한다. 미계상에는 등교 전·귀가 뒤·장시간 공강이 포함되며 실제 캠퍼스 전체 재실 인원은 아니다.

출발 시각은 실제 소요 시간에서 역산하고 직전 수업 종료를 제약으로 적용한다. 분산은 학번 기반으로 결정하며 난수를 넣지 않는다. 현재 행동 정책은 수업 전 기준 창 10분·출발 분산 3분·수업 후 체류 5분이고 실측으로 검증된 값이 아니다.

보행 시나리오 또는 승강기가 있으면 QueuedSimulation을 사용한다. 요청 시각, 동시 요청의 학번·이벤트 순서로 하루 이벤트를 미리 계산한다. 보도 양방향은 같은 진입 처리율을 공유하고 승강기는 독립 평균 대기 시간을 적용한다. 지연은 후속 이동과 수업 도착에도 반영한다. 실제 도착 전 수업 정각에 강의 층으로 옮기지 않는다.

`snapshotAt(day, minutes)`는 완성된 기록을 읽고 해당 시점의 집계를 만든다. 모델·경로·이벤트 기록은 조회 중 진행되지 않는다. 반복·되감기·동시 조회의 결과가 같아야 한다. 상태 경계는 1e-9분 부동소수점 허용 오차를 사용하고 이벤트 정렬은 원래 시각 순서를 유지한다.

대기는 이동 하위 집계이며 층 점유·객실 이용 수요에 중복 가산하지 않는다. 실제 줄 길이·역류·호기 배차·만원 미탑승을 구현한 모델은 아니다.

## 혼잡도와 모델별 해석

| 대상 | 해석 |
| --- | --- |
| 건물·층·계단 | 현재 인원/양수 정원. 50% 미만 LOW, 50~80% 미만 MEDIUM, 80% 이상 HIGH |
| 용량 0 | 기존 비율 계산은 0으로 방어. WALK에서는 용량 미정이며 통행 불가·안전 판정이 아님 |
| WALK 시나리오 | 별도 폭·처리율로 밀도·수요·대기·지연 계산. 대기 발생은 예측 정체, 무대기 수요/용량>1은 병목 예상 |
| 승강기 | 평균 대기와 동시 이용 수요. 참고 정원을 실제 점유율·처리 용량으로 쓰지 않음 |

층 점유율은 좌석 수를 분모로 하므로 100%를 넘을 수 있으며 임의로 제한하지 않는다. 위 상태는 현장 안전 기준이 아니다. [보행 모델](../models/BOTTLENECK_MODEL.md), [출처와 가정](../../../../docs/data/SOURCES.md)을 함께 읽는다.

## 화면과 출력

Swing 변경은 EDT에서 한다. 챗봇 API 호출은 SwingWorker에서 처리하고 성공·실패·취소 모두 진행 상태를 해제한다. 화면의 요일 탐색은 월~금이며 주말에 현재 시각을 적용하면 월요일로 표시한다. 하단에는 시각 선택과 재생 조작을 표시한다. 크기·건물 선택 변경 때 층 화면 높이를 갱신하고 paintComponent에서 레이아웃을 바꾸지 않는다.

조회 커서는 GUI가 소유한다. 하루 끝 정각을 포함하고 다음 분에 다음 요일로 넘어간다. 실제 시계 갱신은 사용자가 선택한 시점을 덮지 않는다. 프레임 해제 시 재생·시계·크기 보정 타이머를 중지한다.

지도는 실제 Link 인원과 같은 보행 형상을 사용한다. 층 화면은 계단 막대와 승강기 대기·수요를 구분한다. 표시명과 내부 키도 구분한다.

목업 갱신은 다음 순서다. 이 문서 정리에서는 HTML·JSON을 재생성하지 않는다.

```powershell
java -cp out campusflow.Export
python tools/build_mockup.py
```

`build/simdata.json`은 엔진 결과이고 `tools/mockup_template.html`은 표현을 맡는다. `docs/mockup.html`을 직접 수정하거나 자체 대기 계산을 넣지 않는다. CSV의 20열·대상별 합산 규칙은 [데이터 안내](../data/DATA.md#결과-출력)에 있다.

## 남은 제약과 변경 위치

현장 폭·출입 가능성·층/호기 대응·계단 용량·실제 학생 행동·출발지 비중은 미검증 또는 결정 대기다. 미확인 값을 0이나 추정 기본값으로 숨기지 않는다. 설정 전체를 한 properties 파일로 모으는 방식은 구현되지 않았다.

| 변경 | 기준 위치 |
| --- | --- |
| 교시 | data/periods.csv |
| 층·정원·등가 계단·출발지 배분 | tools/extract.py 및 원천 CSV, 생성 후 회귀 검증 |
| 장소·보행 형상 | campus_places.csv·campus_walks.csv → 추출기 |
| 보행 처리율·승강기 시간 | 각 시나리오 CSV와 모델 문서 |
| 층·계단 임계값 | CongestionAnalyzer |
| 출발 창·분산·체류 | SimulationEngine |
| 틱·배속·테마·시간 커서 | CampusFlowFrame·Theme |
| 재실 실측·비전 연동 | vision 계약·요구사항의 별도 범위 |

검증 명령과 현재 결과는 [품질 안내](../../../../docs/quality/DEFECTS.md), 과거 실패 재현과 설계 선택은 [아카이브](../archive/README.md)를 따른다.
