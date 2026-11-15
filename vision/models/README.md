# 비전 모델

## 기본 런타임 모델 (2026-11-15)

기본 비전 실행은 `campusvision/models.py`의 `models download` 명령으로 공식 YOLOX-tiny HumanArt와 RTMPose-s ONNX를 설치한다. `runtime/`의 ZIP·ONNX·manifest는 로컬 파일이며 Git에서 제외된다. ZIP/ONNX SHA-256은 코드에 고정했다. 코드의 라이선스와 체크포인트 조건 확인은 구분하며 manifest의 `unverified_checkpoint` 표기를 유지한다. 설치·시험은 [RUNBOOK](../docs/RUNBOOK.md)을 따른다.

## 기존 비교 기준 모델

- 파일: `efficientdet_lite0_int8.tflite`
- 출처: Google MediaPipe Object Detector의 EfficientDet-Lite0 int8, 버전 1
- 원본: https://storage.googleapis.com/mediapipe-models/object_detector/efficientdet_lite0/int8/1/efficientdet_lite0.tflite
- 입력 해상도: 320 × 320
- 파일 크기: 4,602,795바이트
- SHA-256: `0720bf247bd76e6594ea28fa9c6f7c5242be774818997dbbeffc4da460c723bb`

이 파일은 재학습한 모델이 아니라 출입구 사람 탐지 실험의 기준 모델이다. 교실 뒤 높은 위치에서 촬영한 영상의 정확도와 라즈베리파이 처리 속도는 아직 검증하지 않았다.
