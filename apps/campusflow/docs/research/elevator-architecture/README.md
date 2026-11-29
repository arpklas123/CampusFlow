# 이동·승강기 연산 아키텍처

[대화형 HTML 열기](index.html) · [모델 JSON](model.json) · [관련 조사](../ELEVATOR_SIMULATION_REFERENCES.md)

2026-11-25의 설계 제안이다. 기준 코드 `011e537`의 현재 기능과 확장/신규 책임을 표시한다. 운영 코드나 배차 정책을 구현한 산출물이 아니다. 외부 폰트·CDN·설치 없이 HTML을 브라우저에서 열 수 있다. 노드 설명, 확대/축소, SVG 다운로드, 인쇄 스타일과 연산 비용·PR 분할안을 포함한다.

모델을 수정한 후 `diagram-html` 스킬의 렌더러 경로를 인자로 전달해 재생성한다. Node.js 22 이상, 표준 라이브러리만 사용한다.

```powershell
node generate.mjs C:/Users/user/.codex/skills/diagram-html/scripts/render.mjs
```

위 명령은 이 폴더에서 실행하는 로컬 예시다. 다른 환경에서는 스킬 설치 경로를 바꾼다. 생성기는 공통 SVG/UI에 모델 JSON의 연산 설명을 덧붙인다. 데이터 문자열은 HTML로 이스케이프한다.

검증: 기존 Chrome의 별도 headless 프로필로 1440px/390px 화면을 캡처하고, 노드 클릭·키보드 선택·확대/축소·SVG 저장·인쇄 미디어 스타일·페이지 가로 넘침 및 JavaScript 오류를 확인했다. 로그/이미지는 Git 제외인 `apps/campusflow/build/elevator-architecture-qa/`에 있다. 인쇄 미디어 확인은 모든 프린터의 PDF 페이지 나눔 검증을 뜻하지 않는다. 계산 복잡도는 설계 설명이며 실행 성능 벤치마크가 아니다.
