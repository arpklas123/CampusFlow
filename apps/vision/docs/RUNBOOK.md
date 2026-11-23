# 비전 코드 실행과 카메라 도착 후 시험

추가된 자동 문 후보 경로는 [Grounding DINO 문 설정](AUTO_DOOR.md)을 따른다. 아래 수동 문 등록 대신 선택할 수 있으며 물리 문틀·대응·방향 확인은 유지한다.

재리뷰 보완: 추적 후 좌우 대응/관절 복원에 실패한 관측도 같은 문 ROI 기준으로 판정한다. `unmatched`는 화면 전체 미대응 수, `unmatched_near_door`는 문 주변 미대응 수이며 `unmatched2d`에 카메라별 박스·점수·로컬 ID를 남긴다. 문 밖 후보만으로 정상 통과자의 안정 상태를 초기화하지 않는다.

PR #86 리뷰 수정: 문 주변 추적 미확정 박스는 품질 저하와 함께 진단 로그의 `unconfirmed2d`/`unconfirmed_near_door`로 남긴다. 음수 재실 이력은 이후 0 이상이 돼도 저하 상태를 유지하므로 초기 인원을 확인한 새 세션에서 다시 시작한다. 녹화 replay의 입력 식별자는 `frames.jsonl`과 양쪽 AVI 전체 파일을 해시하므로 큰 영상은 시작 시 해시 시간이 추가된다. 실제 수신 정지와 유효 쌍 대기는 timeout 검사하되 소비자의 추론 시간은 정렬 대기 예산에서 제외한다.

기준일: 2026-11-15. 프로젝트 루트에서 실행한다. Windows Python 3.13 x64에서 논리·영상 파일·생성 보드·모델 추론을 확인했다. Raspberry Pi 5/C920 실물 시험 결과는 아직 없다. Pi는 64비트 OS와 Python 3.11~3.13을 대상으로 준비했다.

## 설치

Windows PowerShell:

```powershell
python -m venv apps/vision/.venv
apps/vision/.venv/Scripts/python.exe -m pip install -r apps/vision/requirements.txt
apps/vision/.venv/Scripts/python.exe apps/vision/run.py doctor
apps/vision/.venv/Scripts/python.exe apps/vision/run.py models download
apps/vision/.venv/Scripts/python.exe apps/vision/run.py models smoke
```

Pi/Linux:

```sh
python3 -m venv apps/vision/.venv
apps/vision/.venv/bin/python -m pip install -r apps/vision/requirements.txt
apps/vision/.venv/bin/python apps/vision/run.py doctor
apps/vision/.venv/bin/python apps/vision/run.py models download
apps/vision/.venv/bin/python apps/vision/run.py models smoke
```

이하 명령의 `apps/vision/.venv/Scripts/python.exe`는 Pi에서 `apps/vision/.venv/bin/python`으로 바꾼다. 화면 없는 Pi는 `--preview`를 생략한다. OpenCV GUI는 데스크톱/디스플레이 세션에서 사용한다. Python 패키지는 이 가상환경 안에만 설치하며 Java 빌드에 추가하지 않는다. RTMLib이 OpenCV 두 배포 패키지를 선언하므로 동일 4.12 버전으로 고정했다. 다른 OpenCV 버전을 같은 환경에 섞지 않는다.

기본 모델은 YOLOX-tiny HumanArt + RTMPose-s다. `models download`는 공식 ZIP과 ONNX의 고정 SHA-256을 확인하고 `apps/vision/models/runtime/manifest.json`에 실제 파일 정보를 남긴다. 가중치·ZIP은 Git에서 제외된다. 기본 두 ONNX 합은 약 42MB이며 패키지·캐시·압축 파일 용량은 별도다. RTMO·SAM·FoundationStereo는 설치하지 않았다.

