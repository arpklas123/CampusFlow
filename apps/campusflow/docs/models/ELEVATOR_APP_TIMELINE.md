# 사건 운행과 Main·화면·Export 연결

2026-12-02 원화관 후속: 사용자 전달 방문 경험에 따라 입구/로비는 2층으로 설정했다. 원화관 2대(5010-248·5010-249)는 등록 운행범위2~7과 앱 등록층1~6의 교집합2~6에 연결한다. 1층은 계단 접근을 유지하고 7층을 생성하거나 층번호를 이동하지 않는다. 1층 승강기 미정차는 전언과 등록 범위에 따른 사용자 승인 시나리오이며 현장 버튼/도면 확정과 구분한다. 활성 호기는15대, 사건 가상그룹은9개다.


2026-11-30 통합 후속: 챗봇/MySQL과 함께 실행할 때는 [통합 계약](ELEVATOR_CHAT_INTEGRATION.md)을 우선한다. CSV/DB와 사건 모드를 독립 선택하고, 분 질의 전 초 화면을 정각에 멈춘다. GUI는 월~금 순환/하단 추이 그래프 없는 develop 배치를 유지하며 사건 표시·질의는 09:00부터 허용하되 실제 출발 전 미계상을 유지한다. 아래 개별 PR 단계의 화면/시작 시각/미연결 기록과 구분한다.

2026-11-30 후속: 사건 앱의 최종 선택은 [현재 상태 ETA·실제 도착 시 선택](ELEVATOR_LIVE_CHOICE.md)을 따른다. 기존 고정 선택 API는 비교 기준으로 유지하며, 아래 고정 예상/사전 계획 설명은 해당 API 또는 이전 앱 단계의 범위다. 계단 계산·배차·초 단위 조회는 유지한다.

2026-11-30 후속: [초 단위 조회·Swing 재생](ELEVATOR_SECONDS_PLAYBACK.md)을 추가했다. 사건 모드의 ±1초/초 시계·칸 위치/방향/문 단계 표시와 CSV의 밀리초 저장을 지원한다. 아래 분 단위 커서/후속 기록은 #135 당시 기준이며 Export의 분 프레임·HTML 연결은 그대로다.

2026-11-29 · #115/#131 후속. 기존 공통 사건 큐를 `SimulationEngine.snapshotAt`에 연결한다. `--elevator-events`로 선택하며 인자가 없는 실행은 기존 평균 대기 모델이다. 등록 사양이나 학교의 실제 운행 정책을 변경한 것이 아니다.

## 실행

저장소 루트 또는 `apps/campusflow`에서 실행한다. 루트 스크립트가 앱 작업 디렉터리를 맞춘다.

```bat
run.bat --elevator-events
```

직접 실행/Export는 앱에서 컴파일한 클래스 경로를 사용한다.

```text
java -cp out campusflow.Main --elevator-events [dataDirectory] [walkScenario] [elevatorScenario] [eventScenario] [areaScenario]
java -cp out campusflow.Export --elevator-events [output] [walkScenario] [elevatorScenario] [eventScenario] [areaScenario]
```

생략 시 각각 기존 `data/generated`, `data/walk_scenario.csv`, `data/elevator_scenario.csv`와 새 `data/elevator_event_scenario.csv`, `data/elevator_area_scenario.csv`를 사용한다. Export 기본 출력은 `build/simdata.json`이다. 중간 인자를 바꾸려면 앞선 위치 인자도 지정한다. CSV 입력 경로이며 별도 DB 통합 브랜치의 `--db`와 결합한 명령은 아니다.

## 명시적 가상 실행 입력

`ElevatorEventLoader → ElevatorEventProfile`은 io → model 경계를 유지한다. 다음 13개 열을 요구하고 모든 활성 호기를 정확히 한 행씩 입력한다. 누락·중복·미등록 호기, 잘못된 초기층·수치·근거는 파일/행 진단으로 거부한다. 로더는 등록 캠퍼스를 변경하지 않는다.

```csv
elevatorId,groupId,initialFloorId,start_seconds,open_seconds,close_seconds,boarding_seconds,alighting_seconds,up_weight,down_weight,expected_wait_seconds,departure_lead_seconds,source
```

동봉 CSV의 값은 아래의 **미보정 가상 실행 조건**이다. 사용자 승인 순간 면적 상한80%와 구분한다.

| 항목 | 동봉 값과 범위 |
|---|---|
| 그룹 | 활성13대를 동일 정차층 기준 가상8그룹으로 명시. 실제 제어 그룹 미확인; 실행 중 자동 그룹 추론 없음 |
| 초기층·시작 | 각 호기의 등록1층, 자정0초 |
| 문·승하차 | 문 열기4초/닫기4초, 1인 승차·하차0초. 기존 합산8초를 분리한 가정이며 측정값 아님 |
| 선택 비용 | 계단 상행·하행 가중치 각1 유지. CSV의 예상30초는 고정 API/기준 계획용이며 사건 앱의 최종 비용은 현재 상태 예측을 사용. 실제 대기에 예상값을 더하지 않음 |
| 출발 여유 | 수업 시작600초 전. 직전 수업 종료/네트워크 시작과 비교하며 실제 도착 지연은 후속 구간에 전파 |
| 면적 | 별도 호기별 파일. 본관1/인문사회관/산학협력관 각9명, 나머지 활성 호기 각10명; 합산하지 않음 |

