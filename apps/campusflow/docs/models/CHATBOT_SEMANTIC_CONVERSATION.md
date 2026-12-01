# LLM 의미 해석과 Java 조회 변환 계약

2026-12-01 · #141/#142 · 기존 `develop` 기반 PR #142에서 의미 인터페이스를 재구성했다. 이전 구현·QA 과정은 공통 [결함 기록](../../../../docs/quality/DEFECTS.md)에 보존한다. 이 문서는 현행 계약이다.

## 책임과 호출 경로

```text
SwingWorker / QueryConversation.answerSemantic
  → QueryPrompt.validateSemanticInput (전송 전 보호)
  → SemanticPrompt (공개 장소명·맥락·의미 규격)
  → SunmoonChat.complete (단일 user 메시지, 일반 Chat Completions)
  → SemanticConversation (action / 대화 상태)
  → SemanticQueryAdapter (요일·시각 참조 / 등록값 / 내부 조건 구성)
  → QueryJsonParser / QueryValidator (기존 실행 계약 검사)
  → QueryFlow / QueryService / SimulationEngine
  → 기존 ChatAnswer / 수치 카드 / 지도·층 상세 버튼
```

모델은 자연어 의도·장소·지표·시점 참조·범위를 해석한다. 내부 query_type/building_id/targets/use_screen_time/end_time은 작성하지 않는다. Java가 참조 시각·정해진 기본값·하루 범위를 채우고 기존 조회 API로 변환한다. 학생 명부/시간표·DB 입력 버전·실시간 집계 수치를 LLM에 전달하지 않는다. 수치는 기존 엔진이 계산한다. 카드 응답에 두 번째 설명용 모델 호출은 필요하지 않다.

기존 QueryConversation.answer/QueryPrompt.prepare/QueryQuestion은 비교·기존 호출 회귀용이다. 앱의 일반 자연어 경로에서 어휘 허용목록이나 정규식 의도 해석을 다시 적용하지 않는다. 다만 개인정보 전송 전 차단 규칙은 별도로 남는다.

## 의미 응답

모든 응답은 JSON 객체 하나이며 미허용 필드는 거부한다. action은 다음 다섯 가지다.

- execute: 아래 operation의 의미 조건으로 새 조회한다.
- revise: 검증된 이전 조회에 changes의 조건만 적용한다. 장소·요일·시각 등 생략한 값은 Java가 보존한다. 아래 정정 후속 절을 따른다.
- clarify: message(300자 이내)와 선택 continuation(boolean). 기존 pending을 잇는 경우만 true다. 새 확인 질문은 이전 pending과 당시 화면을 교체한다. 조회 사실/수치를 모델이 주장하지 않도록 지시한다.
- explain: topic=occupancy/time/usage/data/elevator. Java의 검증된 설명을 반환하며 조회/직접 화면 이동은 하지 않는다.
- unsupported: 공통 지원 범위를 안내하고 pending을 비운다. 이전 확정 조회는 보존한다.

| operation | 의미와 조건 | Java의 내부 변환 |
| --- | --- | --- |
| count | 건물 인원. place, at | BUILDING_COUNT, targets=floor, metric=count |
| floor | 특정 층. place, floor, at, 선택 metric(기본 count) | FLOOR_SNAPSHOT, targets=floor |
| most_people | 인원이 가장 많은 층/간선. place, at, 선택 subjects | SNAPSHOT_RANK, metric=count |
| highest_occupancy | 점유율이 가장 높은 층/계단. place, at, 선택 subjects | SNAPSHOT_RANK, metric=occupancy_ratio |
| compare | 동일 건물/층 두 시점. place, 선택 floor/metric, points 2개 | COMPARE, comparison_day/time 구성 |
| series | 동일 건물/층 여러 시점. place, 선택 floor/metric, points 2~8개 | 단일 조건 목록 구성 |
| peak | 최대 인원/점유율 시각. place, day, 선택 floor/metric/window | 기존 time_range; 생략 window=whole_day |
| range | 구간 요약. place, day, window, 선택 floor/metric | 기존 time_range |
| selection | 현재 선택 결과. 선택 metric만 | CURRENT_SUMMARY; 대상/시각은 실제 화면 |

