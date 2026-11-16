# 출입구 사람 탐지 모델

앱 위치는 `apps/vision`이다. 이 문서와 RUNBOOK의 `apps/vision/...` 명령은 **저장소 루트**에서 실행한다. 앱 안에서는 같은 환경으로 `python run.py ...`를 실행할 수도 있다. 기본 모델/출력 경로는 파일 위치로 계산한다. Java 설치나 시뮬레이터 데이터는 비전 실행에 필요하지 않다. 로컬 가상환경 재설치·가중치/영상 보존은 [이동 안내](../../docs/RELOCATION.md)를 따른다.

## 문 자동 탐지 추가 (2026-11-15)

Grounding DINO tiny로 좌우 문 후보를 탐지하고 영상 윤곽과 스테레오 검사를 거쳐 미승인 3D 후보를 제안한다. `door-model` → `detect-door` → 양쪽 PNG 확인 → `accept-door --approve` → 기존 `live` 순서다. 선택 의존성은 `requirements-door.txt`이며 Pi 라이브 모델 조합은 유지한다. [자동 문 설정](docs/AUTO_DOOR.md)을 따른다. 아래 자동 문 미구현 표기는 이 추가 전 상태다. SAM 보완과 완전 무인 등록은 아직 없다.

## 실행 코드 2026년 11월 15일

독립 Python 패키지 `campusvision/`를 구현했다. **[설치·노캠 시험·카메라 도착 후 순서](docs/RUNBOOK.md)**를 먼저 따른다.

실제 파일명과 연결 흐름은 **[코드베이스 아키텍처와 다이어그램](docs/CODE_ARCHITECTURE.md)**에서 확인한다.

- 기본 모델: 실제 YOLOX-tiny HumanArt + RTMPose-s ONNX, 파일 해시 고정. 검출 점수와 관절 점수를 분리하고, ByteTrack의 유효 추적 결과에 포즈를 적용한다.
- 실제 처리 코어: 카메라별 ByteTrack → 좌우 관절 대응 → 왜곡 보정/삼각측량 → 3D 추적 → 문 통과 상태 전이 → SQLite 이벤트/집계/outbox.
- 카메라 없는 시험: `simulate --all`, 합성 입력/녹화 `replay`, 자동 논리 테스트. 2D 투영에서 다시 3D를 복원하며 정답 ID를 전달하지 않는다.
- 장비 준비: `board`, `capture`, `calibrate`, `register-door`, `live --experimental --preview`. 문 등록은 현재 고정 문틀 4점을 수동 확인하는 경로다.
- 미검증: Pi 5 실제 처리율, C920 노출 동기화·시야·현장 정확도. Grounding DINO/SAM 자동 문 제안·FoundationStereo·외부 DB 전송은 이번 기본 런타임에 포함하지 않았다. RTMO는 고려 단계다.

프로젝트 루트에서 환경 설치 후:

```powershell
apps/vision/.venv/Scripts/python.exe apps/vision/run.py doctor
apps/vision/.venv/Scripts/python.exe apps/vision/run.py test
apps/vision/.venv/Scripts/python.exe apps/vision/run.py simulate --all --output apps/vision/output/nocam
```

가중치와 로컬 결과는 Git에서 제외된다. 모델 재설치는 `models download`를 사용한다. 실험 플래그는 미검증을 숨기는 옵션이 아니며 결과에 experimental/degraded로 남는다. 아래 2026-11-11 절은 설계 이력이고, 현재 실행 여부는 이 절과 RUNBOOK을 따른다.

## 현재 작업 방향 2026년 11월 11일

처음 보는 경우 [로컬 3D 설명 화면](docs/overview.html)을 브라우저로 연다. 시점 회전·재생·되감기와 입장/퇴장/되돌아감/가림/양방향 통과 예시를 제공한다. 실제 영상·모델 추론이 아닌 가상 데이터 모식도다. 작업 목록은 [비전 에픽과 하위 이슈](docs/ISSUES.md)를 따른다.

모식도에는 문틀 양옆과 위쪽 벽을 표시한다. `문틀 바깥 벽`과 `벽 투명하게` 옵션으로 시야를 비교할 수 있다. 벽과 카메라 투영은 설명용이며 실제 시설 치수나 추가적인 모델 검증 결과가 아니다.

사용자 요청으로 **C920 두 대**가 같은 출입구를 다른 각도에서 촬영하고, 문 위치와 사람의 3차원 이동으로 입퇴장을 판정하는 구성을 검토한다. [기술 타당성과 아키텍처](docs/ARCHITECTURE.md)를 따른다. 현재는 조사·설계 단계이며 실행 코드·보정·현장 성능은 아직 검증하지 않았다. 아래 C270 설명은 기존 단일 카메라 검출 모델 계약의 기록이며 이번 장비 요구와 구분한다. 검출 모델과 추적·삼각측량·출입 판정의 책임 분리는 유지한다.

설계상 기본 모델은 YOLOX + RTMPose, 영상별 추적은 ByteTrack이다. 문 자동 제안은 Grounding DINO와 선택적 SAM 2, 비상업 연구용 깊이 비교는 FoundationStereo로 분리한다. 모델별 실제 파일·조건·성능 확인 전이며 현재 파일로 보관된 EfficientDet-Lite0를 도입 완료된 3D 모델로 설명하지 않는다.

