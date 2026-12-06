# CampusFlow 문서

이 앱은 `apps/campusflow`에서 실행한다. 전체 저장소 구성은 [루트 README](../../../README.md), 비전은 [별도 앱](../../vision/README.md)을 따른다.

| 목적 | 문서 |
|---|---|
| 현재 설계와 레이어 | [아키텍처](architecture/ARCHITECTURE.md) |
| 요구사항과 LLM 계획 | [요구사항](requirements/REQUIREMENTS.md), [자연어 질의응답 계획](requirements/LLM_QA_USAGE_PLAN.md) |
| 입력·출력 데이터 | [데이터](data/DATA.md), [합성 원천](../data/simulation_source/README.md) |
| 보행·승강기 모델 | [병목](models/BOTTLENECK_MODEL.md), [보행망](models/WALK_NETWORK.md), [평균 대기 승강기](models/ELEVATOR_MODEL.md), [운행 모델 구현 계약](models/ELEVATOR_OPERATION_PLAN.md), [단일 호기 코어](models/SINGLE_CAR_ELEVATOR_MODEL.md), [캠퍼스 시간축](models/CAMPUS_ELEVATOR_TIMELINE.md), [그룹 배차 기준](models/ELEVATOR_GROUP_DISPATCH.md), [계단·엘베 선택](models/ELEVATOR_MODE_CHOICE.md), [복수 그룹·구간 계획](models/MULTI_GROUP_ELEVATOR_MODEL.md), [학교 이동 계획 자동 생성](models/CAMPUS_JOURNEY_PLANNER.md), [보행·엘베 공통 시간축](models/WALK_ELEVATOR_TIMELINE.md), [객실 면적 제한](models/ELEVATOR_AREA_LIMIT.md), [학교 호기별 면적 시나리오](models/SCHOOL_ELEVATOR_AREA_SCENARIO.md), [Main·화면·Export 연결](models/ELEVATOR_APP_TIMELINE.md), [엘베 칸 초 단위 재생](models/ELEVATOR_SECONDS_PLAYBACK.md), [현재 상태 ETA·도착 시 선택](models/ELEVATOR_LIVE_CHOICE.md) |
| 챗봇·사건 운행 통합 | [시작 옵션·질의 시각·검증 범위](models/ELEVATOR_CHAT_INTEGRATION.md) |
| LLM 중심 대화 | [실행·맥락·검증 계약](models/CHATBOT_SEMANTIC_CONVERSATION.md), [전체 요약·전체 순위·호기 현황](models/CHATBOT_CAMPUS_VIEWS.md), [조사/간극](research/CHATBOT_SEMANTIC_PARSING_REFERENCES.md) |
| 화면 자료 | [엔진 기반 목업](mockup.html), [설계 화면](design-spec.html) |
| 조사·보고서·과거 기록 | [승강기 조사](research/ELEVATOR_RESEARCH.md), [승강기 시뮬레이션 참고 조사](research/ELEVATOR_SIMULATION_REFERENCES.md), [이동·승강기 연산 아키텍처](research/elevator-architecture/index.html), [보고서 폴더](report/), [아카이브](archive/README.md) |
| 공용 DB 접속·운영 | [MySQL 관리자](guides/POSTGRESQL_SETUP.md), [MySQL 팀원](guides/POSTGRESQL_TEAM_GUIDE.md), [파이프라인](../pipeline/README.md) |
| 공통 출처와 결함 | [출처 원본](../../../docs/data/SOURCES.md), [품질 이력](../../../docs/quality/DEFECTS.md) |

과거 보고서/아카이브는 작성 당시의 코드·수치·장비·경로 기록이다. 현재 구현 여부와 현장 검증 상태를 현재 앱 코드·설정·검증 기록과 구분한다. 공통 출처/결함 원본을 이 폴더에 복제하지 않는다.

- [챗봇 계단·승강기 시간 비교](models/CHATBOT_ROUTE_COMPARISON.md): 기존 탐색/ETA 재사용·출발/기한·관측 경계.