모델의 코드 조건과 실제 체크포인트 조건은 구분한다. 현재 manifest는 `unverified_checkpoint`로 남기며 실험 실행 결과에 이를 보존한다. 코드 Apache/MIT 표기를 근거로 체크포인트 사용 조건 확인을 했다고 자동 승인하지 않는다.

## 카메라 없이 바로 시험

```powershell
apps/vision/.venv/Scripts/python.exe apps/vision/run.py test
apps/vision/.venv/Scripts/python.exe apps/vision/run.py simulate --all --output apps/vision/output/nocam
```

Linux는 `sh apps/vision/run-tests.sh`로 자동 검사를 실행한다. 합성 시험은 카메라 앞의 가상 COCO 관절을 양쪽 2D 픽셀로 투영하고, 실제 ByteTrack·좌우 대응·삼각측량·3D 추적·통과 판정·SQLite 원장 코어를 통과시킨다. 사람 정답 ID를 대응기에 전달하지 않는다. 실제 검출/포즈 모델의 정확도 시험은 아니다.

`simulate`는 입장·퇴장·되돌아감·2/4/6명·기하적으로 구분 불가능한 사람·가림·프레임 단절·옆길·재입장·빈 장면의 12개 입력을 만든다. 4/6명 성공 사례는 다른 신체 높이를 관측하는 통제된 합성 장면이며 같은 높이·포즈로 구분 근거가 없는 별도 `ambiguous` 장면은 미확정이어야 한다. 실제 동시 처리 한계를 뜻하지 않는다.

결과는 `apps/vision/output/nocam/<scenario>/result/`의 `report.json`, `events.jsonl`, `measurement.sqlite3`에 있다. `suite-report.json`으로 전체 요약을 볼 수 있다. 결과 디렉터리를 바꿔 설정별 비교를 보존한다. 같은 세션의 코드·설정·모델이 달라지면 기존 원장에 덮어쓸 수 없다.

가상 입력을 미리보기로 재생:

```powershell
apps/vision/.venv/Scripts/python.exe apps/vision/run.py replay --input apps/vision/output/nocam/two/input --initial 4 --preview --output apps/vision/output/replay-two
```

실제 모델은 쓰지 않고 투영된 관절과 문을 그린다. 실시간 1배속 재생기라는 뜻은 아니며 가능한 속도로 코어를 실행한다. 모델을 바꿔 실제 입력을 비교할 때는 녹화 경로를 사용한다. 개념 설명용 [HTML](overview.html)은 이 Python 코어와 별개다.

## 카메라 도착 후 1 영상 확인과 녹화

두 카메라를 다른 USB 장치로 연결한다. Windows의 장치 번호와 Linux `/dev/video*` 대응을 실제 장치에서 확인한다. 같은 번호를 두 번 지정할 수 없다.

```powershell
apps/vision/.venv/Scripts/python.exe apps/vision/run.py capture --left 0 --right 1 --preview --seconds 30 --output apps/vision/recordings/first
```

Windows에서 자동 백엔드가 실패하면 `--backend dshow`, Pi에서는 `--backend v4l2`를 시험한다. 캡처 기본 요청은 1280×720/30fps/MJPEG이며 실제 수락된 크기·FPS·초점 상태는 `capture.json`에 남는다. USB 전원·해상도·조명·버퍼링에 따라 실제 동작은 다를 수 있다. 초점 고정은 `--focus-a <장치값> --focus-b <장치값>`으로 요청하고 수락 여부와 readback을 확인한다. 보정과 live에서 같은 설정을 유지한다.

녹화는 `a.avi`, `b.avi`, `frames.jsonl`이다. 각 쌍의 원 수신 시각·순번을 보존하므로 영상 파일 FPS에서 촬영 시각을 재구성하지 않는다. AVI는 MJPEG이므로 SD 용량을 많이 쓸 수 있다. 먼저 짧게 시험하고 장시간 시험은 외부 저장 공간과 보존 정책을 정한다. 여기의 시각은 **호스트 수신 시각**이며 동시 노출을 검증한 결과가 아니다.