place는 등록 이름/별칭 또는 @screen/@previous다. Java의 기존 등록 장소 검증기를 통해 객체로 연결한다. 카탈로그는 모든 등록 장소명과 별칭을 중복 제거한 목록으로 제공하며 ID 객체/중복 설명을 전송하지 않는다. 후보를 일부만 골라 누락시키는 검색 단계는 이번에 도입하지 않았다.

subjects는 순위 기능에만 허용하며 기본 floor, 명시적으로 요구한 경우 stair/walk를 포함한다. 순위의 metric은 기능 의미로 확정하므로 모델이 추가한 metric은 거부한다. floor를 포함한 비순위 조회의 생략 metric은 count이며, 명시 metric은 count/occupancy_ratio 중 하나여야 한다. 점유율 요청/문맥을 이어받으려면 모델이 occupancy_ratio를 명시한다. 내부 조회 파서의 필수 metric 검사는 유지하며 의미 어댑터에서 기본값을 채운다. 건물 전체/보행로는 기존 count 제한을 유지한다. 전교 건물 순위·복수 건물 비교·엘베 전용 조회·추천/원인 진단·문장으로 직접 화면 이동은 추가하지 않았다.

## 시간 참조와 상태

at/points의 한 시점은 다음 중 하나다.

```json
"screen"
```

```json
{"day":"월","clock":"14:00"}
```

```json
{"basis":"screen","offset_days":1,"clock":"reference"}
```

screen/pending/previous 문자열은 요일·시각을 모두 참조한다. 객체의 basis도 이 세 값이며 clock=reference는 그 기준 시각이다. 명시 clock은 HH:mm이다. day와 offset_days는 동시에 쓰지 않는다. 명시 day와 basis를 함께 쓰면 요일은 명시 day, reference clock은 기준 화면에서 확정한다. basis가 없다면 명시 day/clock이 모두 필요하다. 시점을 모르는 경우 Java가 임의로 채우지 않고 형식 보정/확인을 거친다.

오늘/내일/어제/모레/그제는 모델이 화면 기준 offset_days=0/1/-1/2/-2로 표현하고 Java가 월~일의 7일 순서로 확정한다. 정수 offset은 -6~6만 허용한다. 일요일을 토요일 다음 월요일로 건너뛰거나 0명으로 표시하지 않는다. 일요일이면 코드가 전용 미지원 안내를 반환한다. 실제 달력 날짜/주차별 변화는 지원하지 않는다.

day는 명시 요일 또는 {basis, offset_days}다. window는 whole_day 또는 {start,end}다. whole_day는 QueryFlow가 알려주는 실제 엔진 조회 범위로 변환한다. peak는 기존 1분 간격 최대 시점(동률 첫 시점)을 조회한다. 임의 길이의 ‘혼잡 시간대’ 구간을 새로 추정하는 기능은 아니다.

이전조회는 모델 응답 원문이 아니라 실행 검증을 통과한 조건에서 생성한 의미 상태다. 순위 subjects, 구간 범위, 비교/목록 시점을 보존한다. previous의 직접 시간 참조는 첫 시점(구간 시작)이며, 여러 시점 중 무엇인지 모호하면 모델이 확인하도록 지시한다. pending은 확인 원문·질문·당시 화면을 따로 보관한다. 새 완결 요청과 확인 답변 구분은 LLM의 의미 해석이며 코드가 모든 자연어 정정을 증명하는 것은 아니다.

## 오류 경계와 길이

- 질문600자, pending1200자, 모델 응답4000자. JSON은 중복 키·정수 범위·최대8단계 중첩·타입을 검사한다.
- 기본 프롬프트6800자 이내로 제한해 API8000자 한도에 보정 공간을 남긴다. 필수 원 질문/참조를 임의로 잘라 실행하지 않는다.
- 형식/계약 실패는 최대1회만 보정한다. 이전 출력은 최대900자에서 시작해 JSON 이스케이프 후 길이에 맞게 더 축약한다. 원 질문과 맥락은 그대로 유지한다. 보정도 동일한 검증을 거치며 총 모델 호출은 최대2회다.
- 일요일·없는 참조·지원하지 않는 등록값/조건은 형식 오류와 분리한 안내를 반환한다. 통신 실패/취소/전송 전 차단에는 보정 요청을 하지 않는다. 실패 턴은 이전 확정 상태를 변경하지 않는다.
- 네이티브 tool calling/strict JSON/새 SDK는 도입하지 않았다. 학교 API의 지원 여부는 미확인이다. 이번에는 기존 HTTP에서 작은 의미 JSON을 해석하는 방식을 사용한다.

