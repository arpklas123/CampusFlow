# 모노레포 아키텍처

2026-12-01 후속: [챗봇 시간 비교](../apps/campusflow/docs/models/CHATBOT_ROUTE_COMPARISON.md)는 LLM의 route_compare 조건을 검증한 뒤 기존 RouteFinder/Link 시간과 관측 상태를 복원한 독립 Session.estimate로 연결한다. 실제 학생의 가중 선택 비용과 시간 기준 비교를 구분하며 원본 운행은 변경하지 않는다. 출발/도착 기한을 구분하고 기존 카드/등록 목적층 이동을 재사용한다.

2026-12-01 #143 후속: [전체 읽기 계약](../apps/campusflow/docs/models/CHATBOT_CAMPUS_VIEWS.md)은 CampusReadRequest/Result로 학교 전체 요약·전체 층/계단/보행로 순위·엘베 현황을 기존 엔진의 같은 스냅샷에 연결한다. 전체를 뜻하는 가짜 건물이나 운행 부작용 없이 기존 카드와 실제 등록 대상 이동을 재사용한다. 사건 탑승과 평균 수요/미제공 상태를 구분하며 시간 기준·DB/비전·운행 수식 경계는 유지한다.


2026-12-01 #142: [현행 의미 계약](../apps/campusflow/docs/models/CHATBOT_SEMANTIC_CONVERSATION.md)은 SemanticPrompt → LLM 의미 응답 → SemanticQueryAdapter의 참조/내부 조회 구성 → 기존 실행 검증/QueryService/카드로 분리한다. 전체 공개 장소 이름/별칭은 유지하되 내부 ID 객체/반복 필드를 줄였다. 정정은 revise/changes로 이전 의미에 변경만 적용한다. 고정 실 API 평가는 일반 모의 테스트와 별도이며 초기11/12의 지표 정정 오류를 보완한 현재12/12·추가정정5/5다. 아래 #141 초기 기록과 구분한다.


2026-11-30 #141: [LLM 중심 대화 계약](../apps/campusflow/docs/models/CHATBOT_SEMANTIC_CONVERSATION.md)은 자유 문장/맥락을 SemanticConversation의 LLM action 해석으로 넘기고, Java의 실행 검증·기존 QueryService/ChatAnswer·수치 카드/이동을 재사용한다. 기존 룰 기반 API와 앱 경로를 구분한다. 범용 도구 루프·계산 엔진 변경은 포함하지 않는다.

2026-11-30 통합: [챗봇·사건 모드 계약](../apps/campusflow/docs/models/ELEVATOR_CHAT_INTEGRATION.md)은 데이터 입력과 운행 모드를 독립 선택해 Main의 공통 엔진 공장으로 연결한다. 기존 질의는 분 단위를 유지하고 GUI를 같은 정각으로 맞춰 캡처한다. 사건 재생/답변 이동의 초 커서·평일 순환과 DB 설정 근거를 연결하며 비전/DB 스키마/모델 계수는 바꾸지 않는다. PR #138에 통합 수정과 검증을 함께 포함한다.

2026-11-30 후속: Java 사건 모드의 [현재 상태 ETA/도착 시 선택](../apps/campusflow/docs/models/ELEVATOR_LIVE_CHOICE.md)은 LiveJourneyPlan의 구간 의도→실제 도착 CHOICE→그룹 관측의 독립 가상 실행→기존 가중 비용 비교→실제 요청/이동으로 연결한다. 계단/배차·기본 평균 대기 실행은 유지한다. 미탑승 목적층은 방향 끝층 근사로 표시하며 미래 입력/실제 콜백을 예측에 복제하지 않는다. 주간 생성 뒤 조회는 계속 읽기 전용이고 DB/비전 경계는 변경하지 않는다.

2026-11-30 후속: [엘베 칸의 초 단위 Swing 재생](../apps/campusflow/docs/models/ELEVATOR_SECONDS_PLAYBACK.md)은 기존 사건 기록을 같은 double 초로 조회해 학생/보행/칸을 표시한다. 초 커서는 GUI에만 두고 읽기 전용 엔진/분 추이 경계를 유지한다. HTML·DB·비전 연결은 변경하지 않는다.

2026-11-29 후속: [Java 앱 연결](../apps/campusflow/docs/models/ELEVATOR_APP_TIMELINE.md)은 `--elevator-events`에서 명시적 호기별 운행/면적 입력과 기존 시간표를 Main·GUI·Export에 연결한다. io → model → 사건 엔진 → 기존 스냅샷 경계를 유지하며 생성 시 요일별 기록을 동결한다. 기본 평균 대기 실행은 유지한다. 아래 미연결 기록은 이전 단계 기준이며 DB/비전 경계는 바꾸지 않는다.

