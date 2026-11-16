# 비전 측정 작업 이슈

2026-11-15 진행 추가: 기본 실행 코어는 [PR #86](https://github.com/arpklas123/CampusFlow/pull/86)에 올렸다. 자동 문 탐지는 사용자 지시에 따라 `feat/vision-auto-door`의 별도 PR로 준비한다. #86이 열려 있으므로 현재 PR 대상은 `feat/vision-work`이며 자동 문 탐지 변경만 리뷰한다. #86의 재리뷰 수정 `929ea90`도 통합했다. #86 통합 후에는 대상을 `develop`으로 확인·변경한다. [자동 문 설정](AUTO_DOOR.md)을 구현하고 생성 이미지·실제 DINO 추론·기존 계수 연결을 확인했으며 현장 검증과 이슈 완료 처리는 남아 있다.

2026-11-15 기본 실행 코어·노캠 시험을 로컬에 구현했다. 현재 실행 범위는 [RUNBOOK](RUNBOOK.md), 확인한 결과는 [검증 기록](TEST_RESULTS.md)을 따른다. 아래 등록 당시 상태와 달라졌지만 원격 커밋·PR·이슈 완료 처리는 아직 수행하지 않았다.

정리일: 2026-11-11. 기존 [비전 에픽 #42](https://github.com/arpklas123/CampusFlow/issues/42)를 C920 두 대의 3차원 출입 측정 방향으로 갱신했다. 변경 전 C270 계획은 에픽 본문의 이력에 보존했다.

| 이슈 | 범위 | 선행 작업 |
|---|---|---|
| [#73](https://github.com/arpklas123/CampusFlow/issues/73) | 모델·실행 환경·체크포인트 출처 고정 | 없음 |
| [#74](https://github.com/arpklas123/CampusFlow/issues/74) | C920 두 대 수집·시간 정렬·녹화 재생 | #73 |
| [#75](https://github.com/arpklas123/CampusFlow/issues/75) | 스테레오 보정·월드 좌표·문 통과면 | #74 |
| [#76](https://github.com/arpklas123/CampusFlow/issues/76) | 사람·관절 추론·카메라별 ByteTrack | #73, #74 |
| [#77](https://github.com/arpklas123/CampusFlow/issues/77) | 카메라 간 인물 대응·삼각측량·3D 궤적 | #75, #76 |
| [#78](https://github.com/arpklas123/CampusFlow/issues/78) | 출입 상태 전이·로컬 원장·재실 품질 | 합성 궤적으로 먼저 개발 가능, 통합은 #75, #77 |
| [#79](https://github.com/arpklas123/CampusFlow/issues/79) | 문 자동 후보·기하 확인 UI | #73, #75 |
| [#80](https://github.com/arpklas123/CampusFlow/issues/80) | 통합 검증·실패 수정·현장 측정 프로필 | #74~#79 |
| [#81](https://github.com/arpklas123/CampusFlow/issues/81) | 로컬 3D 설명 화면·설계 문서 정리 | 설계 검토 지원 |

각 이슈에 완료 조건·검증 항목·선행 작업을 기록했다. 이 목록은 등록 시점의 계획이며 완료 상태는 GitHub 이슈를 따른다. 작업 기준은 최신 `origin/develop`, PR base는 `develop`이다.

설계와 설명 화면은 현재 로컬 `feat/vision-work`의 미커밋 작업이다. 실제 모델·C920 장비의 구현·측정이 완료됐다는 의미가 아니며, GitHub 이슈에 등록했다고 문서가 원격에 올라간 것은 아니다.

빠른 이해는 [3D 설명 화면](overview.html), 구현은 [아키텍처](ARCHITECTURE.md)·[구현 명세](IMPLEMENTATION_SPEC.md), 검증은 [검증 계획](VALIDATION_PLAN.md)을 따른다.
