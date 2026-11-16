# 과거 문서 보관

보관 기준: 2026-11-11 develop `18b9a73`. 계획·작업 지시·수치·검증 결과를 당시 맥락으로 보존한다. 현재 작업은 [문서 목차](../../../../docs/README.md)와 [루트의 우선순위](../../README.md#문서-체계와-읽는-순서)를 따른다.

| 문서 | 보관 이유 | 현재 안내 |
| --- | --- | --- |
| [1.5차 계획](plans/PHASE_1_5.md) | 병렬 간선·시간 비용 확장 전 계획. 기반과 평균 대기 모델이 후속 구현됨 | [아키텍처](../architecture/ARCHITECTURE.md), [엘리베이터](../models/ELEVATOR_MODEL.md) |
| [층 모델 전환 설계 기록](plans/FLOOR_MODEL_TRANSITION.md) | 정리 전 설계서 원문. 과거 전환표·비교 수치와 후속 업데이트를 함께 보존 | [현재 설계](../architecture/ARCHITECTURE.md) |
| [보행망 도입 기록](plans/WALK_NETWORK_2026-10.md) | 당시 노드 규모·고정 인원색·대기 미구현 설명 보존 | [현재 보행망](../models/WALK_NETWORK.md) |
| [생활관 변경안](changes/DORM_DISPLAY_NAMES.md) | 지도 대조·사용자 결정·변경 범위·당시 검증 | [표시명과 출발지](../data/DATA.md#생활관-표시명과-출발지), [출처](../../../../docs/data/SOURCES.md) |
| [생활관 PR 초안](changes/DORM_DISPLAY_NAMES_PR.md) | 당시 PR 본문·업로드 요청이며 현재 작업 지시가 아님 | [데이터](../data/DATA.md), [관련 PR #70](https://github.com/arpklas123/CampusFlow/pull/70) |
| [11월까지 결함·변경 상세](reviews/DEFECTS_THROUGH_2026-11.md) | 결함 1~12, GUI·데이터·통합 검증 전체 보존 | [품질 안내](../../../../docs/quality/DEFECTS.md) |

## 관리 기준

- 당시 검사 수·헤드리스 여부·데이터 규모·커밋·해석을 최신 값으로 일괄 치환하지 않는다.
- 기록을 삭제하지 않는다. 정정이 필요하면 시점과 근거를 분리해 덧붙인다.
- 이동한 상대 링크는 갱신하되 당시 완료·미완료 상태를 바꾸지 않는다.
- 현재 필요한 규칙·입력·근거는 현재 문서에서 안내하고 이력 원문을 연결한다.
- 바이너리 원문은 이동하지 않았다. [원문 목록](../../../../docs/README.md#조사-자료와-보관-원문)을 참고한다.