2026-11-29 [객실 면적 제한](../apps/campusflow/docs/models/ELEVATOR_AREA_LIMIT.md)은 Java 실행 설정의 선택적 불변 입력이다. 등록 사양과 유효 탑승 한도를 구분해 코어/배차/스냅샷에 일관되게 적용한다. [학교 호기별 시나리오](../apps/campusflow/docs/models/SCHOOL_ELEVATOR_AREA_SCENARIO.md)는 재게시 치수/파생 면적·명시적 1인 면적·사용자 선택 순간 상한80%를 각 호기에 연결한다. io → model 입력과 simulation 변환 경계를 지키며 Main/GUI·Export는 후속이다.

2026-11-29 [보행·엘베 공통 시간축](../apps/campusflow/docs/models/WALK_ELEVATOR_TIMELINE.md)은 기존 WALK 처리율과 실제 그룹 운행의 지연을 Java 내부 공통 큐로 연결한다. 생성용 진입 예약과 읽기 전용 보행 지표를 구분하며 Main/GUI·면적 제한·비전/DB 연계는 별도다.

2026-11-29 [학교 이동 계획 자동 생성](../apps/campusflow/docs/models/CAMPUS_JOURNEY_PLANNER.md)은 별도 시나리오 CSV 없이 등록 그룹/명시적 설정과 기존 시간표/그래프를 연결한다. 그룹 간 비교·미활성 건물 계단·출입층 판단·WALK 경로 생성은 Java 앱 내부 API이며 Main/GUI·비전/DB와는 별도다.

2026-11-29 후속: Java [복수 그룹/구간 계획](../apps/campusflow/docs/models/MULTI_GROUP_ELEVATOR_MODEL.md)은 명시적 그룹 등록부와 구간별 선택을 공통 사건 큐의 실행에 연결한다. 선택 → 고정 계획 → 실제 다그룹 운행 → 불변 조회 경계를 유지한다. 운영 그룹/출입구 자동 추론과 Main/GUI·보행 병목·비전/DB 통합은 별도다.

Java 시뮬레이터와 Python 비전을 `apps/` 아래의 독립 앱으로 관리한다. 각 앱은 자체 코드·데이터·설정·도구·문서·실행 환경을 소유한다.

```text
apps/campusflow/     시간표 CSV → Java 시뮬레이션 → GUI / Export
apps/vision/         카메라 / 합성 입력 → 3D 추적 → 출입 이벤트 / SQLite
docs/                전체 목차·출처 원본·공통 결함/검증 이력
```

- [시뮬레이터 상세 구조](../apps/campusflow/docs/architecture/ARCHITECTURE.md): gui → simulation → algorithm → model, io → model. JDK 표준 라이브러리만 사용한다.
- [비전 상세 구조](../apps/vision/docs/CODE_ARCHITECTURE.md): 프레임 정렬·사람/관절·좌우 대응·삼각측량·통과 판정·로컬 원장. Python 환경으로 독립 실행한다.
- [경로 대응과 실행 위치](RELOCATION.md): 기본 데이터 경로, 실행 스크립트, 지도 도구, 로컬 가상환경/가중치 이행 범위.

루트 실행 스크립트는 Java 앱의 작업 디렉터리를 맞추는 진입점이다. 비전의 기본 경로는 자체 파일 위치에서 계산한다. 앱 내부 구현을 서로 import하거나 운영 코드가 테스트에 의존하지 않는다.

결과 연계는 파일/API/DB 계약으로 다룬다. Java는 기본 CSV 실행과 프로젝트 MySQL 기본 입력의 선택적 읽기 전용 실행을 제공한다. 지도·시나리오는 프로젝트 CSV를 사용한다. 비전의 SQLite 원장과 Java의 기본 입력 DB는 별개이며, 비전 송신기·서버 수집과 Java의 비전 결과 자동 조회는 후속 범위다. 기존 PostgreSQL CSV 적재는 별도 보조 도구로 유지한다.

루트 [자료 출처](data/SOURCES.md)와 [품질 기록](quality/DEFECTS.md)은 하나의 원본이다. 앱별 README에서 이 공통 기록으로 연결한다. 과거 경로와 수치는 아카이브 작성 시점의 기록일 수 있다.

2026-11-29 Java 선택 정책: [계단·엘베 선택 모델](../apps/campusflow/docs/models/ELEVATOR_MODE_CHOICE.md)은 후보 경로 → 명시적 비용 비교 → 고정 `CampusJourneyPlan` → 기존 한 그룹 사건 운행을 연결하는 별도 API다. 선택용 가중치/예상 시간과 실제 운행 시간을 구분한다. 복수 그룹·보행 병목·Main/GUI 통합은 후속이며 비전·DB 경계는 바꾸지 않는다.
