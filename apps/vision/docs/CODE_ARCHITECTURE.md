# 비전 코드베이스 아키텍처

기준일: 2026-11-15. 현재 로컬 구현의 파일과 호출 관계다. 전체 목표를 설명한 [설계 아키텍처](ARCHITECTURE.md)와 구분한다. 설치와 명령은 [RUNBOOK](RUNBOOK.md), 실행 검증은 [TEST_RESULTS](TEST_RESULTS.md)를 따른다.

추가 구현: 초기 문 설정은 `door_detection.py`의 Grounding DINO tiny → 윤곽 사각형 → 좌우 기하 후보 → 명시적 승인 경로도 제공한다. [자동 문 설정](AUTO_DOOR.md)의 별도 다이어그램을 따른다. 라이브 추론과 분리되어 있으며 아래 수동 경로도 유지한다.

## 측정 데이터 흐름

```mermaid
flowchart TD
    CLI["run.py / __main__.py → cli.py"]
    CLI --> Live["capture.py · StereoCapture<br/>C920 A/B 독립 수신"]
    Live --> Pair["pairing.py · Pairer<br/>수신 시각 기반 프레임 짝짓기"]
    CLI --> Video["capture.py · recorded_pairs<br/>녹화 영상 + 원 시각 재생"]
    CLI --> Synth["synthetic.py<br/>가상 3D → 양쪽 2D 관절"]
    Pair --> Run["cli.py · run_pairs<br/>공통 실행 제어 / 시각 기준 샘플링"]
    Video --> Run
    Synth --> Run
    Run --> Detect["models.py · PoseDetector.detect<br/>YOLOX-tiny 사람 박스 + 신뢰도"]
    Detect --> Track["models.py · LocalTracker<br/>카메라별 별도 ByteTrack"]
    Track --> Pose["models.py · estimate_pose<br/>RTMPose-s · 추적 박스의 관절"]
    Run --> SyntheticTrack["합성 입력: 카메라별 ByteTrack<br/>모델 추론은 생략"]
    Pose --> Core["pipeline.py · Pipeline.process"]
    SyntheticTrack --> Core
    Core --> Match["association.py · stereo_match<br/>관절 기하 + 이동 이력으로 좌우 대응"]
    Match --> Geometry["geometry.py · Rig / Camera<br/>점 왜곡 보정 · 삼각측량 · 오차 검사"]
    Geometry --> World["association.py · WorldTracker<br/>골반 중심 3D 궤적 / 통합 ID"]
    World --> Cross["crossing.py · CrossingCounter<br/>유한 문 통과면 + 안정 상태 전이"]
    Cross --> Store["storage.py · Store<br/>SQLite: 이벤트 / 집계 / 체크포인트 / outbox"]
    Core --> Quality["누락 / 시간 공백 / 모호한 대응<br/>계수 보류 · 품질 저하 기록"]
    Quality --> Store
    Store --> Export["events.jsonl / summary.json / report.json"]
    Core --> View["preview.py · Preview<br/>양쪽 영상 · 관절 · 문 · 집계"]
    Core --> Logs["logging.py · DiagnosticLog<br/>2D/3D 관측과 품질 · 회전 로그"]
```

이 그림은 논리 데이터 흐름이다. 실제 호출은 `run_pairs`가 모델과 추적기를 실행한 뒤 `Pipeline.process`를 호출하고, `Pipeline`이 대응·3D 추적·통과 판정·저장을 조율한다. 삼각측량은 `stereo_match`가 후보 대응을 검사하는 과정에서 호출한다. 미리보기와 로그는 `run_pairs`가 결과를 받아 갱신한다.

실제 영상의 순서는 **검출 → 카메라별 추적 → 포즈 추정**이다. 합성 입력은 이미 투영된 박스·관절을 제공하므로 모델 추론을 건너뛰며 기본 ByteTrack과 이후 코어를 공유한다. 노캠 시험이 실제 모델의 영상 정확도까지 검증하지는 않는다. 카메라 A/B의 로컬 ID는 서로 다른 공간이고, 같은 숫자라는 이유로 같은 사람으로 연결하지 않는다.

## 초기 설정 경로

