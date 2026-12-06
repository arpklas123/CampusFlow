# Vision 안내

[루트 공통 규칙](../../AGENTS.md)과 [앱 지침](AGENTS.md)을 따른다. 실행·모델·기하·상태 전이·저장 검증은 [RUNBOOK](docs/RUNBOOK.md), [설계](docs/IMPLEMENTATION_SPEC.md), [검증 결과](docs/TEST_RESULTS.md)를 확인한다.

실행 파일은 `apps/vision/run.py`다. Python 가상환경은 이 앱 아래에 만들고 Java 실행 환경과 분리한다. 공통 규칙 변경 시 루트 AGENTS.md/CLAUDE.md를 함께 갱신한다. 외부 근거는 [공통 출처 원본](../../docs/data/SOURCES.md), 결함은 [공통 이력](../../docs/quality/DEFECTS.md)에 기록한다.
