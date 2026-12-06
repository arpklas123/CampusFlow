# 문 자동 탐지와 승인

기준일: 2026-11-15. Grounding DINO tiny 기반 초기 문 후보 탐지를 추가했다. 실시간 계수에는 문 모델을 넣지 않는다. PC에서 한 번 만든 `door.json`을 Pi로 옮겨 기존 모델로 계수할 수 있다. Pi 문 모델 실행 성능은 미검증이다.

```mermaid
flowchart LR
    Images["보정된 좌우 이미지"] --> DINO["Grounding DINO tiny<br/>문 의미 검출"]
    DINO --> ROI["박스 안 영상 윤곽<br/>OpenCV 사각형 후보"]
    ROI --> Geometry["에피폴라 / 삼각측량<br/>평면 / 직각 / 크기 검사"]
    Geometry --> Proposal["proposal.json + 좌우 PNG<br/>항상 미승인"]
    Proposal --> Review["같은 고정 문틀 / 코너 대응<br/>후보 번호 / 실내외 확인"]
    Review --> Accept["accept-door --approve"]
    Accept --> Door["door.json<br/>보정 ID / 모델 / 입력 해시"]
    Door --> Live["기존 live / replay"]
```

## 동작과 한계

검출 박스 모서리를 물리적 대응점으로 가정하지 않는다. 박스 안의 실제 영상 윤곽에서 볼록 사각형을 찾고, 양쪽에서 위/아래·좌/우 순서를 정할 수 있는 직립 문에 한해 기하 후보를 만든다. 카메라가 크게 회전하거나 문이 부분적으로 가려지고 윤곽이 약하면 후보가 없을 수 있다. 검출 없음/기하 실패 시 문을 저장하거나 계수를 활성화하지 않는다. 기존 수동 등록으로 보완할 수 있다.

평면·직각·크기 검사는 문짝/창과 고정 문틀을 완전히 구별하지 못한다. **양쪽 PNG에서 같은 고정 문틀 네 코너인지 확인하는 승인이 필수**이며 완전 무인 등록은 아니다. SAM 2.1 보완은 아직 없다.

## 설치와 후보 탐지

프로젝트 루트의 Windows PowerShell 예시다. Linux는 Python 경로를 `apps/vision/.venv/bin/python`으로 바꾼다. 별도 requirements는 무거운 초기 설정용 의존성이며 기본 Pi 라이브 의존성을 늘리지 않는다.

```powershell
apps/vision/.venv/Scripts/python.exe -m pip install -r apps/vision/requirements-door.txt
apps/vision/.venv/Scripts/python.exe apps/vision/run.py door-model
apps/vision/.venv/Scripts/python.exe apps/vision/run.py detect-door --calibration apps/vision/local/calibration.json --image-a apps/vision/local/door/a_0000.png --image-b apps/vision/local/door/b_0000.png --output apps/vision/output/door-proposal-1
```

같은 고정 설치·초점·해상도의 좌우 정지 이미지와 보정 파일을 사용한다. 촬영 동기화 검증은 별도다. 결과 폴더의 `proposal.json`, `door-a.png`, `door-b.png`를 확인한다. PNG의 `후보번호:코너번호`는 BL → BR → TR → TL이다. 여러 후보면 같은 고정 문틀에 해당하는 번호를 고르고, 틀린 후보는 승인하지 않는다.

모델은 `IDEA-Research/grounding-dino-tiny`, 리비전 `a2bb814dd30d776dcf7e30523b00659f4f141c71`로 고정했다. safetensors 689,359,096바이트, SHA-256 `1a2412ef99bd74bcd3c2a246fa1e48581f8889a1300c9051974741314fc042f3`이다. 설정과 토크나이저도 manifest의 파일 해시를 확인한다. 다운로드 명령만 네트워크를 사용하며 추론은 로컬 모델·CPU로 실행한다. 사용 조건은 `unverified_checkpoint`로 남긴다. 원문·적용 한계는 [출처](../../../docs/data/SOURCES.md)를 따른다.

프롬프트는 `a door. a doorway. a door frame.`, 검출 임계값 0.3·텍스트 임계값 0.25다. `--threshold`, `--text-threshold`로 변경하고 결과에 기록한다. 기하 한도(에피폴라 3px, 직각/평행 검사, 폭 0.5~4m·높이 1.5~4m)와 함께 첫 실험용 가정이며 현장 최적값이나 모든 문의 사양이 아니다.

## 승인과 측정

```powershell
apps/vision/.venv/Scripts/python.exe apps/vision/run.py accept-door --proposal apps/vision/output/door-proposal-1/proposal.json --candidate 0 --camera-a-side outside --approve --output apps/vision/local/door-auto.json
apps/vision/.venv/Scripts/python.exe apps/vision/run.py live --left 0 --right 1 --calibration apps/vision/local/calibration.json --door apps/vision/local/door-auto.json --experimental --preview --initial 0 --output apps/vision/output/live-auto-door
```

A 카메라가 실내면 `inside`다. 실제 빈 공간에서만 `--initial 0`을 사용하고 모르면 생략한다. 승인 명령은 모델을 다시 로딩하지 않고 기하를 재검사한다. 기존 문 설정·후보 결과는 덮어쓰지 않는다. 문 파일에는 모델·리비전·입력 이미지 해시·후보 파일 해시·보정 ID를 남긴다. 보정이 달라지면 측정 코어가 문 설정을 거부한다. 승인 자체가 현장 공간 정확도나 노출 시간 검증을 대신하지 않는다.

## 노캠 확인

`apps/vision/run.py test`에 문 관련 13개 검사를 추가했다. 가상 문틀 3D 네 점을 양쪽 영상에 투영해 면을 그리고, 모의 의미 검출을 입력한다. 영상 윤곽 → 3D 후보 → 승인 → 기존 계수 경로와 검출 없음·빈 영상·틀린 좌우 대응·찌그러진 평면·작은 창 크기·중복·해상도/보정 불일치·조건 미확인 상태의 정식 측정 차단을 검사한다. 모의 검출을 사용하는 테스트는 Grounding DINO 정확도 평가가 아니다.

별도로 실제 Grounding DINO 가중치를 사용해 생성 이미지 두 장에서 기하 유효 후보 1개를 얻었다. 그 후보로 만든 문 설정과 합성 사람 입력을 기존 replay에 넣어 IN 1 / OUT 0 / 초기 4 → 최종 5를 확인했다. 이는 생성 이미지의 통제된 기능 시험이며 실제 건물의 문 탐지 정확도 검증은 아니다. 상세 결과는 [검증 기록](TEST_RESULTS.md)을 따른다.