```mermaid
flowchart LR
    Board["board<br/>치수 있는 보정판 SVG"] --> Images["capture --board<br/>정지 보정판 좌우 이미지"]
    Images --> Calib["calibration.py · calibrate<br/>내부 파라미터 / 왜곡 / 상대 자세"]
    Calib --> Rig["calibration.json<br/>기본 validated=false"]
    DoorImages["고정 문틀 좌우 이미지<br/>동일 물리 코너 네 쌍"] --> Register["register-door<br/>calibration.py · door_from_corners"]
    Rig --> Register
    Register --> Door["door.json<br/>원점 / 축 / 법선 / 폭 / 높이 / 승인"]
    Rig --> Runtime["live / replay → run_pairs"]
    Door --> Runtime
    Config["config/measurement.json<br/>시간차 / 오차 / 추적 / 상태 전이 설정"] --> Runtime
    Timing["선택적 시간 프로필<br/>offset / method / quality"] --> Runtime
```

월드 좌표는 보정 결과의 A 카메라 기준이며 문 원점·축·법선도 같은 좌표에 저장한다. 문 기준 거리의 부호와 개구부 안의 교차 여부로 입퇴장을 판정한다. 첫 카메라 시험은 수동 문 등록과 `--experimental`을 사용한다. 호스트 수신 시각을 센서 노출 시각으로 간주하지 않는다.

## 파일별 책임

모든 Python 모듈은 `apps/vision/campusvision/` 아래에 있다.

| 파일 | 책임 |
|---|---|
| `cli.py` | 명령 파싱, 세션 메타데이터, 입력 선택, 공통 실행 제어와 종료 처리 |
| `types.py` | Settings, Detection, Frame, Pair, Door와 입력 검증 |
| `capture.py`, `pairing.py` | 독립 수신 스레드, 유한 큐, 프레임 대응, 녹화와 원 시각 재생 |
| `models.py` | 모델 다운로드/고정 해시 검증, ONNX 추론, 카메라별 ByteTrack 어댑터 |
| `calibration.py`, `geometry.py` | 체커보드 보정, 카메라 기하, 문 등록, 삼각측량과 오차 검사 |
| `door_detection.py` | 초기 문 의미 검출, 영상 윤곽과 좌우 기하 후보, 승인과 출처 보존 |
| `association.py` | 좌우 사람 대응과 시간에 따른 3D 추적 |
| `pipeline.py` | 대응부터 이벤트 저장까지 한 프레임 쌍의 처리를 조율 |
| `crossing.py` | 실외·중립·실내 상태, 안정 확인, 유한 통과면, 이벤트 고유키 |
| `storage.py` | 이벤트·집계·체크포인트·outbox의 원자적 저장과 중복 방지 |
| `synthetic.py` | 가상 카메라·문·사람, 12개 노캠 장면 생성과 입력 읽기 |
| `preview.py`, `logging.py` | 측정 화면과 진단 로그 |
| `evaluation.py` | 정답/예측 이벤트의 방향·문·시각 기준 일대일 매칭 |
| `tests/test_core.py`, `tests/test_io.py` | `apps/vision/tests/`의 코어·저장·영상 I/O·보정 회귀 검사 |

## 실행 경계

- 카메라 수신은 별도 스레드이고 모델 추론과 계수는 현재 하나의 실행 루프에서 순서대로 처리한다. 그림의 A/B 경로가 병렬 추론을 뜻하지 않는다.
- 저장소의 원장은 SQLite다. outbox의 외부 서버 전송은 아직 없으며 JSON은 내보내기 결과다.
- Java CampusFlow 앱과 Python 비전은 별도 실행이다. 자동 실시간 연동은 아직 구현하지 않았다.
- Grounding DINO는 초기 문 후보 제안에만 사용한다. SAM 보완, FoundationStereo 고밀도 깊이, RTMO는 현재 실행 경로에 없다. 기존 HTML 3D 화면은 설명용 모식도이며 Python 측정 화면과 연결되지 않았다.
- 실제 C920/Pi 5 성능과 현장 정확도는 장비 도착 후 검증한다. 기본 임계값은 실측 최적값을 의미하지 않는다.