## 2 보정판 준비와 보정 이미지 수집

```powershell
apps/vision/.venv/Scripts/python.exe apps/vision/run.py board --square-mm 20 --output apps/vision/local/checkerboard.svg
apps/vision/.venv/Scripts/python.exe apps/vision/run.py capture --left 0 --right 1 --board --preview --seconds 300 --output apps/vision/local/board-pairs
```

보드는 내부 코너 9×6, 칸 10×7이다. SVG를 100%로 인쇄하고 **실제로 인쇄된 한 칸의 크기를 자로 측정**한다. 판을 단단하게 고정하고 두 시야의 여러 위치·깊이·자세에서 정지시킨 뒤 `S`로 한 쌍씩 저장한다. 최소 12쌍의 검출 가능한 샘플이 필요하며 샘플 수만 많다고 정확한 것은 아니다. 보드를 움직이는 중에 누르면 두 웹캠의 시차가 보정에 영향을 준다. 미리보기 없는 `--board`는 2초마다 저장하므로 그때마다 충분히 정지시켜야 한다.

실측 칸이 20mm인 경우의 예:

```powershell
apps/vision/.venv/Scripts/python.exe apps/vision/run.py calibrate --input apps/vision/local/board-pairs --columns 9 --rows 6 --square-m 0.020 --output apps/vision/local/calibration.json
```

내부 적합 RMS와 사용/탈락 목록은 `calibration.report.json`에 저장한다. `validated=false`는 의도된 상태다. 별도 실측 지점·시간 품질을 검증하지 않고 적합 성공만으로 검증 완료가 되지 않는다. 보정판의 대칭 때문에 코너 순서가 좌우에서 뒤집히지 않았는지도 확인한다.

## 3 고정 문틀 좌표 등록

보정판을 치운 뒤 고정 카메라에서 문이 잘 보이는 양쪽 이미지 한 쌍을 저장한다. `capture --board --preview`의 S 저장 기능을 같은 고정 초점/해상도로 사용할 수 있다. 아래 경로는 해당 이미지로 바꾼다.

```powershell
apps/vision/.venv/Scripts/python.exe apps/vision/run.py register-door --calibration apps/vision/local/calibration.json --image-a apps/vision/local/door/a_0000.png --image-b apps/vision/local/door/b_0000.png --camera-a-side outside --approve --output apps/vision/local/door.json
```

각 창에서 **같은 물리 코너**를 아래 왼쪽 → 아래 오른쪽 → 위 오른쪽 → 위 왼쪽 순서로 누른다. 화면의 왼쪽이 아니라 지정한 문틀의 물리 코너 순서를 맞춘다. `R`은 초기화, Enter는 수락, Esc는 취소다. 움직이는 문짝이 아니라 고정 문틀/문턱을 선택한다. A 카메라가 실내면 `--camera-a-side inside`를 사용한다. `--approve`는 좌우 대응과 방향을 사용자가 확인했다는 명시이며 자동 검증 완료가 아니다.

화면 없는 환경은 `{"a":[[x,y],...],"b":[[x,y],...]}` 형식의 실제 픽셀 4쌍을 JSON으로 저장하고 `--corners apps/vision/local/corners.json`을 사용한다. 문 폭·높이는 보정판 치수에 따른 미터 단위로 계산되므로 실제 개구 폭/높이와 대조한다.

첫 테스트는 수동 등록 경로로 바로 가능하다. Grounding DINO 자동 후보는 별도 초기 설정 명령으로 추가했으며 SAM 보완은 아직 없다. 잘못된 후보가 계수 기준이 되지 않게 기존 승인/기하 경계는 유지한다.

## 4 실험용 라이브 출입 시험

```powershell
apps/vision/.venv/Scripts/python.exe apps/vision/run.py live --left 0 --right 1 --calibration apps/vision/local/calibration.json --door apps/vision/local/door.json --experimental --preview --initial 0 --record --output apps/vision/output/live-first
```

