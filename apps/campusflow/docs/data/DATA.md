# 데이터 입력·생성·출력

2026-11-30 통합 후속: 기본 CSV와 선택적 MySQL 읽기 전용 입력을 지원한다. CSV/DB 입력과 평균/사건 운행은 독립 선택하며 [통합 계약](../models/ELEVATOR_CHAT_INTEGRATION.md)의 옵션/경로/질의 시각 정책을 따른다. 아래 기준일 설명의 DB 미연결 상태는 당시 기록이다.

기준: 2026-11-11 develop `18b9a73`. 출처와 확실성은 [SOURCES.md](../../../../docs/data/SOURCES.md), 계산은 [아키텍처](../architecture/ARCHITECTURE.md)와 [모델 문서](../../../../docs/README.md#현재-기준-문서)를 따른다. Java 앱은 CSV를 읽으며 엑셀·공용 DB를 직접 조회하지 않는다.

## 파일 역할과 현재 규모

| 파일·폴더 | 역할 | 관리 방식 |
| --- | --- | --- |
| `data/26-2_최종_시간표_수정본.xlsx` | 강좌·시간·강의실·제한인원 | 보관 입력. 공식 입수 경위는 출처 문서의 한계 참고 |
| `data/26-2_수강인원현황.xlsx` | 분반별 수강 목표·대체 정원 | 최종 시간표와 1,527개 분반 일치. `완료` 합 51,953석 |
| `data/simulation_inputs/` | 재적·교양 및 전공 성적 집계 엑셀 | 합성 생성의 입력. 실제 개인 기록이 아님 |
| [합성 원천](../../data/simulation_source/README.md) | 가상 학생 프로필·수강배정·보고서 | 생성 규칙으로 재현. 세부 자격·미배정 한계는 해당 README |
| `data/synthetic_student_timetables.xlsx` | 추출기에 전달하는 합성 학생·수강배정 | 원천 CSV에서 생성한 산출물 |
| `data/generated/` | 아래 CSV 6종 | `tools/extract.py` 산출물. 직접 수정 금지 |
| `data/periods.csv` | 교시·시작·종료 시각 | 수기 관리 |
| `data/campus_places.csv`, `data/campus_walks.csv` | 지도 장소·보행망·굴곡 | 수기 관리. 추출기와 지도에서 공통 사용 |
| `data/dorms.csv` | 동별 성별·정원과 선택적 출발 장소 대응 | 수기 관리. 표시명 파일과 별개 |
| `data/dorm_display_names.csv` | 기존 장소 키와 화면용 101~108동 | 수기 관리. 계산·배분은 바꾸지 않음 |
| `data/walk_scenario.csv` | 폭·처리율·시간창·근거 | [보행 모델](../models/BOTTLENECK_MODEL.md)의 스키마 적용 |
| `data/elevator_scenario.csv` | 호기·정차 층·시간 가정·활성 여부 | [엘리베이터 모델](../models/ELEVATOR_MODEL.md)의 스키마 적용 |
| `data/research/`, [참고 거리 CSV](../../data/reference/README.md) | 조사·예비 추정 자료 | 런타임 입력과 구분 |

| 생성 CSV | 행 수 | 의미 |
| --- | ---: | --- |
| buildings.csv | 78 | 실제 장소 32 + 실외 합류점 35 + 대표 진입점 11 |
| floors.csv | 115 | 강의동 층 48 + 비강의 21 + 실외 46 |
| rooms.csv | 295 | 강의실 정원 산출 근거 |
| links.csv | 127 | STAIR 37 + WALK 90 |
| students.csv | 8,826 | 합성 학생 명부 |
| timetable.csv | 52,007 | 대면 수업 구간. 과목 신청 건수와 다름 |

과목 신청은 46,968건이다. 대면 일정이 없는 학생은 앱 CSV 대조 기준 **508명**이며 학생 명부에는 남는다. 합성 원천 안내의 구분은 신청 자체가 없는 46명과 신청은 있으나 대면 일정이 없는 462명이다. 실제 학생의 휴학·현장실습 등 원인을 이 값으로 추정하지 않는다.

`links.csv` 127개와 기본 실행 그래프 314개는 범위가 다르다. 앱이 활성 승강기 13대의 정차 층 쌍 간선 187개를 메모리에서 추가한다. 원천 CSV나 DB links 테이블에 승강기 간선이 생성됐다는 뜻이 아니다.

## 생성과 검증 흐름

1. 합성 자료를 바꿀 때는 [원천 README](../../data/simulation_source/README.md#재생성과-검증)의 생성 순서를 따른다. 선택적 생성기는 `requirements-simulation.txt`의 Python 패키지를 사용한다.
2. `python tools/test_simulation_eligibility.py`로 자격·가상 전공·원천 배정을 확인하고 합성 엑셀을 만든다.
3. `python tools/extract.py`로 엑셀·교시·장소·보행망·출발지 입력을 읽어 CSV 6종을 생성한다. 추출기는 Python 표준 라이브러리만 사용한다.
4. Java 컴파일·TestRunner·Verify와 [파이프라인 CSV 검사](../../pipeline/README.md)를 실행한다. 의도한 수치 변경은 원인과 기준 커밋을 기록한다.
5. 화면 목업을 갱신하는 작업이면 Export 후 `python tools/build_mockup.py`를 실행한다. 이번 마크다운 정리에서는 생성 데이터를 다시 만들지 않는다.

원본 엑셀의 내용을 볼 때는 `python tools/peek_xlsx.py`를 사용한다. Java 앱·추출기에 Apache POI·pandas·openpyxl 의존성을 추가하지 않는다. 공용 DB 적재는 별도 절차이고 `.env`는 자동으로 읽지 않는다.

## 공통 CSV 스키마

UTF-8로 관리한다. 헤더의 철자·순서는 현재 생성 파일을 따른다. 앱의 기본 로더와 파이프라인 파서는 별도 구현이므로 한쪽의 지원 범위를 다른 쪽에 그대로 적용하지 않는다. 파이프라인은 인용된 줄바꿈도 처리하며 오류에 파일명·행 번호를 제공한다.

### buildings.csv

```csv
buildingId,name,kind,x,y
B01,본관,LECTURE,586,174
```

ID·이름은 참조 키다. 좌표 예시는 형식 설명용이며 실제 위치는 생성 CSV·장소 CSV를 우선한다. `kind`는 `LECTURE`, `DORM`, `FACILITY`, `STOP`, `GATE`, `FIELD`, `JUNCTION`, `ENTRANCE`다. 실외 합류·진입점은 강의동으로 집계하지 않는다.

### floors.csv

```csv
floorId,buildingId,floor,capacity,roomCount
본관-3F,B01,3,718,16
```

ID는 `{건물명}-{층}F`다. 층 정원은 강의실 정원 합이며 법정 수용 인원·복도 면적이 아니다. 강의동의 자연 B1·스포 3층도 이동 연결을 위해 정원 0으로 남는다. `roomCount` 예시는 형식 설명이며 개별 값은 현재 CSV를 확인한다.

### rooms.csv

```csv
floorId,building,room,capacity
본관-6F,본관,619,200
```

층 정원의 산출 근거이며 경로 노드가 아니다. 제한인원을 우선하고 누락 시 수강인원현황의 `계`로 대체한다. 같은 호실은 최대 정원을 사용한다. 개인별 합성 배정 목표의 `완료`와 구분한다.

### links.csv

```csv
type,from,to,distance,capacity
STAIR,본관-2F,본관-3F,20,80
```

STAIR는 인접 층, WALK는 실외 보행 구간이다. WALK 형상은 [보행망](../models/WALK_NETWORK.md)에서 설명한다. WALK `capacity=0`은 미정이며 통행 불가가 아니다. 시나리오 명/분 처리 용량과도 별개다. ELEVATOR는 이 파일에 넣지 않고 호기 설정에서 등록한다.

### students.csv

```csv
studentId,name,major,grade,startFloorId,speed
20260000001,20260000001,간호학과,1,학생회관앞-1F,1.3
```

예시는 스키마 설명용 합성 값이다. 이름은 학번으로 대체하며 속도 단위는 m/s다. 출발 장소는 생활관 또는 캠퍼스 진입점이다. 통학생 6,366명은 5개 지점에 CRC32로 배분하며 실제 교문별 유입 비중은 아니다.

### timetable.csv와 교시

```csv
studentId,day,startTime,endTime,floorId,room,subject
20260000001,화,09:30,11:20,보건-5F,503,간호실무영어
```

요일은 월~토이며 연속 교시는 묶는다. `data/periods.csv`는 `period,startTime,endTime`이다. 현재 1교시 09:30~10:20, 이후 60분 주기이며 0교시는 09:00~09:30이다. 공식 시행 학기 근거는 [출처의 확인 과제](../../../../docs/data/SOURCES.md#1-시간표와-학생-데이터)를 따른다.

호수의 첫 숫자로 층을 추출한다. `공학 306A`는 3층, `인문 B129`는 B1, `자연 B205`는 B2다. 원격 단독·강의실 없음은 이동을 만들지 않고 혼합 수업은 대면 교시만 남긴다. 상담지도·영성생활지도 등 비강의 과목은 정원·노드 생성에서 제외한다. 세부 규칙은 추출기와 `FloorRuleTest`를 함께 확인한다.

## 생활관 표시명과 출발지

화면용 표시는 `data/dorm_display_names.csv`의 `place,display_name,source`로 관리한다.

| 기존 장소 키 | 표시명 |
| --- | --- |
| N동 / S동 | 101동 / 102동 |
| 애국관M동 / 애국관W동 | 103동 / 104동 |
| C동 / D동 | 105동 / 106동 |
| B동 / A동 | 107동 / 108동 |

등록된 DORM 장소와 101~108동 범위, 중복 장소·표시명, 빈 근거를 검사한다. 파일 또는 개별 대응이 없으면 기존 이름으로 폴백한다. 잘못된 파일은 파일명·행 번호를 포함해 거부한다.

내부 장소명·건물/층 ID·좌표·학생 출발지·수용 인원·경로 키는 유지한다. `CampusLayout.Place.getDisplayName()`과 layout 표시 메서드는 화면용이며 Export는 `layout.places[].label`을 추가한다. 지도·툴팁·보행 상세·통계·목업은 같은 표시명을 사용한다.

표시명 연결은 학생 배분 보정과 다르다. **`data/dorms.csv`의 `place`는 비어 있으며**, 숫자 동별 인원·성별은 보존하되 지도 출발 위치는 8곳에 균등 대용한다. 전부 채우면 추출기의 동별 정원 배분이 달라지므로 별도 검토가 필요하고 일부만 채우는 입력은 거부한다. 총 기숙사생은 2,460명이다.

C=105·D=106은 사용자 지정이며 모든 대응이 현장·학교 담당자 확인을 받은 것은 아니다. [근거 수준](../../../../docs/data/SOURCES.md#3-생활관-자료와-출발지)과 [당시 조사·결정 원문](../archive/changes/DORM_DISPLAY_NAMES.md)을 보존한다.

## 거리와 모델 수치

런타임 축척 1px=1.1063m는 지도·POI 대응 적합 추정이다. RMS 잔차·재현 자료의 한계는 [출처](../../../../docs/data/SOURCES.md#2-지도와-보행-거리)를 따른다. 카카오 캡처의 30m/60px는 별도 이미지용이며 이 축척과 혼용하지 않는다.

계단 20m는 약 15초 이동에 대응하는 등가 거리다. 1개당 40명과 본관 계단 수 2라는 입력은 코드 정책이며 현장 검증 근거가 부족하다. 실제 길이·개수가 검증됐다는 뜻으로 쓰지 않는다. 보행 폭·승강기 시간·행동 상수도 [가정 목록](../../../../docs/data/SOURCES.md#6-코드에-들어간-수치와-근거가-부족한-가정)에서 구분한다.

## 실행 인자

```powershell
java -cp out campusflow.Main [앱 CSV 폴더] [보행 시나리오 CSV] [엘리베이터 설정 CSV]
java -cp out campusflow.Export [출력 JSON] [보행 시나리오 CSV] [엘리베이터 설정 CSV]
java -cp out campusflow.Verify [엘리베이터 설정 CSV]
```

생략 시 각각 `data/generated`, `data/walk_scenario.csv`, `data/elevator_scenario.csv`, Export 출력 `build/simdata.json`을 사용한다. Export는 앱 CSV 폴더를 인자로 받지 않는다. 모든 상대 경로는 프로젝트 루트 기준이다.

사건 운행은 첫 인자 `--elevator-events`로 선택하며 뒤에 운행·면적 시나리오 위치 인자를 추가합니다. [실행 인자와 상태/출력 계약](../models/ELEVATOR_APP_TIMELINE.md)을 따릅니다. 기본 인자 형식은 유지합니다.

사건 모드의 초 단위 Swing 조회와 CSV 시각은 [초 단위 계약](../models/ELEVATOR_SECONDS_PLAYBACK.md)을 따릅니다. CSV의 time과 파일명은 HH:mm:ss.SSS이며 기본 모드의 HH:mm과20열/행 유형은 유지합니다. Export JSON 프레임은 계속 분 단위입니다.

## 결과 출력

CSV는 `reports/result_{요일}_{HH-mm}.csv`이며 현재 헤더는 다음 **20열**이다.

```csv
day,time,targetType,target,count,capacity,ratio,level,bottleneck,scenario,width_m,density_per_m2,demand_forward_per_min,demand_reverse_per_min,flow_capacity_per_min,queued,oldest_wait_seconds,admitted_delay_seconds,walk_status,source
```

- BUILDING·FLOOR·STAIR는 기존 점유 집계다. 좌석 대비 층 점유율 100% 초과를 잘라내지 않는다.
- WALK 시나리오 행은 밀도·수요·공유 용량·대기·지연·상태·근거를 제공하며 기존 점유율 판정 열은 비운다.
- QUEUE는 보행·승강기를 포함한 층별 이동 하위 대기다. 층 점유와 중복 합산하지 않는다.
- ELEVATOR_SEGMENT_DEMAND는 층 쌍, ELEVATOR_DEMAND는 호기 합계, ELEVATOR_QUEUE는 호기 대기다. 실제 객실 점유율·병목 열은 비운다. 층 쌍과 호기 합계를 함께 더하면 중복이다.

사건 운행 CSV도 같은20열/행 유형을 유지하며 ELEVATOR_DEMAND와 SEGMENT_DEMAND의 count는 실제 모델 탑승, capacity는 등록 정원입니다. source에 호기별 유효 한도 적용을 명시하고 유효 한도/면적 점유는 Export의 cars에 따로 제공합니다.

Export JSON은 지도 배치·간선 인덱스·층과 이동 프레임·보행 분석·호기 사양과 수요·대기를 담는다. 단위·프레임 정의는 각 모델 문서를 따른다. 목업은 이 출력만 표시하며 수요·대기를 별도 계산하지 않는다.

`out/`, `build/`, `reports/`, `sources.txt`, `*.class`는 생성 파일이며 추적하지 않는다. `data/generated` CSV는 실행 입력으로 커밋하되 추출기를 통해서만 변경한다.