- [모델 선정과 적용 조건](docs/MODEL_SELECTION.md)
- [모듈·좌표·연결·저장 구현 명세](docs/IMPLEMENTATION_SPEC.md)
- [단계별 검증·수정과 잠정 합격 목표](docs/VALIDATION_PLAN.md)
- [설계 검토와 구현 전 우선 확인 사항](docs/REVIEW.md)

이하 내용은 기존 단일 카메라 탐지 계약의 기록이다. 현재 3D 측정 설계와 다른 부분은 위 문서들을 따른다.

이 디렉터리는 CampusFlow의 실측 검증을 위한 비전 모델 작업 공간이다. 강의실 출입구에 설치한 Logitech C270 영상에서 사람의 위치를 찾는다. 입장·퇴장 판정, 인원 누적, 시뮬레이터와의 비교는 이 모델의 책임이 아니다.

## 1차 모델

- 구글 MediaPipe Object Detector의 사전 학습된 **EfficientDet-Lite0 int8**을 기준 모델로 사용한다. 모델 파일은 [`models/efficientdet_lite0_int8.tflite`](models/efficientdet_lite0_int8.tflite)에 둔다. 입력 크기는 320×320이며 `person` 범주만 결과로 전달한다.
- 새 모델을 처음부터 학습하지 않는다. 실제 출입구 영상에서 누락·오탐을 측정한 뒤 추가 학습이나 모델 교체 여부를 결정한다.
- Pi 4에서 처리 속도가 부족하면 SSD MobileNetV2 int8을 비교한다. 문 앞 사람이 작거나 일부만 보여 정확도가 부족하면 촬영 구도와 입력 영역을 먼저 점검한다.
- 강의실 뒤편 높은 위치에서 찍는 영상은 사람이 작게 보일 수 있다. 따라서 이 모델의 현장 탐지 정확도는 아직 검증되지 않았다.
- 모델 및 사용법: <https://developers.google.com/edge/mediapipe/solutions/vision/object_detector>

## 입력과 출력 계약

입력은 C270의 영상 프레임이다. 출입문 안팎이 모두 보이도록 설치하고, 필요하면 출입구 주변만 잘라 모델에 넣는다. 출력 좌표는 **잘라낸 영역이 아니라 원본 프레임의 픽셀 좌표**로 환산한다. 촬영과 추론 시각이 어긋나지 않도록 프레임에 촬영 시각을 붙인다.

탐지 결과는 프레임마다 다음 형태로 전달한다. `detections`가 빈 배열이면 그 프레임에서 사람을 찾지 못했다는 뜻이다.

```json
{"frame_index":1024,"captured_at":"2026-10-10T09:29:58.125+09:00","frame_width":1280,"frame_height":720,"detections":[{"category":"person","score":0.87,"x1":410,"y1":120,"x2":620,"y2":690}]}
```

- `frame_index`: 촬영 순서대로 증가하는 번호. 처리 지연이나 프레임 누락을 확인하는 데 쓴다.
- `captured_at`: 카메라가 프레임을 얻은 시각. 밀리초와 시간대 정보를 포함한 ISO 8601 형식이다.
- `score`: 0~1 사이의 탐지 신뢰도. 임계값은 시험 영상으로 조정하고 기록한다.
- `x1, y1, x2, y2`: 원본 프레임에서 사람을 둘러싼 사각형의 좌상단·우하단 좌표.
- 한 프레임에 여러 사람이 있으면 모두 전달한다. 결과 수를 1명이나 5명 등으로 제한하지 않는다.

프레임 사이에서 같은 사람을 연결하고 기준선 통과 방향을 판정하는 코드는 이 결과를 소비하는 쪽에서 맡는다. 얼굴 인식이나 개인 식별 정보는 모델 출력에 포함하지 않는다.

## 검증 조건

하드웨어 담당자로부터 설치 구도, 실제 해상도·프레임률, 짧은 시험 영상을 받는다. 다음 장면을 포함해 사람이 화면에 보이는 동안 탐지가 끊기는지 확인한다.

1. 한 명씩 입장·퇴장
2. 두 명이 나란히 통과
3. 문 앞에서 멈추거나 돌아섬
4. 문이 열리고 닫히거나 조명이 달라짐

사람이 보이는데 빠진 프레임, 사람이 아닌 것을 잡은 프레임, Pi 4에서의 지속 처리 속도를 기록한다. 출입 건수의 최종 정확도는 기준선 통과 로직과 함께 별도로 평가한다. 촬영 영상은 승인된 범위에서만 사용하고 저장소에는 올리지 않는다.

## 저장소 경계

`src/campusflow`는 JDK 표준 라이브러리만 사용하는 기존 시뮬레이터로 유지한다. 비전 실행에 필요한 MediaPipe와 카메라 관련 패키지는 이 디렉터리에서만 관리한다. `out/` 등 루트 Java 빌드 절차에는 비전 코드를 포함하지 않는다.