## 입력 보호와 의미 검증의 한계

등록 학생 식별자·개인 조회/연락처·일부 자기소개/인증정보는 로컬에서 검사한다. 기존의 추정 인명 패턴도 이번 구조 변경에서는 유지했다. 정상 한국어의 오탐 가능성과 미등록 이름/우회 민감정보 비전송을 완벽히 보장하지 못하는 한계를 유지한다. 자연어 입력을 외부 모델에 보내기 전에 완벽히 익명화했다고 주장하지 않는다.

전체 조회 조건은 실행 전에 검증한다. 사용자 원문의 단일 등록 장소는 첫 조건의 장소와 대조한다. 정형 HH:mm이 하나이면 요청의 전체 단일/비교 시점과 구간 끝점 중에 포함되는지 검사한다. 모든 비교 시점·지표·부정·정정 의미를 증명하지는 않는다. 형식이 맞는 잘못된 해석은 여전히 실행될 수 있다. 이 한계를 한국어 문장별 정규식 예외로 덮지 않는다.

## 반복 가능한 검증

UTF-8 전체 컴파일·35/35묶음126,346개 검사(의미 경로184개), JFrame 생략 없이 통과했다. Verify4806시점·Vision73테스트/노캠12시나리오·Java CSV 파이프라인도 확인했다. 일반 TestRunner의 SemanticChatTest는 모의 응답으로 계약·날짜·참조·오류·카드·보호 동작을 검사한다. 한국어 의미 정확도와 구분한다. GuiStateTest도 새 의미 응답에서 기존 카드/이동을 확인한다.

고정 실 API 평가는 앱 루트에서 다음처럼 실행한다. 옵션이 없으면 사례 목록만 표시하고 네트워크를 호출하지 않는다.

```powershell
java -cp out campusflow.test.SemanticChatEvaluation
java -cp out campusflow.test.SemanticChatEvaluation --live
```

CSV/기본 평균 엔진·고정 화면의 공개 집계12문장, 최대24호출이다. 조회8건과 확인/설명/미지원4건을 구분하고 장소·요일·시각·종류·지표와 카드 여부를 코드로 채점한다. 모델의 자기평가를 점수로 사용하지 않는다. 실패 응답은 진단용 공개 합성 입력의 출력만 기록하며 프롬프트/비밀값은 출력하지 않는다. 운영 로그에 실제 사용자 원문을 무조건 남기는 기능은 아니다.

의미 분리 초기 평가 과정은 10/12(14호출), 11/12(12호출), 최종11/12(13호출)였다. 최종 조회7/8·안내4/4이며 ‘점유율 말고 사람 수로’ 정정1건에서 유효하지만 틀린 점유율 조회를 반환했다. 이 당시 실패는 아래 정정 경로 후속에서 보완했다. 평가 실패를 통과로 처리하지 않는다. 최종 프롬프트 관측3235~3647자는 보정 포함 고정 묶음 범위다. 이전 짧은 질문7500자 관측과 길이 구조를 비교할 수 있으나 일반 지연/정확도 개선 보증은 아니다. 총36문장/39호출에는 중간 실패가 포함된다. 최종 성공률을 전체 호출 성공률로 확대하지 않는다.

실 LLM은 CSV/평균 엔진이며 DB·사건 엔진 결합 정확도/실측 검증은 아니다. 실제 개인정보를 질문으로 보내거나 .env 비밀값을 직접 열어 검증하지 않았다. 로그·도우미·산출물은 Git 제외 build/semantic에 둔다. 외부 근거/적용 한계는 [공통 출처](../../../../docs/data/SOURCES.md)를 따른다.


## 정정 전용 경로 후속 (2026-12-01)