초기 인원 0은 **정말 빈 공간에서 시작할 때만** 지정한다. 모르면 `--initial`을 생략해 순증감만 본다. `Q`/Esc 또는 Ctrl+C로 종료한다. `--max-pairs 300`으로 처리할 쌍 수를 제한할 수 있다. 초점 값/해상도를 바꿨다면 같은 조건에서 다시 보정한다.

`--experimental`은 보정/시간/파일 조건이 미검증임을 결과에 남기며 재실 품질은 degraded다. 이 상태의 이벤트는 기능 시험용이다. 정식 측정은 실측 보정 검증·노출 시차 시험과 모델 조건 확인을 마친 뒤 별도로 준비한다. 미검증 플래그를 단순히 true/verified로 바꿔 시험을 대신하지 않는다.

측정 설정 예시는 `apps/vision/config/measurement.json`에 있다. 프레임 수신은 독립 스레드·유한 큐로 처리하고 추론은 프레임 쌍 시각을 기준으로 기본 10Hz로 선택한다. 늦어진 추론이 원래 촬영 시각을 덮어쓰지 않는다. 한쪽 수신 실패·보정 해상도 불일치·큰 공백·모호한 사람 대응은 기록/오류 또는 품질 저하로 표시한다.

선택적인 시간 프로필은 `quality`, `method`, `offset_seconds: {a,b}`를 갖는 JSON이다. 시험 중에는 quality=`unverified`를 유지한다. 독립 시간 패턴 시험에서 검증한 offset·드리프트 범위와 방법을 기록한 뒤에만 verified를 사용한다. 시간 프로필 파일을 만든 것 자체가 노출 동기화 검증은 아니다.

## 5 같은 녹화로 다시 시험

```powershell
apps/vision/.venv/Scripts/python.exe apps/vision/run.py replay --input apps/vision/recordings/first --calibration apps/vision/local/calibration.json --door apps/vision/local/door.json --experimental --preview --output apps/vision/output/replay-real
```

`live --record`로 저장한 경우 입력은 `apps/vision/output/live-first/recording`이다. 실제 영상 재생에는 같은 모델을 실행한다. 동일 입력·같은 코드/설정/세션의 재실행은 이벤트 고유키로 중복을 막으며 다른 내용의 같은 이벤트 ID는 오류다.

`measurement.sqlite3`가 원장이고 `events.jsonl`·`summary.json`은 내보내기다. SQLite의 이벤트·집계·전이 체크포인트·전송 대기(outbox)는 하나의 트랜잭션이다. 외부 PostgreSQL 전송은 아직 구현하지 않았고 outbox까지만 제공한다. 진단 로그는 파일당 10MiB·백업 3개로 회전한다. 원본 녹화에는 자동 삭제를 적용하지 않으므로 여유 공간을 관리한다.

## 6 사람이 확인한 정답과 비교

정답 JSONL의 한 줄:

```json
{"door_id":"entrance","direction":"IN","time_interval":[1234.50,1234.60]}
```

시각은 녹화의 원 단조 시각과 같은 기준으로 작성한다. 다른 시각 기준의 정답을 섞지 않는다. 같은 문·방향·허용 시각 범위 안에서 이벤트를 일대일로 매칭하며 방향 반전은 FP와 FN으로 남긴다.

```powershell
apps/vision/.venv/Scripts/python.exe apps/vision/run.py evaluate --predicted apps/vision/output/replay-real/events.jsonl --truth apps/vision/local/truth.jsonl --output apps/vision/output/evaluation.json
```

현재 CLI 평가는 방향별 TP/FP/FN/precision/recall까지다. 재실 MAE·IDF1·종단 지연·현장 정확도 자동 판독을 구현했다고 설명하지 않는다. 전체 검증 범위는 [검증 계획](VALIDATION_PLAN.md)을 따른다.
