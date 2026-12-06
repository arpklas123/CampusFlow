# 출입 측정 모델 선정과 적용 범위

## 후속 문 모델 구현 (2026-11-15)

Grounding DINO tiny 고정 리비전 `a2bb814dd30d776dcf7e30523b00659f4f141c71`을 실제 내려받아 CPU 추론을 확인했다. 생성 문 이미지에서 검출·영상 윤곽·스테레오 기하 후보를 얻고 시험용 승인 후 기존 계수에 연결했다. 별도 초기 설정 명령이며 프레임별 라이브 경로에는 넣지 않는다. [자동 문 설정](AUTO_DOOR.md)을 따른다. 아래 DINO 미설치 문구는 이 추가 전 상태다. SAM·RTMO·FoundationStereo는 여전히 설치/실행하지 않았으며 실제 문 탐지 정확도와 Pi 성능은 미검증이다.

## 구현 확인 2026년 11월 15일

YOLOX-tiny HumanArt와 RTMPose-s의 공식 ONNX를 내려받아 원본 ZIP/ONNX 해시를 고정하고 생성 영상의 추론·COCO17 출력 형식을 실행 확인했다. `campusvision/models.py`의 고정 해시와 로컬 `apps/vision/models/runtime/manifest.json`을 따른다. 공개 OpenCV 샘플 영상 파일에서도 검출·포즈 출력을 생성했지만 정답 정확도는 평가하지 않았다.

ByteTrack은 MIT 조건의 **Supervision 0.27.0.post2 구현**을 사용한다. 초기 문서의 원 ByteTrack 직접 어댑터 제안을 이 배포 구현으로 구체화한 것이다. 카메라별 인스턴스와 원 검출 인덱스를 보존하며 테스트에서 분리를 확인했다. RTMLib 0.0.16 코드 조건은 Apache-2.0으로 확인했고, 실제 체크포인트의 추가 조건은 `unverified_checkpoint`로 남겼다. RTMO·DINO·SAM·FoundationStereo 가중치는 설치/실행하지 않았다. 아래 설치 전 문구는 원 설계 이력이다.

원 선정 검토일: 2026-11-11. 당시에는 설치·다운로드 전이었으며 현재 확인 범위는 위 2026-11-15 절을 따른다. 사용자는 비상업용 모델도 사용할 수 있다고 지정했다. 프로젝트 자체 라이선스 변경이나 코드 공개를 승인한 것으로 해석하지 않는다.

## 기본 조합

**장치 확정:** 사용자는 Raspberry Pi 5 8GB를 지정했다. 아래 balanced 조합은 정확도 비교 기준이며 Pi 라이브의 첫 시험은 `lightweight`의 YOLOX-tiny + RTMPose-s다. 두 모델 모두 장치에서 설치·벤치마크한 상태가 아니다. 문/영역 모델은 초기 설정, FoundationStereo는 PC의 오프라인 비교로 분리한다.

| 역할 | 설계상 선정 | 선택 이유와 제한 |
|---|---|---|
| 사람 검출 | RTMLib `Body balanced`의 YOLOX-m HumanArt | 사람 전용 검출에서 포즈까지 연결하는 공개 구현이 있음. 실제 출입구의 작은 사람·가림 성능은 미검증 |
| 2D 관절 | 같은 조합의 RTMPose-m body7, 입력 192×256 | 다중 인물 관절 대응의 기준. RTMLib 해독 결과를 COCO 17관절 순서로 정규화·확인하고 `to_openpose=False` 사용. 3D를 직접 출력하는 모델로 취급하지 않음 |
| 영상별 추적 | ByteTrack | 공개 구현·카메라별 박스 연속성. 검출 점수 하한을 추적의 저신뢰 단계보다 높게 잘라버리지 않음. 포즈 신뢰도는 별도로 평가 |
| 기하 | OpenCV 내부/스테레오 보정·삼각측량 | 미터 단위 측량 기준과 투영 행렬을 보존. 학습 모델의 깊이 추정과 독립적으로 검증 가능 |
| 실행 | Python + ONNX Runtime, OpenCV, NumPy, RTMLib, 할당용 SciPy 후보 | Java 앱에 추가하지 않음. 정확한 버전·OS/GPU 호환성은 첫 구현 단계에서 lock 파일로 고정 |