기존6번의 ‘아니 점유율 말고 사람 수로’에 대해 정정은 전체 조회 재작성 대신 명시한 변경만 적용하도록 했다. 특정 문장/어휘를 검사하는 Java 분기는 추가하지 않았다. 예시 응답은 다음과 같다.

```json
{"action":"revise","changes":{"operation":"most_people"}}
```

changes는 place/floor/at/metric/subjects/points/day/window를 허용한다. 순위 기능끼리의 기준 변경은 operation=most_people|highest_occupancy 또는 의미상 같은 criterion=people|occupancy로 표현할 수 있다. 두 표현이 함께 오면 반드시 일치해야 한다. 단일 시점 count/floor/most_people/highest_occupancy 사이의 전환을 changes.operation으로 허용한다. count에 changes.floor를 추가하면 floor로 전환한다. 장소·요일·시각을 보존하고 새 기능에 맞지 않는 이전 floor/metric/subjects는 해제한다. 순위 지표는 기능이 결정하며 순위에서 특정 층으로 전환하면 이전 순위 지표를 보존한다. changes에 새로 명시한 floor/metric 모순은 숨기지 않고 거부한다. 그 외 조회 종류로 바꾸려면 execute로 새 조회를 구성한다. 순위에 내부 metric을 임의 추가하는 규칙은 여전히 거부한다. 이전 조회가 없으면 추측하지 않고 안내한다.

검증된 이전 의미 상태를 복사해 변경을 적용하고 기존 어댑터/실행 검증을 재사용한다. at/window 객체에서 일부 필드만 바꾸면 다른 필드는 유지한다. at에 basis/offset_days가 명시되면 기준을 지정한 전체 참조로 처리한다. 실패한 정정은 확정 상태를 변경하지 않는다. 기존 pending 보존/초기화 정책은 유지한다.

정정 결과가 등록 별칭·참조를 확정한 뒤 이전과 같으면 실행 전에 거부한다. 최대1회 ‘변경 없음’ 이유로 보정하고, 보정에서도 revise 또는 clarify만 받아 새 execute로 우회하지 못하게 한다. 반복 실패는 카드 없이 안내한다. 이 검사는 revise로 해석된 요청에 적용하며, 모델이 처음부터 새 execute로 오해한 모든 자연어 정정을 증명하지는 않는다. 같은 조건 재조회는 execute를 사용하도록 구분한다.

검증: 전체 UTF-8 컴파일·35/35묶음126,371검사(의미 경로209개), JFrame 생략 없음. 수정 전 표적3문장 재실행은3/3으로 이전 실패가 매번 재현되지는 않았다. revise 중간 계약에서 올바른 changes.operation을 거부해1/3이 된 기록도 보존했다. 순위 기능 사이의 의미상 동일한 변경을 허용하고 모순을 거부하도록 정리한 뒤 표적3/3, 기존 고정12/12(조회8/8·안내4/4,12호출), 추가 장소/시각/역방향 지표 변경5/5(5호출)를 확인했다. 이 단회 결과를 모든 한국어 정확도 보증으로 확대하지 않는다.

고정 평가 옵션은 --live --group rank(기존3단계), --live --group revision(추가5단계)도 지원한다. 기본 --live는 기존12문장을 그대로 평가한다. 각 실행에서 공개 고정 질문의 전체 전달 프롬프트와 모든 LLM 원문을 UTF-8 build/semantic-evaluation/<실행시각>에 보관한다. 실제 앱 사용자 대화를 로깅하는 기능은 추가하지 않았다. .env·인증 헤더·원천 학생 명부는 로그에 포함하지 않는다. 로그는 Git 제외다.

최종 전체 평가 프롬프트3720~3823자, 추가5문장3729~3821자를 관측했다. 전체 보고 디렉터리는20261201-124000-138, 추가 정정은20261201-123959-986, 표적은20261201-123908-044다. 실제 모델 검증은 CSV/평균 엔진이고 DB/사건 모드 결합 검증과 구분한다.


## PR 리뷰 후속: 시각 앵커와 선택 정정 (2026-12-01)