각 그룹은 동일 정차층/시작 시각을 요구하고 그룹 내 예상 대기도 같아야 한다. 모든 그룹은 같은 상하행 계단 가중치와 출발 여유를 사용한다. 선택 예측 기준 호기는 그룹의 ID 정렬 첫 호기다. 출입층은 기존 자동 계획의 유일한 외부 WALK 연결층 규칙을 사용하며 모호하면 입력 오류로 거부한다.

## 계산과 조회

`Main/Export → 입력 로더 → SimulationEngine → EventCampusSimulation → CampusJourneyPlanner → CampusElevatorSimulation(network, walk, day, plans)` 순으로 구성한다. 그룹별 실행 설정에 각 호기의 `ElevatorAreaLimit`을 전달한다. 월~토와 빈 일요일의 사건 기록을 생성 때 완료하며 조회는 읽기 전용이다. Main의 데이터 로딩·주간 계산은 EDT 밖에서 실행하고 화면 생성만 EDT에 전달한다.

어댑터는 새 엔진의 상태를 기존 Occupancy에 한 번씩만 집계한다. 수업은 층/수업, 출발 전·일정 사이 대기는 층/대기, 구간 이동·보행 진입 대기·승강장 대기·객실 탑승은 이동 상태다. 보행/승강장 대기는 노드 큐로만 집계하고 층 재실이나 간선 이동에 중복하지 않는다. 실제 배정된 ElevatorLink의 객실 인원이 해당 호기의 탑승 인원이 된다. WalkMetrics와 병목 목록도 같은 시간축에서 가져온다.

이 모드는 기존 5분 체류 규칙을 적용하지 않는다. 첫 출발 전은 미계상이며 일정 사이에는 다음 출발까지 직전 도착층에 머문다. 최종 일정 종료 뒤에는 미계상이다. 지각하면 수업 시각만으로 층에 순간이동하지 않는다. 실제 도착/수업 종료까지의 범위로 전체 요일의 시작·종료 분을 산정한다. 이 차이는 새 사건 모델의 체류 계약이다.

## 표시와 출력 계약

`SimulationSnapshot.getElevatorStates()`는 불변 호기별 실제 모델 상태다. 기존 모드는 빈 맵이다. 층 상세와 우측 통계는 사건 모드에서 차량 단계·현재층/이동 목표층, 승강장 대기, `실제 탑승/유효 한도`와 한도 기준 막대를 표시한다. 기존 모드는 이용 수요 표시를 유지한다. 면적 점유는 균일한 1인 면적을 사용한 계산값이며 측정값이 아니다.

Export는 기존 필드를 유지하고 사건 모드에서만 `frames[day].cars[minute][elevatorId]`를 추가한다. 항목은 `level`, `phase`, `direction`, `onboard`, `queued`, `ratedCapacity`, `boardingCapacity`, `areaOccupancy`다. 면적 미적용 점유율은 null로 표현한다. 기존 `elevator` 배열은 사건 모드에서는 `[탑승, 대기]`, 평균 대기 모드에서는 `[이용 수요, 대기]`다. 루트 scenario에 가상 사건 운행을 명시한다. 기존 HTML 목업 템플릿의 새 cars 표시 기능은 이번 범위에 포함하지 않는다. CSV 보고서는 같은20열과 행 유형을 유지하고 count의 의미/유효 한도 적용 여부를 source로 구분한다. capacity는 등록 정원이다.

GUI 커서는 계속 분 단위다. 실제 사건과 위치를 조회하지만 초 단위 재생/보간 애니메이션, 유한 대기 공간·상류 차단, 실측 선호 보정, 버튼 호출 통합/재배정은 후속이다. #115/#131 전체를 종료하지 않는다.

## 검증

- 전체 컴파일, 29/29묶음·105,815개 검사 통과. 새 연결919개는 인원/차량/보행 대기 집계·지각·되감기/4스레드 조회·입력 오류·불변 차량 맵·실제 Swing 층 컴포넌트 렌더를 포함한다. 기존 Swing137개도 실행했고 JFrame 생략은 없다. 컴포넌트 PNG의 숫자/막대/차량 상태를 시각 확인했다. Main 전체 창의 수동 조작 검증과는 구분한다.
- 학교 그래프·합성 학생 CSV의 새 Export를 JVM 힙 상한256MiB로 실행했다. 6요일4,686시점에서 층/구간/보행큐/승강장/학생 수 보존, 활성13대의 객실/유효 정원/면적80% 상한과 기존 elevator 집계 일치를 확인했다. 현장 정확도나 전체 프로세스 메모리 보증은 아니다.
- Verify4,746시점 인원 보존과 보행 처리율0.5/2배 시나리오를 통과했다.
- 인자 없는 Export는 PR #134 기준 JSON과 SHA-256이 동일하다. 입력/로그/렌더 산출물은 Git 제외 `build/elevator-app/`에 두며 원천/생성 CSV와 목업 HTML은 재생성하지 않았다.

근거와 가정은 [공통 출처](../../../../docs/data/SOURCES.md), 이전 코어 계약은 [공통 시간축](WALK_ELEVATOR_TIMELINE.md)·[학교 면적](SCHOOL_ELEVATOR_AREA_SCENARIO.md)을 따른다.
