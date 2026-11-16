# Vision 작업 지침

루트 [공통 지침](../../AGENTS.md)을 먼저 따른다. 상세 구조는 [코드 아키텍처](docs/CODE_ARCHITECTURE.md), 실행은 [RUNBOOK](docs/RUNBOOK.md), 확인 범위는 [검증 기록](docs/TEST_RESULTS.md)이다.

- 앱 루트는 `apps/vision`이다. `campusvision.cli.ROOT`는 파일 위치에서 계산하며 호출자의 현재 디렉터리와 관계없이 기본 설정/모델/출력 경로를 이 앱에 둔다.
- Java 소스나 JDK에 의존하지 않는다. 기본 모델은 YOLOX-tiny HumanArt·RTMPose-s, 카메라별 추적은 ByteTrack이다. RTMO는 고려 후보다.
- 무거운 Grounding DINO는 초기 문 후보 설정용이다. SAM 보완·완전 무인 문 등록·실물 이동 감시는 구현 완료로 표시하지 않는다.
- 영상별 로컬 ID를 같은 사람의 공통 ID로 취급하지 않는다. 원 촬영/수신 시각을 추론 완료 시각으로 덮어쓰지 않는다.
- 문 주변 미확정/미대응·가림·공백을 정상 0건으로 표시하지 않는다. 문 밖 관측만으로 정상 통과자를 초기화하지 않는다. 음수 재실 이력은 새 세션 전까지 degraded로 유지한다.
- 이벤트·집계·체크포인트·outbox의 원자성과 이벤트 내용 충돌 검사를 유지한다. 원격 전송/DB 연계는 아직 구현하지 않았다. 후속 DB는 사용자 결정상 MySQL 가정·미연결이다.
- 합성/회귀 통과와 실물 모델 정확도·Pi 5 성능을 구분한다. 단위/해시/모델·보정·설정과 입력을 기록한다.
- 문헌·모델·자료를 참고하면 루트 `docs/data/SOURCES.md`를 같은 작업에서 갱신한다. 앱 폴더에 출처 원본을 복제하지 않는다.
- 검사: `python apps/vision/run.py test`, `python apps/vision/run.py simulate --all`. 실제 모델 시험은 로컬 고정 가중치를 준비하고 별도로 수행한다.
- `.venv/`, `models/`의 추가 가중치, 녹화·로컬 입력·출력은 Git 제외다. 기존 사용자 파일을 임의 이동/삭제하지 않는다.