리뷰 기준 a8b875d의 major2건을 정상 의미 JSON의 모의 재현으로 확인하고 수정했다. 구간의 종료 시각·series의 중간 시각·compare의 두 번째 시각을 첫 조건과만 비교하지 않는다. 단일 HH:mm이 전체 요청의 어떤 시점/끝점에도 없으면 거부한다. 자연어 표기의 순서·부정·여러 HH:mm의 전체 대응까지 증명하는 검사는 아니다.

selection의 확정 상태는 읽기용 place/floor/at를 포함하므로 새 selection 입력 규격으로 재파싱하지 않는다. 정정에서는 metric/at만 허용하고, 원래 화면의 등록된 건물·층·간선 객체를 보존한 새 QueryScreenContext로 기존 선택 조회 검증을 다시 수행한다. 시각 부분 정정은 원래 요일/다른 필드를 유지한다. 다른 대상/조회 형태로 바꾸려면 새 execute를 구성한다. 새 selection 요청에 place/floor/at를 넣어 이 경로를 우회할 수는 없다.

수정 전 회귀는13개 실패로 두 경로를 확인했다. 수정 후 의미 경로227개·전체35/35묶음126,389검사, JFrame 생략 없이 통과했다. Verify4,806시점도 통과했다. 기존12/12와 추가정정5/5 실 모델 기록은 a8b875d 실행 결과이며 이번 Java 검증/상태 보존 수정에서 실 API는 재호출하지 않았다. 로그는 Git 제외 build/semantic/review-*.log다. 사용자 GUI는 재시작하지 않았다.


## 층 후속 질문의 지표 생략 후속 (2026-12-01)

800a2b6 develop의 사용자 QA에서 ‘지금 인문관에 사람 몇명있어’ 뒤 ‘공학관 3층은?’이 변환 실패로 끝났다. 화요일14:34 고정 실호출에서 장소/층/시각은 올바르게 반환했지만 metric이 없었고, floor만 기본값 적용 전에 거부하는 분기가 있어 보정 응답도 실패했다. 3층/3 층의 표기 문제가 아니었다.

의미 단계 floor의 metric도 기존 공통 기본값 count를 사용하도록 통일했다. 명시 occupancy_ratio는 유지하고 잘못된 명시 metric/없는 층/누락 층을 기본값으로 감추지 않는다. 자연어 문장 예외나 어휘 필터 변경은 추가하지 않았다. 누락한 의미를 항상 알 수 있다는 뜻이 아니며 점유율을 의도한 경우 모델이 해당 값을 명시해야 한다.

평가기의 Case에 화면 분 시각과 기대 층을 넣어 장소·시점·지표뿐 아니라 실제 등록 층도 채점한다. --live --group floor-followup은 위2문장과 점유율/시각 변경을 포함한4단계다. 수정 전1/2(3호출), 수정 후4/4(5호출)를 확인했으며 후속 점유율 전환의 보정1회를 포함한다. 기본12문장 묶음과 별도다. 모든 호출은 학교 CSV/기본 평균 엔진·공개 집계 질문이고 앱의 사건 모드 숫자를 실측 재현한 것은 아니다.

모의 회귀는 수정 전8실패, 수정 후 의미 경로238개/전체35묶음126,400검사와 Verify4,806시점 검사를 통과했다. 이 결과와 실제 모델의4문장 결과를 구분한다. 원문 프롬프트/응답은 Git 제외 build/semantic-evaluation/20261201-143803-841(이전),20261201-144205-176(이후)에 보관했다. 사용자 앱은 자동 재시작하지 않았다.


## #143 층 순위 후속 보완 (2026-12-01)

건물 전체·특정 층·층 순위 사이의 단일 시점 전환을 revise로 허용한다. 실제 재현은 보건의료관 인원 조회→“어디층이 사람 많음?”이며 독립 질문의 지원 여부와 구분한다. 최종 표적3/3·3호출, 모의 의미260검사/전체126,422검사 통과. 중간2/3 결과와 모델의 대상 재질문/subjects 형식 오류는 공통 결함 기록에 보존했다. 일반 자연어 정확도 보증이 아니다. 엘베 전용 연결 현황은 [별도 조사](../research/CHATBOT_ELEVATOR_GAP.md)를 따른다.
