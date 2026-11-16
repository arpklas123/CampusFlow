# Claude Code 공통 안내

공통 규칙은 [AGENTS.md](AGENTS.md)를 따른다. 브랜치·PR·사용자 변경 보존·출처 기록·비밀값·검증 규칙을 준수한다. 공통 규칙 변경 시 두 안내를 함께 점검한다.

- 전체 구조: [아키텍처](docs/ARCHITECTURE.md), [이동 경로와 실행 위치](docs/RELOCATION.md)
- Java 작업: [앱 지침](apps/campusflow/AGENTS.md), [상세 안내](apps/campusflow/CLAUDE.md), [README](apps/campusflow/README.md)
- 비전 작업: [앱 지침](apps/vision/AGENTS.md), [상세 안내](apps/vision/CLAUDE.md), [README](apps/vision/README.md)
- 자료와 검증: [출처 원본](docs/data/SOURCES.md), [공통 결함 이력](docs/quality/DEFECTS.md)

작업별 앱 루트를 구분한다. Java의 `data/`는 `apps/campusflow/data/`, 비전의 `config/`·`models/`는 `apps/vision/` 기준이다. 개발 통합은 develop이며 사용자 명시 요청 없이 main에 반영하지 않는다.