공식 RTMLib 구현의 balanced 모델 식별자는 `yolox_m_8xb8-300e_humanart-c2c7a14a.zip`과 `rtmpose-m_simcc-body7_pt-body7_420e-256x192-e48f03d0_20230504.zip`이다. 배포 URL은 [Body 구현](https://github.com/Tau-J/rtmlib/blob/main/rtmlib/tools/solution/body.py)에 있다. 경량 비교는 같은 구현의 YOLOX-tiny + RTMPose-s다. 모델을 바꿀 때 같은 정답 시험을 다시 실행한다.

RTMLib 솔루션이 박스·관절의 연결을 충분히 노출하지 않으면 검출기와 포즈 어댑터를 분리한다. 박스 N개와 포즈 N개를 행 순서만 보고 임의로 연결하지 않고 원 검출 ID를 보존한다. 공식 데모 FPS는 호스트·검출·양쪽 추적·기하 처리까지 포함한 본 시스템 속도로 사용하지 않는다.

## RTMO 비교 후보 검토

2026-11-11 사용자 요청은 **고려만 하는 것**이다. 기존 Pi 경량 기준 조합을 교체하거나 모델을 설치하지 않는다.

- [RTMO 공식 설명](https://github.com/open-mmlab/mmpose/blob/main/projects/rtmo/README.md)은 별도 사람 검출기 없는 one-stage 다중 인물 포즈 모델을 제공한다. 인원별 포즈 crop을 반복하는 기존 조합보다 복수 인물에서 유리할 가능성이 있어 비교 후보로 둔다. 공식 설명의 인원별 속도 우위가 Pi 5에도 그대로 성립한다고 가정하지 않는다.
- 첫 비교 후보는 공식 ONNX가 있는 **RTMO-t body7 416×416**, 정확도 비교 후보는 **RTMO-s body7 640×640**다. 전자는 더 작은 입력으로 시험할 수 있으나 공식 COCO 지표도 s보다 낮아 작은 사람·골반 관절 정확도를 함께 확인해야 한다. 공식 지연 표는 V100 GPU 기준이며 Pi 실시간 근거가 아니다.
- RTMO는 기존 사람 검출 + 2D 관절 단계의 대체 후보다. 카메라별 추적, 두 영상의 동일 인물 대응, 시간 정렬, 보정, 삼각측량, 문 통과 판정은 계속 필요하다.
- [RTMLib RTMO 어댑터](https://github.com/Tau-J/rtmlib/blob/main/rtmlib/tools/pose_estimation/rtmo.py)는 현재 공개 호출 결과로 관절과 관절 점수를 반환한다. 내부에 있는 박스·검출 점수를 그대로 반환하지 않으므로 ByteTrack 연결 시 해당 출력 보존이 필요하다. 검출 없음 처리도 실제 빈 배열 계약과 맞는지 검사한다. 단순 모델 파일 교체로 기존 계약이 유지된다고 가정하지 않는다.
- 향후 같은 Pi 5·녹화 쌍·정답에서 RTMO-t / RTMO-s / YOLOX-tiny + RTMPose-s를 비교한다. 인원 1·2·4·6명별 처리율·지연·골반 유효 관측률·카메라 간 오대응·최종 입퇴장 정확도와 미확정률을 보고 판단한다. 가중치 조건·해시와 실제 ARM 실행은 아직 미확인이다.

## 문 자동 설정과 깊이 비교

| 모델 | 적용 시점 | 출력 사용 방식 |
|---|---|---|
| `IDEA-Research/grounding-dino-tiny` | 초기 설정 또는 명시적 재등록 | `door . doorway . door frame .` 같은 프롬프트를 고정·기록해 양쪽 영상의 후보 박스를 제안. 프롬프트별 성능 시험 필요 |
| `sam2.1_hiera_tiny.pt` | 문 후보 영역이 모호할 때 선택 | 박스/점 프롬프트로 영역 보완. 마스크 외곽이 곧 문틀 3차원 모서리라는 가정은 금지 |
| FoundationStereo 공개 체크포인트 | GPU의 오프라인 깊이 비교 | 정렬·왜곡 보정된 스테레오 영상과 실제 내부 파라미터·기선 필요. 시차·점군을 골반 삼각측량 및 실측 표적과 비교 |
| 기존 EfficientDet-Lite0 | 검출 기준선 비교 | 박스만으로 같은 신체 점을 복원할 수 없어 현재 3차원 파이프라인의 단독 대체 모델이 아님 |

문 제안 모델은 측정 프레임마다 계속 실행하지 않는다. 고정 개구부를 승인·저장한 뒤에는 고정 마커/특징의 보정 유효성만 감시한다. 문 후보의 2D 박스 두 개만으로 정확한 개구 폭·높이·실내외 방향을 확정할 수 없다.

FoundationStereo는 연구 전용 사용 조건이 있어 사용자의 허용 범위에서 비교 후보로 포함했다. 자체 공개 예시도 정렬된 좌우 영상을 요구한다. 큰 시점 차·가림·웹캠 시간 오차를 모델 자체가 해결한다고 가정하지 않는다. Pi 4 실행 경로로 선정하지 않는다.

## 코드와 가중치의 조건 기록

| 자료 | 확인된 표기 | 미확인 또는 적용 경계 |
|---|---|---|
| [RTMLib LICENSE](https://github.com/Tau-J/rtmlib/blob/main/LICENSE), [MMPose LICENSE](https://github.com/open-mmlab/mmpose/blob/main/LICENSE), [YOLOX LICENSE](https://github.com/Megvii-BaseDetection/YOLOX/blob/main/LICENSE) | 코드 Apache-2.0 | **이 사실만으로 모든 학습 데이터·개별 ONNX 체크포인트 조건까지 확정하지 않음.** 구현 첫 단계에서 실제 다운로드 파일의 원 배포·모델 카드·동봉 조건 확인 |
| [ByteTrack LICENSE](https://github.com/FoundationVision/ByteTrack/blob/main/LICENSE) | 원 코드 MIT | Ultralytics 안의 포팅 코드를 가져오면 원 저장소의 MIT만으로 설명하면 안 됨. 기본 설계는 원 구현 기반 어댑터 |
| [Grounding DINO 코드](https://github.com/IDEA-Research/GroundingDINO/blob/main/LICENSE), [제공자 모델 카드](https://huggingface.co/IDEA-Research/grounding-dino-tiny) | 코드와 tiny 모델 카드 Apache-2.0 표기 | 프롬프트 문 검출의 현장 정확도는 별개 |
| [SAM 2 공식 설명](https://github.com/facebookresearch/sam2#license) | 코드·체크포인트 Apache-2.0 명시 | 동봉 제3자 코드·폰트 등은 각 조건 유지. 데모 전체를 복사할 필요 없음 |
| [FoundationStereo LICENSE](https://github.com/NVlabs/FoundationStereo/blob/master/LICENSE) | NVIDIA 커스텀 조건의 비상업 연구 목적 한정 | 단순히 돈을 받지 않는 모든 운영 용도를 허용한다고 확대하지 않음. 실제 체크포인트의 배포 조건도 기록 |
| [Ultralytics 라이선스 안내](https://www.ultralytics.com/license)와 [코드 LICENSE](https://github.com/ultralytics/ultralytics/blob/main/LICENSE) | 제공자는 코드·모델에 AGPL-3.0 또는 Enterprise 조건 안내 | 비상업용이면 아무 의무가 없다고 설명하지 않음. 현재 private 저장소의 기본 조합에는 선정하지 않음 |

사용자의 비상업 모델 허용에 따라 후보를 넓혔으며 추가 공개 의무를 임의로 수락하지 않았다. 위 내용은 제공자가 표시한 조건의 확인 기록이다. 파일별 조건이 불명확하면 `license_status=unverified`로 남기고 정식 측정 기준 모델로 확정하지 않는다.

## 모델 파일 고정 절차

구현 때 `apps/vision/models/manifest.json`을 추가하고 다음을 모델마다 저장한다: `model_id`, `task`, 원 배포 URL, 다운로드 시각, 저장소 commit/Hub revision, 파일명·바이트 수·SHA-256, 코드/가중치/데이터 조건의 근거 URL, 입력 크기·색 순서·정규화·키포인트 순서·출력 정의, 실행 provider·정밀도, `license_status`.

지금 가중치를 받지 않았으므로 SHA-256·리비전·정확한 패키지 버전은 **미확정**이다. 추측한 해시나 이미 재현된 것처럼 보이는 lock 파일은 만들지 않는다. 체크포인트 변경·내보내기·양자화 시 새 모델 ID와 해시를 만들고 좌표 및 이벤트 회귀를 수행한다.

RTMPose의 근거는 [OpenMMLab 프로젝트 설명](https://github.com/open-mmlab/mmpose/blob/main/projects/rtmpose/README.md), [RTMLib](https://github.com/Tau-J/rtmlib)다. 모델의 선정은 이 프로젝트의 설계 판단이며 C920 교내 측정 정확도 검증 결과가 아니다.
