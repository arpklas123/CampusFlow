# 문서 목차

2026-11-30 통합: [챗봇·사건 운행 통합 계약](../apps/campusflow/docs/models/ELEVATOR_CHAT_INTEGRATION.md)은 시작 옵션과 분 질의/초 재생의 연결을 설명한다. PR #138에 포함하는 통합 검증 기록이며 아래 기준 develop 이력과 구분한다.

## 모노레포의 현재 진입점 (2026-11-16)

- [전체 아키텍처](ARCHITECTURE.md) / [경로 재배치 안내](RELOCATION.md)
- [CampusFlow 문서](../apps/campusflow/docs/README.md): 요구사항·모델·데이터·조사·과거 학교 보고서
- [Vision 문서](../apps/vision/docs/CODE_ARCHITECTURE.md): 실행 코어·모델·문 후보·검증
- [출처 원본](data/SOURCES.md) / [공통 결함 이력](quality/DEFECTS.md)

아래 기존 문서 목록은 링크를 새 위치에 맞춘 상세 색인이다. 각 앱의 직접 실행 명령은 해당 앱 README의 작업 디렉터리를 따른다.

정리 기준: 2026-11-11 develop `18b9a73`. 역할별 우선순위는 [루트 README](../apps/campusflow/README.md#문서-체계와-읽는-순서)를 따릅니다.

문서는 `requirements/` 요구사항, `architecture/` 현재 설계, `models/` 계산 모델,
`data/` 데이터·출처, `guides/` 설치·운영, `quality/` 결함·검증,
`research/` 조사 근거, `archive/` 과거 기록으로 나눈다. 도구·원천 폴더의 README는 해당 위치에 유지한다.

## 작업별 읽는 순서

| 작업 | 순서 |
| --- | --- |
| 처음 실행 | [빠른 실행](../apps/campusflow/README.md#빠른-실행) → [데이터](../apps/campusflow/docs/data/DATA.md) |
| 기능 개발·수정 | [공통 규칙](../apps/campusflow/AGENTS.md) → [요구사항](../apps/campusflow/docs/requirements/REQUIREMENTS.md) → [아키텍처](../apps/campusflow/docs/architecture/ARCHITECTURE.md) → 해당 모델 → [품질 안내](quality/DEFECTS.md) |
| 모델 해석·보정 | 해당 모델 → [자료 출처](data/SOURCES.md) → 상세 조사 → 설정 CSV |
| 데이터 갱신 | [데이터](../apps/campusflow/docs/data/DATA.md) → [합성 원천](../apps/campusflow/data/simulation_source/README.md) → [파이프라인](../apps/campusflow/pipeline/README.md) |
| DB 접속·운영 | [팀원 접속](../apps/campusflow/docs/guides/POSTGRESQL_TEAM_GUIDE.md) / [관리자 구축·운영](../apps/campusflow/docs/guides/POSTGRESQL_SETUP.md) |
| 비전 검증 준비 | [비전 계약](../apps/vision/README.md) → [모델 식별](../apps/vision/models/README.md) → 요구사항 |

## 현재 기준 문서

| 문서 | 역할 |
| --- | --- |
| [요구사항](../apps/campusflow/docs/requirements/REQUIREMENTS.md) | 요구 범위·상태·인수 기준·결정 대기 사항 |
| [아키텍처](../apps/campusflow/docs/architecture/ARCHITECTURE.md) | 패키지 책임·기동·경로·집계·화면과 출력 |
| [보행망](../apps/campusflow/docs/models/WALK_NETWORK.md) | 실외 노드·대표 진입점·형상·지도와 간선 대응 |
| [보행 병목](../apps/campusflow/docs/models/BOTTLENECK_MODEL.md) | 폭·처리율·수요·진입 대기·지연·판정 |
| [엘리베이터](../apps/campusflow/docs/models/ELEVATOR_MODEL.md) | 호기 입력·시간 경로·평균 대기·수요 표시 |
| [현재 상태 ETA·도착 시 선택](../apps/campusflow/docs/models/ELEVATOR_LIVE_CHOICE.md) | 사건 모드의 공개 상태 기반 예측·계단 기준선 유지·실제 도착 선택 |
| [데이터](../apps/campusflow/docs/data/DATA.md) | 파일 역할·생성 흐름·공통 스키마·표시명·출력 |
| [자료 출처](data/SOURCES.md) | 공식 자료·합성·문헌·사용자 결정·가정의 구분 |
| [품질 안내](quality/DEFECTS.md) | 결함 상태 요약·검증 결과·상세 이력 |
| [관리자 가이드](../apps/campusflow/docs/guides/POSTGRESQL_SETUP.md) | MySQL 서버·계정·방화벽·적재 확인·운영 |
| [팀원 가이드](../apps/campusflow/docs/guides/POSTGRESQL_TEAM_GUIDE.md) | Tailscale 가입·정보 제출·DBeaver 접속·조회 |
| [파이프라인](../apps/campusflow/pipeline/README.md) | Java CSV 검증·PostgreSQL 교체 적재 도구 |
| [합성 원천](../apps/campusflow/data/simulation_source/README.md) | 합성 학생·수강배정·자격 규칙·재생성·한계 |
| [비전](../apps/vision/README.md), [기준 모델](../apps/vision/models/README.md) | 탐지 입출력·검증 조건·모델 출처·해시 |

## 기능 도입 계획

| 문서 | 범위와 상태 |
| --- | --- |
| [LLM 자연어 질의응답 사용 계획](../apps/campusflow/docs/requirements/LLM_QA_USAGE_PLAN.md), [Word](../apps/campusflow/docs/report/CampusFlow_LLM_QA_사용계획_20261111.docx) | 질문 해석·엔진 조회·근거 답변, 오류 대응, 단계별 일정과 평가 계획. API 연결·기능 구현 전 계획이며 Word는 같은 내용의 공유용 사본 |

## 조사 자료와 보관 원문

| 자료 | 범위·주의 |
| --- | --- |
| [엘리베이터 조사](../apps/campusflow/docs/research/ELEVATOR_RESEARCH.md) | 2026-11-02 등록 사양 20대. 정차·권한·시간의 실측 자료가 아님 |
| [예비 거리표](../apps/campusflow/docs/research/distances/README.md), [CSV 안내](../apps/campusflow/data/reference/README.md) | 건물 쌍 45개 지도 기반 추정. 운영 WALK 간선으로 치환하지 않음 |
| [거리 Word](../apps/campusflow/docs/distances/CampusFlow_distance_measurements.docx) | 해당 지도 캡처의 축척과 런타임 축척 구분 |
| [요구사항 Word](../apps/campusflow/docs/CampusFlow_요구사항명세서.docx) | 현재 MD와 자동 동기화되지 않음 |
| [회의록 1~4차](../apps/campusflow/docs/report/CampusFlow_회의록_1-4차.docx) | 당시 내부 회의 기록 |
| [2차개발 Word](<../apps/campusflow/docs/report/CampusFlow 2차개발 회의록_1005.docx>), [PDF](<../apps/campusflow/docs/report/CampusFlow 2차개발 회의록_1005.pdf>) | 실제 파일명·형식 유지 |
| [5차 회의록](../apps/campusflow/docs/report/CampusFlow_5차_회의록.docx) | 당시 내부 회의 기록 |
| [10월 27일 회의 안건](<../apps/campusflow/docs/report/CampusFlow_1027_회의전 안건 작성.docx>) | 당시 제안·안건 |
| [현재 시각·시간 이동 회의 안건](<../apps/campusflow/docs/report/CampusFlow_현재시각 시간이동 회의안건.docx>) | 당시 제안·안건 |
| [목업](../apps/campusflow/docs/mockup.html), [설계 HTML](../apps/campusflow/docs/design-spec.html), [DB 설계 HTML](../apps/campusflow/pipeline/docs/csv-db-design.html) | 기존 위치 유지. 목업은 Export·템플릿으로 생성하며 직접 편집하지 않음 |

엑셀은 기존 `data/`·`data/simulation_inputs/`, 바이너리 회의 자료는 `docs/report/`에 남는다. 이번 정리는 마크다운만 대상으로 하며 Word·PDF·HTML 본문을 갱신하거나 다시 검증한 작업은 아니다.

## 과거 기록과 기존 경로

[archive](../apps/campusflow/docs/archive/README.md)에 종료된 계획·PR 초안·상세 검토를 보관한다. 문서 머리의 시점과 현재 문서 링크를 확인한다.

CSV·코드 주석을 변경하지 않기 위해 기존 [ARCHITECTURE.md](ARCHITECTURE.md), [DEFECTS.md](../apps/campusflow/docs/DEFECTS.md), [WALK_NETWORK.md](../apps/campusflow/docs/WALK_NETWORK.md), [생활관 변경안 경로](../apps/campusflow/docs/changes/DORM_DISPLAY_NAMES.md)에는 위치 안내만 남겼다. 새 참조는 위 표의 기준 문서로 연결한다.
