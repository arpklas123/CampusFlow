# CampusFlow 구현과 데이터의 자료 출처

## #162 트레이 복원과 알림 관리창 열기 분리 (2026-12-10)

구분: 사용자 제보 / 사용자 결정. 제공·확인일: 2026-12-10. 원본: [이슈 #162](https://github.com/arpklas123/CampusFlow/issues/162), 트레이에서 다시 열면 관리창이 함께 열린다는 사용자 제보와 수정 요청. 적용: NotificationController의 트레이 열기 콜백, NotificationGuiTest, 앱 README와 알림 계약. 트레이는 메인 창만 복원하고 알림 관리창은 예측 알림 버튼으로 명시적으로 연다. 감시·등록과 재생 정지는 유지한다. 사용자 이미지는 게시하거나 저장소에 추가하지 않았으며 외부 문헌·데이터·SDK를 새로 참고하지 않았다. 테스트 콜백 검증과 실제 OS 트레이 메뉴 조작은 구분한다.

## 알림창 확인·메인 창 종료 선택의 사용자 결정 (2026-12-09)

구분: 사용자 결정. 제공/확인일: 2026-12-09. 원본: 사용자 대화의 “확인으로 하고 끄면 … 트레이에 숨기기 or 앱 종료 … 선택” 요청. 적용: NotificationDialog 확인 버튼, CampusFlowFrame 닫기 위임, NotificationController와 NotificationCloseDialog. 알림 관리창 닫기와 전체 앱 종료를 구분하며, 트레이 등록 실패·취소 시 기존 창/감시 상태를 유지한다. 엔진/수식/외부 자료 변경은 없다.

## 예측 혼잡 완화 알림의 사용자 요구와 구현 정책 (2026-12-09)

구분: 사용자 요구 / 초기 구현 정책. 제공·확인일: 2026-12-09. 원본: 사용자 대화의 피드백 7번(혼잡도가 보통 이하로 내려갈 때 알림)과 “지금 코드기반은 건들지 말고 붙이는 식” 구현 요청. 적용: notification 패키지, gui.NotificationController/NotificationDialog/NotificationTray, CampusFlowFrame 연결 및 [알림 계약](../../apps/campusflow/docs/models/CONGESTION_NOTIFICATIONS.md). 기존 80% 혼잡 임계값과 시뮬레이션 조회 API를 재사용한다. 등록당 한 번, 초기 보통 이하에서는 대기, 5초 초과 관측 공백 시 재관측, 로컬 설정/동일 경로당 단일 감시 등은 초기 구현 선택이며 사용자 실측값·문헌 검증값이나 사용자가 개별 확정한 정책으로 해석하지 않는다. 새로운 외부 문헌·학교 데이터·SDK를 수집/도입하지 않았다. 실시간 측정이나 OS 알림 수신 보장은 범위 밖이다.

## 피드백6: 색 이외 혼잡도 표시 보완 (2026-12-09)

제공/기준: 사용자가 전달한 상대팀 피드백6과 답변, 2026-12-09의 조사 후 적용·화면 확인 요청. 피드백은 색 외 퍼센트·상태 문구로 혼잡도를 구분하게 하자는 내용이며 외부 발행 문헌/공개 URL은 없다. 확인일2026-12-09. 원본은 대화 본문과 기존 프로젝트 gui/StatsPanel·ChatHistoryPanel의 수치/상태 표시, CongestionAnalyzer의50%/80% 판정이다. 적용: FloorStackPanel의 전체/상세 층·계단 상태 문구, CampusMapPanel의 건물 툴팁, 앱 아키텍처/공통 결함 기록. 원래 모델 판정과 CongestionLevel 설명을 재사용하며 정원 미정은 상태 미정으로 표시한다. 색각 접근성 전체 인증·색 대비/스크린리더/키보드 탐색 전수 검증으로 확대하지 않는다. 새 외부 자료·수치 모델·의존성은 추가하지 않았고8번 승강기 개선·7번 알림은 이번 범위가 아니다. 후속 사용자 이미지/요청에 따라 전체 건물 층 목록의 승강기 영역과 그 높이만 제거했다. 개별 건물 상세 승강기는 유지한다.

## PR #158 다른 질문 최종 검증 근거 (2026-12-08)

제공/기준/확인: 사용자 대화2026-12-08의 다른 질문으로 마지막 검증 요청, 프로젝트 자체 사전 작성24턴·교정 이동4턴과 cf7e43b의 실제 API 응답이다. 원본은 로컬 apps/campusflow/build/llm-final-fresh-20261208 및 llm-final-route-valid-20261208의 cases.json·문항별 기대조건·응답·프롬프트·REPORT.md/summary.json이다. 인문관 등록층은 기존 data/generated/floors.csv의 B02 B1~4층을 확인했다. 검사기의 승강기 카드 종류 오류와 잘못된5층 이동 전제를 교정하고 원 기록을 보존했다. 적용: 공통 DEFECTS와 PR 검증 기록만 갱신하며 제품 코드/프롬프트는 바꾸지 않았다. 유효24턴19건 일치(명확한 오류4·후속 범위 해석 차이1)이며 고정 표본 결과다. 새 외부 자료·모델·SDK·학생/학교 원천 자료 변경은 없다.


## PR #158 비교 시점·화면 참조 보강 근거 (2026-12-08)

제공/기준/확인: 사용자 대화2026-12-08의 두 원인만 수정 후 재검증 결정과 프로젝트 자체 실 API 기록. 원본 apps/campusflow/build/llm-span-final-20261208의 B01~B08 질문·사전 기대조건·모델 응답·REPORT.md다. B01 시점 재배열과 B03 요일-시각 연결 오해석, B07 기준 없는 clock:reference 생성 및 후속 전파를 근거로 삼는다. 적용: SemanticPrompt의 순서/부분 정정 계약, SemanticQueryAdapter의 번호별 필드 정정·화면 축약 정규화, QueryPrompt 정정 앵커 연계, SemanticChatTest·의미 계약·아키텍처·DEFECTS. 같은 고정16턴의 새 실 API 검사는16/16·21호출이며 원본은 build/llm-point-fix-20261208에 보존한다. 새 질문16개 평가가 아니다. 프로젝트 내부 결함/구현 결정이며 외부 문헌·언어별 예외·SDK·원천 데이터 변경은 없다. 모의 계약 검사와 실 API 표본을 구분하며 최초 모델의 순서 해석 정확도 보장으로 확대하지 않는다.


## PR #158 구절/취소 표시 호환 보강 근거 (2026-12-08)

제공/확인: 사용자 대화2026-12-08의 수정 후 새 테스트 요청과 프로젝트의 실 API16문항 기록. 원본은 로컬 apps/campusflow/build/llm-chaos-20261208-run2/REPORT.md, A02/A04/B04/B06의 response/prompt 및 기대 조건이다. 세 건은 의미 선택이 맞는데 메타데이터 위치/구절 범위로 거부됐으며 A02는 지표 의미도 틀린 사례로 분리한다. 적용: SemanticConversation의 discarded 위치 정규화, QueryPrompt의 완전 포함/부분 교차 판정, 자기 정정의 최종 의도 지침, SemanticChatTest 및 의미 계약/DEFECTS. 공백 차이의 원문 구간 대응과 구조화된 층 해제/시각 교체의 중복 대조 제외도 같은 재현 근거로 보강했다. 중간 질문/응답은 build/llm-span-fix-20261208(8/16·23호출), 최종 질문·사전 기대조건·원본 응답은 build/llm-span-final-20261208(8/16·20호출, 기존 실패4건 통과)에 보존하며 실제 API와 모의 계약 검사를 구분한다. 새 비교 순서/요일-시각 연결 및 참조 시각 형식 실패는 남은 결함으로 기록하며 전체 의미 정확도로 확대하지 않는다. 새 외부 문헌·데이터·SDK·언어별 예외 패턴은 도입하지 않았다.


## PR #158 후속: 대화 문맥·원문 제약 보강 (2026-12-08)

제공/확인: 사용자 대화2026-12-08의 초안 해제와 같은 PR 후속 수정 요청, 전날 프로젝트 탐색 질문/실 API 로그다. 근거 원본은 로컬 apps/campusflow/build/llm-adversarial-round2-20261207의 A01/B05/B06/C08 등과 최초 탐색의 확인/날짜 안내 사례이며, 후속 중간 검사는 build/llm-followup-20261208 및 llm-followup-final-20261208에 보존한다. 적용: 의미 계층의 시간/코드 블록 정규화, QueryPrompt 원문 토큰 검증, 최근 질문 상태, 확인/한계 안내, SemanticChatTest 및 계약/DEFECTS. 취소 역할은 모델이 해석하고 서버는 토큰의 실제 위치/등록값/조건 일치를 검증하는 구현 결정이다. 새 외부 자료·데이터·SDK·의존성·수치 모델은 도입하지 않았다. HTTP429로 최종 실 API 전체 검증을 완료하지 못했으며 모의 계약 검사와 구분한다.


## LLM 추가 탐색 검사와 후속 범위 보존 (2026-12-07)

제공/확인: 사용자 요청2026-12-07에 따라 프로젝트에서 작성한 고정32문항 및 새24문항, 기존 학교 CSV·의미 해석 API의 실제 응답이다. 원본은 로컬 apps/campusflow/build/llm-adversarial-20261207 및 llm-adversarial-round2-20261207의 질문/기대 조건·프롬프트·응답·REPORT.md이며 외부 발행 문헌/공개 URL은 없다. 적용: DEFECTS의 미해소 항목 및 현재 변경분 PR의 후속 범위 기록. 첫 실제 조회 실패의 연쇄 영향과 모의 정상 상태 구성 후 실제 후속 호출을 분리한다. 사용자 결정은 현 상태를 먼저 커밋하고 같은 PR에 후속 커밋으로 정리하는 것이며 이번 기록이 추가 운영 코드 해소를 의미하지 않는다. 새 외부 데이터·SDK·의존성은 도입하지 않았다.


## 같은 조건 재요청 허용 결정·재현 (2026-12-07)

제공/확인: 사용자 대화2026-12-07. 사용자는 추가 실 API 테스트 후 확인된 같은 조건 재요청 차단의 원인 설명을 받고 해당 처리를 수정하도록 요청했다. 근거는 로컬 build/llm-adversarial-20261207의32문항 수집 응답 중 C04/C07, C04 새 대화 분리 검사, SemanticQueryAdapter의 동일 문맥 거부와 SemanticConversation의 보정 action 제한이다. 적용: 세 의미 처리 클래스, SemanticChatTest 재확인·반복·오류 보정·전체 층 취소 회귀, 의미 계약/아키텍처/DEFECTS. 새 외부 자료·데이터·의존성·문장별 해석 규칙을 도입하지 않았다. 응답 재생과 수정 후 실제 모델 재검사를 구분하며 일반 한국어 정확도나 이전32문항 전체 해소를 의미하지 않는다.

## LLM 해석 규격·이전 층 오염 재현과 보강 (2026-12-07)

제공: 사용자 대화의 챗봇 화면 12장 및 의미 해석 디버그 로그(확인일2026-12-07). 원문은 로컬 `카카오톡 받은 파일/KakaoTalk_20261206_215912641.png` 등 12장과 대화 첨부 로그이며 외부 발행 자료/공개 URL은 없다. `criterion` 미지원 반복, 본관3층 이후 공학관 전체 층 비교에 floor=@previous를 적용한 실제 로그를 근거로 사용했다. 적용: SemanticPrompt/Conversation/QueryAdapter/Clarification, 의미 JSON의 층 null 해제 정규화(내부 조회 JSON은 계속 거부), SemanticChatTest/CampusViewsTest 및 SemanticChatEvaluation의 reported 그룹, 의미 계약·아키텍처·DEFECTS. 기존 학교 CSV와 엔진으로 재현하며 사용자 결정은 LLM 해석·문맥·검증·보정 범위만 수정하는 것이다. 새 문헌·외부 데이터·SDK는 도입하지 않았다. 고정 응답 모의 검증·실제 API 응답 수집·수집 응답 재생을 구분하며 일반 한국어 정확도나 실측 수치 검증으로 확대하지 않는다.

## 릴리즈 Export 출입층 대응 리뷰 반영 (2026-12-06)

자료/제공: 프로젝트 [#156 릴리즈 리뷰](https://github.com/arpklas123/CampusFlow/pull/156#issuecomment-7458143590), arpklas123 계정, 작성/확인일2026-12-06. 원문 코드 경로 지적과 이번 직접 실행 재현을 구분한다. 기존 원화관2층 입구 설정을 Export가1층으로 고정 조회하던 문제를 실제 명령 실패로 확인했다. 적용: CampusLayout.resolveWalkFloor 공통 모델 조회, Swing 지도/JSON Export, WalkNetworkTest 전체 지도 간선 대응 및 목업 생성 확인. 기존 원화관 운영 설정/거리/수치와 JSON 스키마는 유지한다. 새 외부 데이터·층 대응 추정·의존성은 도입하지 않았다.


## 화면 재생 1배 기준과 저속 옵션 (2026-12-06)

제공: 사용자 대화(2026-12-06), 확인일: 2026-12-06. 사용자는 실제 60배 진행을 앱 1배로 정의하고 저속 옵션을 함께 구현하기로 결정했다. 후속 사용자 지정에 따라 선택지는 0.5×·1×·2×·5×로 확정했다. 실제 진행률은 각각 초당 시뮬레이션30·60·120·300초이며 기본은1×다. 적용: CampusFlowFrame 재생 커서·배속 버튼/툴팁, ElevatorSecondsPlaybackTest, 앱 지침·README·재생 계약·아키텍처. 두 모드에 같은 경과시간 기준을 적용하며 사건 엔진의 운행·수치·원천 자료는 변경하지 않는다. 새 외부 문헌·데이터 조사는 하지 않았다. 빠른 배속에서는 화면이 모든 짧은 운행 단계를 표시한다고 보장하지 않는다.

## #150 승강기 트래커 디자인 (2026-12-05)

사용자 제공 [Gemini 공유 시안](https://share.gemini.google/hS7j3mDdDROC)의 공개 미리보기에서 ‘실시간 캐빈 트래커 & 층별 대기열 통합형’을 확인했다. 확인일은 2026-12-05이며 원본 제작일은 미상이다. FloorStackPanel의 레일과 대기열 배치에 참고했다. 전체 Canvas 원문은 확인되지 않았다. 인원과 위치는 기존 시뮬레이션이며 보간은 조회 위치 사이의 표시 연출이다.

## #149 승강기 초기 위치 가정 (2026-12-05)

제공자는 사용자 대화이며 확인일은 2026-12-05다. 기존 apps/campusflow/data/elevator_scenario.csv의 호기별 정차 범위를 사용해 elevator_event_scenario.csv의 초기층을 각 호기의 최저 정차층으로 설정했다. 본관 237~239는 B1층, 240~242는 1층이다. 실제 초기 대기층을 확인한 자료는 없으며 시뮬레이션 가정이다. 새 외부 자료 조사는 수행하지 않았다.

## 원화관 2층 로비·승강기 연결 (2026-12-02)

제공: 사용자와 상햄의 대화 전달(원문: 이번 작업 대화, 2026-12-02 오후2:57~2:58) 및 ‘입구층이 2층’이라는 사용자 재확인/별도 구현 승인. 확인일2026-12-02. 방문 경험상 주 출입 로비가2층이라는 내용과 ‘1층 승강기가 없을 것’이라는 미확인 전언을 구분한다. 앱 적용은 사용자 결정/운영 시나리오이며 현장 실측·도면 대조·공식 층별 버튼 확인으로 확대하지 않는다.

재사용 원천: 기존 data/elevator_scenario.csv와 docs/research/ELEVATOR_RESEARCH.md의 2026-11-02 국가승강기정보센터 사양 기록(5010-248·5010-249, 등록범위2~7, 15명,1.50m/s). 기존 data/research/elevator_cabin_dimensions_republished_2026-11-29.json의 두 호기별 폭1800×안길이1500mm, 각각2.7㎡ 파생값(재게시 조회 no=5010248·5010249, 2026-11-29 21:34:26·21:34:28; 원본 필드 대조는 기존 기록을 따른다). 이번 작업은 저장된 자료 재사용이며 외부 사이트를 새로 조회하지 않았다. 1인0.21㎡·순간상한80%·층고4m·기존 서비스/선택 가중치·G9 동일 층 그룹·초기2층 위치는 가정이다.

적용: campus_entrances.csv, DataLoader CSV/DB 공통 로딩·지도 선택층·설정 버전, 원화관 두 호기의 승강기/사건/면적 설정과 관련 회귀. 외부 WALK는2층으로 연결하고 거리/용량/DB ID를 보존한다. 원본 DB/생성 CSV/시간표 층은 유지한다. 1층은 계단 접근, 승강기는 등록범위와 앱 등록층의 교집합2~6만 적용한다. 등록7층 생성·1층을2층으로 재명명·등록 정원/속도 변경은 하지 않는다. 기존 ‘원화관 두 대 미확정·비활성’ 기록은 이 사용자 결정 이전 시점이다.

## 층 뷰 건물 표시명 (2026-12-02)

자료: 기존 프로젝트 수기 배치 apps/campusflow/data/campus_places.csv의 name/building 대응 및 사용자의 약칭 대신 공식 건물명을 표시하라는 요청. 제공: 프로젝트 기존 데이터/사용자 대화, 확인일2026-12-02(원자료 기준일은 기존 보행망 출처를 따른다). 적용: FloorStackPanel 전체 목록·상세 제목, CampusFlowFrame의 CampusLayout 전달. 스포츠과학관↔스포 등 기존 대응의 Place.getDisplayName을 재사용하며 새 공식 사이트 조사나 명칭 재검증은 하지 않았다. 건물 식별자·시간표·경로·집계·원천 CSV는 변경하지 않는다. 대응 자료가 없으면 기존 이름을 표시하고 학군단/운동장에 임의로 ‘관’을 붙이지 않는다.



## 지도 범례와 운행 안내 배치 (2026-12-02)

자료/제공: 사용자의 지도 범례 이미지와 접기·펼치기 요청, 주황색 운행 안내를 층 뷰 버튼 옆의 옅은 회색 글씨로 옮기라는 후속 요청. 원본: 대화 첨부 orca-paste-1796190209604-52e51d63-bce0-4990-865c-7971141d4990.png 및 orca-paste-1796190310212-e9190bda-07c4-46ca-9fd7-525c0017d611.png. 기준/확인일2026-12-02. 적용: CampusMapPanel 범례 토글·표시 영역/선택 차단, CampusFlowFrame 운행 안내. 사용자 UI 결정이며 새 외부 자료·의존성·모델 수치는 추가하지 않았다.


## 지도 확대·이동 사용성 개선 (2026-12-02)

자료/제공: 같은 브랜치에서 건물뷰 확대와 그립 등 사용성을 개선해 달라는 사용자 대화 요청, 기준/확인일2026-12-02. 적용: CampusMapPanel 화면 변환·휠/드래그·확대 컨트롤과 GuiStateTest, 앱 아키텍처. 50~400% 범위·4px 드래그 판정·전체 맞춤은 프로젝트 UI 설계 선택이다. 기존 CampusLayout 좌표와 실제 스냅샷을 재사용하며 새 외부 자료·수치 데이터·의존성은 추가하지 않았다.


## 층 상세 UI 배치 개선 (2026-12-02)

자료/제공: 사용자의 층 점유·계단·승강기 배치 참고 이미지와 보기 좋게 개선해 달라는 요청. 원본: 대화 첨부 `orca-paste-1796187001549-420a1492-40c8-4afe-a9d9-313c996ff114.png`, 기준/확인일2026-12-02. 적용: Java FloorStackPanel 집중 보기와 CampusFlowFrame 스크롤, 앱 아키텍처/GUI 검사. 이미지의 수치·호기 수는 프로젝트 데이터로 사용하지 않는다. 앱의 기존 Theme와 등록 Floor/Link/Elevator·동일 SimulationSnapshot/차량 좌표를 재사용하는 표시 설계다. 새 외부 데이터·문헌·의존성·연산 정책은 도입하지 않았다.


## #145 후속 시각 확인 리뷰 반영 (2026-12-01)

자료: [후속 확인에서 확정 조건을 보존하라는 리뷰](https://github.com/arpklas123/CampusFlow/pull/145#discussion_r4754417186). 제공: 프로젝트 리뷰 계정 arpklas123-git, 작성/확인일2026-12-01. 원문 코드 추적과 기존 코드 대비 재현 검사를 구분한다. 적용: SemanticConversation/QueryAdapter/Prompt의 이전 경로·변경 요일 draft 보존, RouteComparisonTest와 현행 대화/시간 조회 계약. 새 질문 격리와 후속 정정 보존은 프로젝트 실행 계약이며 외부 행동 자료·현장/일반 한국어 정확도 검증으로 해석하지 않는다. 새 의존성이나 원천 수치는 추가하지 않았다.


## 챗봇 이동 시간 비교 연결 (2026-12-01)

추가 사용자 피드백: 2026-12-01 대화 첨부 `orca-paste-1796128257122-cfdf880f-fbcd-4062-a1c9-cbae25a7f099.png`, `orca-paste-1796128418030-6cf36a5e-e990-4fab-9ac9-ef0e93cbb7ac.png`(원본 대화). 카드 설명 축소와 질문한 항목만 답하기, 문장 하드코딩 금지 지시를 반영한다. 적용은 answer 의미 필드/표시 범위와 모호한 시각 확인이며 새 외부 자료나 계산 수식은 도입하지 않는다.

사용자 범위 정정: 보행속도 직접 지정·정정과 공통 JSON/시점 재보정/LLM 생성 옵션 확장을 철회했다. 승인한 문맥 수정과 같은 건물 시간·도착 기한 비교만 유지한다.

사용자 제공 스크린샷 `orca-paste-1796111112114-b01327ac-adc5-46ab-9591-260d2825e53e.png`(원본 대화, 저장소 복제 없음)과 동일 건물 승강기/계단 비교 지원 요청, 기존 백엔드 재활용 지시 및 프로젝트 파생 구현/평가. 제공자: 사용자/프로젝트 코드. 기준·확인일2026-12-01. 원본/적용: RouteFinder/Link, GroupElevatorSimulation.Session.estimate/SingleCarSimulation, RouteComparisonRequest/Result/Service, SemanticQueryAdapter/Prompt/Conversation, CHATBOT_ROUTE_COMPARISON.md와 테스트/평가.

새 문헌·외부 모델·수치·의존성은 도입하지 않았다. 보행 기본1.3m/s는 기존 RouteFinder 프로젝트 기준이며 개인 실측값이 아니다. 계단 등가 거리·호기 사양/그룹/면적·서비스 시간과 끝층 근사는 기존 관련 출처/명시적 시나리오를 그대로 사용한다. 시간 기준 비교·같은 건물 직통 범위·출발 누락 확인은 프로젝트 설계 선택이며 개인 피로/현장 우위·도착 보장을 검증하지 않는다. 단회 모델 표본과 엔진 회귀/실측을 구분하고 중간 실패/최종 결과는 DEFECTS에 기록한다.


## 미지원 비교 확인 문구·동의 후속 QA (2026-12-01)

사용자 제공 대화 첨부 `orca-paste-1796111112114-b01327ac-adc5-46ab-9591-260d2825e53e.png`(대화 원본, 레포 복제 없음) 및 이후 실제 이동수단 비교 지원 요청. 기준/확인일2026-12-01. 원본 질문은 내일9:30까지 인문관1층→4층에서 승강기/계단 중 나은 수단을 묻고 ‘ㅇㅇ 비교좀’으로 동의한 것이다. 적용: SemanticClarification·SemanticConversation/Prompt, SemanticChatTest, 현행 계약/공통 결함 기록. 자유 확인 문구 대신 지원 operation+누락 조건을 검증해 앱 문구를 사용하는 것은 프로젝트 설계 선택이다. 새 문헌/외부 의존성은 추가하지 않았다. 실제 ETA/수단 비교는 별도 후속 구현이며 이 확인 계약 변경을 추천 기능 완성으로 보지 않는다.

## 챗봇 전체 요약·전체 순위·호기 현황 연결 (2026-12-01)

같은 날 사용자 추가 결정: 챗봇 답변은 ‘승강기’로 표기하고 입력의 엘베/엘리베이터/엘레베이터는 동의 표현으로 유지한다. QueryService/SemanticConversation의 표시 문구와 SemanticPrompt의 확인 메시지 지침에 적용한다.

사용자의 미연결 조회 확인 후 ‘엘베 현황·학교 전체 요약·전체 범위 순위’ 우선 구현 결정과 프로젝트 파생 코드/평가. 기준/확인일2026-12-01. 원본: 대화의 작업 승인과 기존 QueryService/SimulationSnapshot/Occupancy/ElevatorCarSnapshot/StatsPanel, apps/campusflow/docs/research/CHATBOT_ELEVATOR_GAP.md(#143 조사 당시). 적용: CampusReadRequest/Result·QueryService/Flow·SemanticQueryAdapter/Prompt/Conversation·QueryPrompt·ChatHistoryPanel, CampusViewsTest/Evaluation, 현행 계약과 아키텍처/결함 기록.

새 외부 문헌·SDK·모델·원천 수치·DB 스키마를 도입하지 않는다. 학교 호기 ID/사양/면적/시나리오 출처는 기존 엘베 자료 항목을 재사용하며 현황 질의 연결을 실측 검증으로 확대하지 않는다. 전체 집계/전체 범위·순위 지표·ID 식별/없는 상태 정책은 프로젝트 구현 선택이다. 새 실모델9문장9/9(9호출)은 CSV/평균 모드 단회 평가이며 사건 호기 값은 별도 합성 사건 스냅샷 검사다. 실패/보완 및 최종 검증 수는 DEFECTS에 구분한다.


## 장소 질문의 개인 조회 오탐 QA (2026-12-01)

사용자 제공 대화 첨부 `orca-paste-1796106712501-4beea3b6-b0f3-49b6-86b9-135549c7238d.png`(대화 원본, 레포 복제 없음), 같은 차단 경로의 다른 오탐 조사·수정 요청 및 프로젝트 파생 검사. 확인일2026-12-01. 적용: QueryPrompt의 이름 후보/공개 위치 표현 구분, SemanticPrompt의 순위 범위 유지/기본 범위, SemanticChatTest/Evaluation, 현행 대화 계약 및 DEFECTS.

외부 언어 모델·문헌·사전을 새로 도입하지 않았다.42개 표본의30개 오탐과 추가18개 공개 변형, 개인/식별정보 혼합18개를 구분해 검사한다. 입력 차단 통과를 실제 의미 해석 성공으로 세지 않는다. 실제 호출의 중간2/3 범위 오류·불필요한 확인과 최종 결과는 DEFECTS에 기록한다. 입력 보호는 휴리스틱이며 일반 한국어 전체의 오탐·미탐 부재를 보증하지 않는다.

## 구어체 건물 순위·답변 대상 문맥 QA (2026-12-01)

사용자 제공 대화 첨부 `orca-paste-1796105656511-cb32bc8c-18b5-4d94-855e-db69f82a4d66.png`(원본은 대화, 저장소 복제 없음) 및 자연스러운 문맥 처리 요청, 프로젝트 파생 구현/평가. 확인일2026-12-01. 적용: SemanticPrompt/Conversation/QueryAdapter, QueryRequest/Validator/Service/Flow, SemanticChatTest/Evaluation, 현행 대화 계약과 공통 DEFECTS.

등록 강의동 전체의 재실/점유율 순위와 단일 1위 건물의 후속 참조는 프로젝트 정책이다. 이동 중 인원·야외/생활관 실인원을 포함한 전교 실측 혼잡도와 구분한다. 실제 모델 표적5/5(5호출), 기존 평가의 지원 계약 갱신 후12/12(12호출)와 중간2/5 실패를 기록했다. 자료/논문/외부 모델을 새로 조사한 작업이 아니며 새 의존성·엘베 연결 구현은 없다. 세부 경계/로그와 최종 검사 수는 DEFECTS를 따른다.

## 층 순위 후속 전환 QA·엘베 챗봇 연결 조사 (2026-12-01)

사용자 제공 스크린샷 `orca-paste-1796104692182-5b511966-3d4b-451a-86c5-c86cbd9c32d0.png`(대화 첨부 원본, 레포 복제 없음), 사용자의 후속 조회 허용 결정, 프로젝트 코드/파생 재현. 확인일2026-12-01. 적용: SemanticQueryAdapter의 건물 전체/특정 층/순위 사이 단일 시점 전환, SemanticPrompt/현행 대화 계약, SemanticChatTest/SemanticChatEvaluation, 공통 결함 기록. 원본은 “어디층이 사람 많음?” 후속의 변환 실패다. 외부 문헌·SDK·데이터 추가는 없다.

파생 검증: 단일 시점 전환 모의 포함 전체35/35·126,422검사, 기존 층 후속4/4·4호출, 최종 순위 후속/독립 질문3/3·3호출. 중간 형식/참조 오류와 단회 평가 한계는 DEFECTS에 보존한다.

엘베 연결 조사는 `apps/campusflow/docs/research/CHATBOT_ELEVATOR_GAP.md`의 코드 경로에 근거한다. 엔진/GUI 호기 스냅샷과 챗봇 전용 조회 미연결을 구분하고 내부 운행 생성 ETA를 임의 시각의 공개 조회 API로 확대 해석하지 않는다. 정적 코드 조사이며 이번 작업에서 엘베 연결 구현·DB 대응 검증은 하지 않았다.

## 층 후속 질문 지표 생략 QA (2026-12-01)

사용자 제공 대화 첨부 스크린샷2건 및 프로젝트 파생 재현. 확인일2026-12-01. 원본은 대화의 orca-paste-1796103347557-260ca2c2-16c5-4b2b-a46f-9295f5a71c45.png / orca-paste-1796103402896-c03506b4-36d0-4256-aa91-ab9130e961aa.png이며 레포에 복제하지 않았다. 적용: SemanticQueryAdapter/SemanticPrompt의 의미 지표 기본값, SemanticChatTest/SemanticChatEvaluation의 후속·화면 시각·기대 층 검증, 현행 계약과 결함 기록.

floor만 거부하던 생략 metric에 기존 공통 count 기본값을 적용하는 프로젝트 정책이다. 명시 점유율/잘못된 지표 검증은 유지한다. 수정 전 실제1/2·모의8실패와 수정 후 실제4/4(5호출·보정1회)/의미238검사/전체126,400검사를 구분한다. 실제 호출은 CSV/평균 엔진이며 사건 모드 숫자·실측·한국어 일반 정확도의 검증이 아니다. 새 외부 문헌·모델·의존성을 추가하지 않았다.

## #142 리뷰 후속 구현 근거 (2026-12-01)

프로젝트 코드리뷰/파생 검증. arpklas123-git의 PR #142 a8b875d 기준 major2건을 원문 확인했다: https://github.com/arpklas123/CampusFlow/pull/142#discussion_r4749125913 · https://github.com/arpklas123/CampusFlow/pull/142#discussion_r4749125916 . 리뷰 작성·확인일2026-12-01. 적용: QueryPrompt의 요청 전체 시각 대조, SemanticConversation 호출부, SemanticQueryAdapter의 원 선택 객체/시각 정정, SemanticChatTest와 현행 계약/결함 기록.

정상 모의 JSON 회귀의 수정 전13실패와 수정 후 의미 경로227개/전체126,389검사·Verify4806 통과를 구분한다. 새 외부 문헌/의존성을 도입하지 않았고 실 LLM/DB를 재호출하지 않았다. 기존 a8b875d의 실 모델12/12·추가5/5가 새 head의 한국어 정확도를 보증한다는 뜻은 아니다. 상세 재현·해소와 보관 로그는 공통 결함 기록을 따른다.

## #142 지표 정정 후속 적용 (2026-12-01)

프로젝트 파생/사용자 QA: 고정 평가6번의 지표 정정 실패를 계기로 revise/changes 의미 명령과 Java의 조건 병합·무변경 거부·보정 경계를 구현했다. 특정 문장/단어 예외는 추가하지 않았다. 기존 NLP-SEM-04의 참조/수정 개념과 Rasa/OpenAI의 이해/실행 분리 참고 범위는 유지하며 논문 알고리즘/제품 SDK를 도입한 것은 아니다. 순위 두 기능 사이의 operation 또는 criterion 표현·1회 보정·그룹 평가/로그 정책은 프로젝트 구현 선택이다.

적용: SemanticConversation/SemanticQueryAdapter/SemanticPrompt, SemanticChatTest/SemanticChatEvaluation, 현행 대화 계약. 확인일2026-12-01. 수정 전3/3·중간1/3·계약 정리 후 표적3/3, 기존12/12·추가정정5/5를 구분한다. 최종 전체 프롬프트3720~3823자 관측과 모의209검사/전체126,371검사는 범용 한국어 정확도·DB/사건 모드 결합 검증이 아니다. 상세는 공통 결함 기록과 Git 제외 고정 평가 프롬프트/원문 응답을 따른다. 새 외부 자료·의존성·실제 개인정보 전송 없음.

## #142 의미 인터페이스 분리 적용 기록 (2026-12-01)

프로젝트 파생/사용자 결정. 현재/제안 비교 HTML 검토 후 기존 PR #142에서 의미 해석과 내부 조회 구성의 분리를 구현했다. 적용 코드: SemanticPrompt·SemanticQueryAdapter·SemanticConversation·QueryPrompt·QueryJsonParser, 검사/평가: SemanticChatTest·SemanticChatEvaluation·GuiStateTest, 현행 계약: apps/campusflow/docs/models/CHATBOT_SEMANTIC_CONVERSATION.md. 자료 확인일2026-12-01.

아래 OpenAI Function calling의 ‘이미 아는 인자는 코드에서 채우기’와 Rasa CALM의 이해/실행 분리 개념을 역할 설계에 참고했다. API/SDK·CALM 모델·서버 제약 디코딩은 도입하지 않았으며 일반 Chat Completions의 의미 JSON/Java 변환이다. offset -6~6·질문600/pending1200/기본프롬프트6800/API8000/응답4000자·중첩8·보정1회·12문장/24호출 평가는 프로젝트 구현 선택이고 문헌 권장 수치를 적용한 것이 아니다.

고정 실 API 평가는10/12→11/12→최종11/12이며 ‘점유율 말고 사람 수로’ 정정 오류1건이 남는다. 최종 프롬프트3235~3647자 관측은 범용 한국어 정확도나 지연 보증이 아니다. 모의 계약 회귀·CSV/평균 엔진 실 모델 평가·Vision/파이프라인 검증을 구분하며 상세는 공통 결함 기록을 따른다. 새 외부 의존성/DB 접근/실제 개인정보 전송 없음. 이전 상태 기록은 당시 시점이며 이 절은 이번 적용 상태를 갱신한다.

## 제안 구조의 제품 선례 재확인 (2026-12-01)

사용자 질문에 따라 의미 해석과 실행 분리의 제품 선례를 원문으로 재확인했다. 현재 코드와 제안 모두 LLM→Java 실행이라는 큰 틀은 같으며, 제안은 의미 인터페이스·참조 확정·실패 분류를 더 분리하는 프로젝트 설계안이다. 아래 제품과 동일한 구현/모델 성능을 구현했거나 도입하기로 결정한 것은 아니다.

| 자료명 | 제공 기관·발행 정보 | 원문·확인일 | 적용 범위·한계 |
| --- | --- | --- | --- |
| Introduction to CALM / Dialogue Understanding | Rasa 공식 Learning Center; 문서 발행일 미표기 | https://learning.rasa.com/rasa-pro/introduction-to-calm/ · https://learning.rasa.com/rasa-pro/dialogue-understanding/ · 2026-12-01 본문 확인 | NLP-SEM-08의 추가 공식 근거. LLM이 대화 맥락을 명령/슬롯으로 표현하고 정해진 flows/업무 API가 실행하는 제품 설계 선례다. 우리 peak_time/day reference/whole_day 규격은 이 제품의 규격을 그대로 복사한 것이 아니다. |
| command-generator-llama-3.1-8b-instruct Model Card | Rasa 공식 모델 배포 계정; 모델 카드 발행일 미확인 | https://huggingface.co/rasa/command-generator-llama-3.1-8b-instruct/blob/main/README.md · 2026-12-01 설명/한계/평가 지표 확인 | 대화→명령(예: StartFlow/SetSlot) 모델이 실제 배포된 구체적 선례. 문서상 영어에서만 시험, 다른 언어 미시험·결과표 미기재라 한국어 성능·정량 개선 근거로 쓰지 않는다. 모델 다운로드/실행/의존성 추가 없음. |
| Generative versus deterministic | Google Cloud Dialogflow CX 공식 문서; 발행일 미표기, 확인본 기준2026-12-01 | https://docs.cloud.google.com/dialogflow/cx/docs/generative-deterministic · 2026-12-01 본문 확인 | 언어 이해와 응답/대화 흐름의 생성형·결정형 제어를 조합하는 제품 설계 비교. 모든 의도 이해가 LLM이거나 우리 의미 변환 단계와 동일하다고 확대하지 않는다. AWS 콘솔 Q 내부 구현의 근거도 아니다. |

OpenAI function calling의 앱 실행/이미 아는 인자는 코드로 채우기 권고는 아래 일반 설계 비교 절을 따른다. 이번 적용은 사용자 설명과 비교 HTML의 해석 근거이며 운영 코드에 변경 없음.

## 앱 기능 보조 챗봇의 일반 설계 비교 (2026-12-01)

설명/설계 검토용 조사이며 이번 작업에서 운영 코드에 적용하지 않았다. 아래 자료는 우리 학교 API의 기능 지원·한국어 의미 정확도·현재 수치의 검증 자료가 아니다.

| 자료명 | 제공 기관·발행 정보 | 원문·확인일 | 적용 범위·한계 |
| --- | --- | --- | --- |
| Function calling | OpenAI 공식 API 문서; 발행일 미표기, 확인본 기준2026-12-01 | https://developers.openai.com/api/docs/guides/function-calling · 2026-12-01 원문 tool calling 흐름/Best practices/Strict mode 확인 | 모델의 도구·인자 선택과 앱 실행 분리, 이미 아는 인자는 코드에서 채우기, 간결한 도구 인터페이스를 사용자 설명/후속 설계 비교에 참고. strict는 구조 준수이며 의미 정답 보증이 아니다. 학교 서버의 tool calling/strict 지원은 미확인. OpenAI SDK/서비스 신규 도입은 결정하지 않았다. |
| Building effective agents | Anthropic Engineering; 2024-12-19 | https://www.anthropic.com/research/building-effective-agents · 2026-12-01 원문 workflow/agent 구분·단순 구성 권고 확인 | 제한된 앱 조회는 명시적 workflow부터 시작한다는 설계 비교에 참고. 글 자체가 이후 도구 환경 변화 주석을 포함하며 최신 플랫폼 도입 근거로 확대하지 않는다. 우리 구조 추천은 프로젝트 판단이며 업계 보급률 조사 결과가 아니다. |

## #142 상대 요일 QA 적용 (2026-12-01)

프로젝트 파생/사용자 QA 자료. 로컬 스크린샷의 ‘내일 이시간쯤’ 재질문을 재현했다. 월~일 7일 순서의 ±2일 상대 요일과 참조 화면 시각을 제공하는 것은 프로젝트 주간 시간표 조회 정책이며 실제 달력/실측 예측 자료가 아니다. 적용: SemanticConversation·SemanticChatTest·대화 계약. 35/35묶음126,247검사와 Verify를 확인했으며 최종 평균 엔진/학교 CSV 실호출4문장 중3건 카드 실행·일요일1건 실행 차단(일반 안내)을 확인했다. 중간 오류/취소 사례와 모의 검사를 구분하며 상세는 공통 결함 기록을 따른다. 외부 자료/의존성 추가 없음, 기존 NLP-SEM 문헌의 적용 상태는 유지한다.

## #142 사용자 QA 후속 구현 (2026-12-01)

프로젝트 파생/사용자 QA 자료. ‘붐비는데’를 인명으로 오탐하는 경로를 재현해 서술절/등록 장소 검사를 보완했다. 오늘을 화면의 시뮬레이션 요일로 해석하고 엔진 시간 범위를 기존 time_range의 전체 요일 최대 시점 조회에 사용하는 것은 이번 프로젝트의 표시/조회 정책이다. 문헌 수치나 실제 달력 의미 검증이 아니다. 형식/실행 검증 실패 시1회 보완도 프로젝트 구현 선택이며 네이티브 제약 디코딩이 아니다. 기존 NLP-SEM 자료의 근거 상태는 유지한다.

35/35묶음126,237개 검사와 학교 CSV/평균 엔진의 합성 집계 문장 최종2개 실호출을 확인했다. 전후5회에는 실패도 포함되며 실제 개인정보·DB 실접속·범용 한국어 정확도 검증이 아니다. 상세는 공통 품질 기록과 대화 계약을 따른다. 새 외부 자료/의존성은 추가하지 않았다.


## #141 사용자 스크린샷 문장 재현 추가 (2026-11-30)

사용자 제공 로컬 스크린샷2건의 일반 집계 문장을 학교 CSV/기본 평균 엔진·월17:06 고정 조건에서 재생했다. 학교 LLM4회에서 부적합 비교 필드/점유율 지표 오해석을 확인하고, 지시 보완 후4회에서 인원순 해석 등을 재확인했다. 앞선13사례와 별도이며 사건 모드 수치·모든 문장 정확도·전교 건물 순위/상대 날짜 기능 검증이 아니다. 새 외부 문헌은 추가하지 않았고 상세는 공통 품질 이력의 스크린샷 QA 절을 따른다.

## #141 LLM 중심 대화 경로 구현 (2026-11-30)

아래 초기 조사/간극 분석은 당시 상태다. #140 머지 `2851f6e` 위에서 [구현 계약](../../apps/campusflow/docs/models/CHATBOT_SEMANTIC_CONVERSATION.md)의 자유 문장→LLM action/조건→Java 실행 검증→기존 카드 경로를 구현했다. NLP-SEM-01~06은 의도/슬롯·맥락·평가 개념 참고, NLP-SEM-07의 서버 구조화 출력은 미사용/지원 미확인, NLP-SEM-08~12는 역할 분담/제품 사용감 참고다. 원 논문의 학습기·디코딩 알고리즘이나 AWS 내부 구현을 재현한 것은 아니다. 사용자 결정은 카드/이동 유지와 LLM 중심 해석이며,600/8000/4000자·단일 모델 호출·설명 topic·좁은 장소/HH:mm 검사 등은 프로젝트 구현 선택이다.

학교 CSV/기본 평균 엔진·합성 집계 질문6개로 학교 LLM 실호출을 확인했다. 단회2.1~7.2초는 관측이며 일반 한국어 정확도/성능 보증이 아니다. 신규 모의 경계 검사60개와 실호출/GUI 검증을 구분한다. 입력의 일반 어휘 관문을 대체했지만 임의 미등록 이름/민감정보의 완전 비전송을 보장하지 않음을 계약에 명시했다. 대표 개인 조회 차단은 기존 로컬 식별/패턴 검사로 유지한다. 실제 개인정보를 전송하거나 DB 접속을 검증하지 않았으며 비밀값을 직접 열어 검증하지 않았다. 로그는 Git 제외 `apps/campusflow/build/semantic/`다.


추가13회 실호출의 성공/실패 구분과 약1.9~11.5초 관측은 구현 계약의 추가 기록을 따른다. 초기6사례 성공을 전체 모델 정확도로 확대하지 않는다.

## 챗봇 목표 대비 현황의 프로젝트 경로 검증 (2026-11-30)

프로젝트 파생 확인. 기준 `origin/develop=f6aa44e`와 미병합 PR #140(`ab5853e`)을 읽고 [자연어 조사 문서의 간극 분석](../../apps/campusflow/docs/research/CHATBOT_SEMANTIC_PARSING_REFERENCES.md#8-현재-구현과-합의한-목표의-간극-2026-11-30)을 추가했다. 현재 카드/지도 이동을 유지하고 LLM 중심의 자연어 해석으로 바꾸려는 사용자 결정과 대비한 분석이다. 임시 ChatGapProbe의 원본/로그는 Git 제외 실행 worktree `develop-db-preview/apps/campusflow/build/research/`에 둔다. 학교 CSV/기본 평균 엔진과 모의 Interpreter로10입력의 직접 처리/거절/모델 진입을 확인했다. 실제 학교 LLM/DB 응답·한국어 정확도·전체 회귀 통과를 검증한 결과가 아니며 새 외부 자료/계수를 채택하지 않았다. 운영 코드는 수정하지 않았다.

## AWS 웹 콘솔 Amazon Q 사례 확인 (2026-11-30)

사용자가 의도한 제품 레퍼런스는 IDE 코딩 도구가 아니라 AWS Management Console의 Amazon Q Developer 대화 경험이다. 공식 공개 설명을 확인한 조사 기록이며 내부 구현을 역추정하거나 학교 API의 같은 기능 지원을 확인한 것은 아니다. 아래는 초기7건/추가공식2건과 별도 공식3건이다. IDE용 자료는 이 적용 판단의 기준으로 채택하지 않았다.

| ID·자료명 | 제공 기관·기준일 | 원문·확인 범위·확인일 | 적용 후보와 한계 |
|---|---|---|---|
| NLP-SEM-10 · Introducing agentic capabilities for Amazon Q Developer Chat in the AWS Management Console and chat applications | AWS, 2025-06-02 공개 공지 | [원문](https://aws.amazon.com/about-aws/whats-new/2025/06/agentic-capabilities-amazon-q-developer-chat-aws-management-console-chat-applications/); 다단계 추론·복수 정보원·도구/API 선택 설명 확인2026-11-30 | 문장 한 번을 단일 조건으로 바꾸는 방식보다 필요한 조회를 선택/조합하는 읽기 전용 캠퍼스 도우미의 제품 참고. 실제 서비스의 비공개 모델/프롬프트/도구 루프 구현을 확인한 것은 아니다. |
| NLP-SEM-11 · New and improved Amazon Q Developer experience in the AWS Management Console and chat applications | Brendan Jenkins / AWS DevOps & Developer Productivity Blog, 2025-05-30 게시 | [원문](https://aws.amazon.com/blogs/devops/new-and-improved-amazon-q-developer-experience-in-the-aws-management-console/); 리소스 관계/설정/여러 정보원 분석·문제 해결 소개 확인2026-11-30 | 시스템 문서 설명과 현재 리소스 조회/분석을 같은 대화에서 다루는 경험을 참고. 캠퍼스의 모델 설명·상태 조회·결과 비교로 대응하는 것은 프로젝트 제안이며 원인 추정의 검증 근거가 아니다. |
| NLP-SEM-12 · Amazon Q Developer in console is now the AWS assistant | AWS, 2026-11-05 공개 공지 | [원문](https://aws.amazon.com/about-aws/whats-new/2026/11/q-developer-renamed-aws-assistant/); 콘솔/모바일 제품 이름 변경 공지 확인2026-11-30 | 사용자가 지칭한 콘솔 제품과 현재 명칭 대응에만 참고. SDK/서비스 도입이나 IDE 제품 지원 상태와 혼동하지 않는다. |

적용 검토는 [자연어 의미 해석 조사](../../apps/campusflow/docs/research/CHATBOT_SEMANTIC_PARSING_REFERENCES.md)의 AWS 콘솔 사례 절에 기록한다. 기존 #141을 다단계 실행기 구현으로 확정 확대하지 않았으며 도구 범위/비용은 별도 설계 판단이다.

## 서비스형 챗봇의 LLM·실행 분리 사례 추가 확인 (2026-11-30)

초기 자연어 의미 해석 조사7건에 이은 공식 문서2건의 별도 확인이다. 상태는 조사/설계 참고·미구현이며 시장 점유율이나 업계 전체의 빈도를 입증하는 자료는 아니다.

| ID·자료명 | 제공 기관·기준 | 원문·확인 범위·확인일 | 적용 후보와 한계 |
|---|---|---|---|
| NLP-SEM-08 · Designing the Logic Behind Conversations | Rasa 공식 문서; 발행일 미표기, 확인본2026-11-30 | [원문](https://rasa.com/docs/learn/concepts/dialogue-management); How dialogue management works/Anatomy of a flow 확인, 2026-11-30 | CALM은 LLM이 대화 의도를 내부 명령으로 표현하고 대화 관리기가 정해진 업무 흐름/백엔드를 실행한다. LLM 이해와 실행 로직을 분리하는 실제 제품 설계 사례로 참고한다. Rasa 도입·모든 문장 경로 하드코딩·우리 정확도 검증을 뜻하지 않는다. |
| NLP-SEM-09 · Tool use with Claude | Anthropic 공식 문서; 발행일 미표기, 확인본2026-11-30 | [원문](https://platform.claude.com/docs/en/agents-and-tools/tool-use/overview); client tool의 schema/tool_use/tool_result 왕복 예제 확인, 2026-11-30 | 모델이 도구/매개변수를 선택하고 앱이 실행 결과를 돌려주어 답변하는 패턴의 사례다. 우리 JSON 조회 조건은 역할 분담이 유사하나 네이티브 tool calling과 동일한 구현은 아니다. 학교 API의 tool calling 지원이나 Claude 도입은 확인/결정하지 않았다. |

적용 문서는 [자연어 의미 해석 참고 조사](../../apps/campusflow/docs/research/CHATBOT_SEMANTIC_PARSING_REFERENCES.md)의 사례 비교 절이다. 자유 대화·문서 검색·서비스 도구 실행을 구분하는 설명에만 사용하고 운영 코드는 바꾸지 않았다.

## 챗봇 자연어 의미 해석 전환 참고 조사 (2026-11-30)

**상태: 조사 완료·설계 후보, 운영 코드 미적용.** 사용자는 허용 어휘 중심의 질문 수용에서 자연어 의미 해석으로 전환할 근거 조사와 이슈화를 요청했다. 코드 기준은 `develop=f6aa44e`다. 조사/개선 이슈는 [#141](https://github.com/arpklas123/CampusFlow/issues/141)이다. 상세 검토는 [자연어 의미 해석 참고 조사](../../apps/campusflow/docs/research/CHATBOT_SEMANTIC_PARSING_REFERENCES.md)를 따른다. 아래 7건은 논문6편/공식 문서1건이며, 서지정보와 원문의 해당 절을 구분해 확인했다. 기존 구현의 근거 상태를 소급 변경하거나 우리 한국어/학교 API 정확도를 검증한 자료로 취급하지 않는다.

| ID·자료명 | 저자/제공 기관·연도/기준 | 원문·확인 범위·확인일 | 적용 후보와 한계 |
|---|---|---|---|
| NLP-SEM-01 · Semantic Parsing for Task Oriented Dialog using Hierarchical Representations | Sonal Gupta, Rushin Shah, Mrinal Mohit, Anuj Kumar, Mike Lewis; EMNLP2018, ACL | [서지](https://aclanthology.org/D18-1300/) / [PDF](https://aclanthology.org/D18-1300.pdf); 서지·초록·§2 표현/실행 구조 확인, 2026-11-30 | 문헌 참고. 질문을 의도와 슬롯으로 구성하는 개념을 QueryCondition 후보 설계에 참고한다. 원 논문의 계층 트리/학습기/영어 데이터는 도입하지 않았으며 우리 JSON 설계나 한국어 정확도의 직접 검증이 아니다. |
| NLP-SEM-02 · Constrained Language Models Yield Few-Shot Semantic Parsers | Richard Shin 외9명; EMNLP2021, ACL | [서지](https://aclanthology.org/2021.emnlp-main.608/) / [PDF](https://aclanthology.org/2021.emnlp-main.608.pdf); 서지·초록·§2–3 방법/제약 디코딩·논의 해당 부분 확인, 2026-11-30 | 문헌 참고. 자연 발화를 제한된 의미 표현으로 변환하는 few-shot 접근의 근거다. 원 방법은 영어형 canonical utterance와 제약 디코딩을 사용한다. 학교 API에 프롬프트와 JSON 파서만 붙여 같은 방법/성능을 구현했다고 주장하지 않는다. |
| NLP-SEM-03 · Grammar-Constrained Decoding for Structured NLP Tasks without Finetuning | Saibo Geng, Martin Josifoski, Maxime Peyrard, Robert West; EMNLP2023, ACL | [서지](https://aclanthology.org/2023.emnlp-main.674/) / [PDF](https://aclanthology.org/2023.emnlp-main.674.pdf); 서지·초록·§2 문법/입력 의존 제약·§4 CP/Table3 확인, 2026-11-30 | 문헌 참고. 입력 문장 어휘 제한과 모델 출력 구조 제한을 구분한다. 입력별 후보 집합 제약도 참고 대상이다. 형식 유효성과 과제 정확도는 별도이며, 학교 서버의 토큰 디코딩 제어 가능 여부는 미확인이다. |
| NLP-SEM-04 · Task-Oriented Dialogue as Dataflow Synthesis | Jacob Andreas 외; TACL2020, MIT Press/ACL, 8:556–571 | [서지](https://aclanthology.org/2020.tacl-1.36/) / [PDF](https://aclanthology.org/2020.tacl-1.36.pdf); 서지·초록·§2/§4–6 reference/revision·실패 후 확인 해당 부분 확인, 2026-11-30 | 문헌 참고. 이전 조건 참조·일부 조건 수정·누락 확인을 구조화한 대화 상태로 다루는 개념을 참고한다. 전체 dataflow 그래프나 프로그램 합성 실행기는 과한 도입 후보로 보류한다. 현재 QueryConversation의 조건 상태를 확장하는 것은 프로젝트 판단이다. |
| NLP-SEM-05 · An Evaluation Dataset for Intent Classification and Out-of-Scope Prediction | Stefan Larson 외10명; EMNLP-IJCNLP2019, ACL | [서지](https://aclanthology.org/D19-1131/) / [PDF](https://aclanthology.org/D19-1131.pdf); 서지·초록·§3.3 지표/§4 결과 확인, 2026-11-30 | 문헌 참고. 지원 의도 정확도와 범위 밖 질문 거절 성능을 따로 평가하는 기준이다. 영어150의도 분류 자료이며 한국어 프라이버시 필터·개인정보 차단 정확도의 근거가 아니다. 데이터셋/분류기를 내려받거나 학습하지 않았다. |
| NLP-SEM-06 · KLUE: Korean Language Understanding Evaluation | Sungjoon Park 외; NeurIPS Datasets and Benchmarks2021 | [서지](https://datasets-benchmarks-proceedings.neurips.cc/paper/2021/hash/98dce83da57b0395e163467c9dae521b-Abstract-round2.html) / [PDF](https://datasets-benchmarks-proceedings.neurips.cc/paper/2021/file/98dce83da57b0395e163467c9dae521b-Paper-round2.pdf); 저자/학회·초록·Table1 및 §2 KLUE-DST/JGA/slot micro F1 확인, 2026-11-30 | 문헌 참고·한국어 평가 자료. 한국어 대화 상태의 슬롯-값 쌍과 턴 전체 일치율/슬롯별 지표를 캠퍼스 평가 설계에 참고한다. WoS의 여행 도메인과 우리 캠퍼스·운행 질의는 다르다. KLUE 모델/데이터를 도입하거나 학교 LLM 성능을 측정하지 않았다. |
| NLP-SEM-07 · Structured Outputs, vLLM 공식 문서 | vLLM 프로젝트; 발행일 미표기, latest 문서 확인본 기준2026-11-30 | [공식 원문](https://docs.vllm.ai/en/latest/features/structured_outputs/); Online Serving의 json/grammar/response_format 예제 확인, 2026-11-30 | 공식 기술 문서·조건부 구현 참고. 서버 측 JSON Schema/문법 제약 기능 후보다. 학교 API의 서버 종류·버전·response_format 지원은 미확인이다. 예제의 Python/OpenAI SDK는 도입하지 않고 기존 Java HTTP 유지가 우선이다. latest 문서는 변할 수 있다. |

사용자 결정 추가(2026-11-30): 자유 문장 의미 해석·맥락·확인 질문은 LLM 중심으로 설계하고 Java는 실행 계약/등록값 검증과 계산을 맡는다. 입력 어휘 관문과 중복 의도 추론을 대체하는 방향이며 문헌의 실증 결과로 취급하지 않는다.

적용 후보: QueryPrompt/QueryQuestion/QueryConversation의 질문 해석과 QueryJsonParser/QueryValidator/QueryFlow의 검증 경계를 재설계한다. QueryService/SimulationEngine의 숫자 계산은 유지한다. 구현 전 한국어 동의 표현·문장 변형·누락/모호성·후속 질문·지원 밖/개인 조회의 평가셋과 외부 전송 범위를 확정해야 한다. 임의 SQL/모델 생성 수치·자가 보고 confidence를 실행 허가로 쓰는 정책은 채택하지 않았다. 논문별 학습·데이터·구현 코드를 실행하지 않았고 실 API 시험도 하지 않았다.

## 챗봇·사건 모드 통합 결정 (2026-11-30)

사용자가 최신 develop의 LLM 통합과 엘베를 우선 로컬 수정/검증하도록 요청했고, 검증 후 기존 PR #138에 함께 포함하도록 요청했다. [통합 계약](../../apps/campusflow/docs/models/ELEVATOR_CHAT_INTEGRATION.md)은 `develop=6a34d0d`/`elevator=75576d6` 코드와 기존 계약을 대조한 프로젝트 설계다. 데이터/운행 옵션 분리·DB 설정 버전의 사건 CSV 포함·분 질의 시 화면 정각 정렬·평일 순환/09:00 조회를 연결했다. 새로운 외부 문헌/현장 수치나 모델 계수는 채택하지 않았다. 확인일2026-11-30이며 실제 DB/학교 LLM 실호출은 하지 않고 합성 입력과 학교 CSV로 검증한다. 앞선 끝층 근사·면적80%·상하행 가중치의 근거/한계는 유지한다.

## 현재 상태 ETA·실제 분기점 선택 구현 (2026-11-30)

**프로젝트 파생/사용자 결정·미보정 근사.** 사용자는 고정 예상30초 대신 현재 호기/줄 기반 예측을 사용하고, 계단 계산·기존 배차는 유지한 채 실제 도착 시 선택하도록 승인했다. 사용자 제공 GPT 대화의 대기 분해/가상 호출 제안을 현재 코드로 검토해 구현했다. 외부 논문의 실증식·학습 계수로 취급하지 않는다.

| 자료·제공자·기준일 | 원본·확인일 | 적용과 한계 |
|---|---|---|
| ELEV-ETA-01: 현재 상태 기반 가상 호출 제안, 사용자 제공 대화/프로젝트 설계,2026-11-30 | [구현 계약](../../apps/campusflow/docs/models/ELEVATOR_LIVE_CHOICE.md), 현재 저장소 `SingleCarSimulation`/`GroupElevatorSimulation`/`ModeChoicePlanner`/`CampusJourneyPlanner`; 확인2026-11-30 | 현재 그룹 상태·진행 사건을 독립 복제해 기존 배차/운행 규칙으로 승차 시작/하차 완료를 예측. 미래 신규 호출·학생 콜백·미탑승 실제 목적층을 제외한다. 미탑승자는 호출 방향 끝층으로 근사하고 사용 인원을 결과에 표시한다. 이 근사/20,000사건 기술 상한은 논문 추정값이 아니며 현장 보정/보수적 ETA 상한도 아니다. |
| ELEV-ETA-02: 학교 CSV의 기존/동적 선택 비교, 프로젝트 파생 계산,2026-11-30 | Git 제외 `apps/campusflow/build/live-choice/`의 로그·도우미, 위 계약의 측정 절; 확인2026-11-30 | 8,826명 합성 학생/현재 그래프·기존 사양/가상 운행/호기별 면적80% 입력을 재사용했다. 선택된 엘베 대기 오차·단회 생성시간·인원/정원 보존을 검사했다. 같은 모델 내부 결과이며 현장 정확도·계단 선택자의 반사실 대기·다른 장비 성능을 검증하지 않는다. |

기존 문헌의 층수/맥락 개념을 이번 근사의 수치 검증으로 확대하지 않는다. 연구 문서의 비선형 계단 부담·새 지각 우선/동률·대기 중 취소는 미구현 제안으로 유지한다. 기존 고정 API/기본 평균 대기 실행/운영 CSV는 유지하고 명시적 사건 앱 경로만 현재 상태 선택을 사용한다. 다른 worktree의 출처 통합 보류는 유지한다.

**동일 작업의 균형 검토(2026-11-30).** 사용자 요청으로 [구현 계약의 선택 균형 절](../../apps/campusflow/docs/models/ELEVATOR_LIVE_CHOICE.md#계단엘베-선택-균형-검토-2026-11-30)에 현재 주간 실행의37,100선택을 층 차이/방향/건물별로 재집계했다. 분석 원본은 Git 제외 `build/live-choice/BalanceAudit.java`/`analyze_balance.py`/JSONL이고 새로운 외부 자료가 아닌 프로젝트 파생 계산이다. 강제 계단7,641구간을 분리하고 직접 주행의 대기 경계를 대수적으로 계산했다. 고층 공학관의 예상 대기/미탑승 목적층 근사·선택된 엘베의 전체 시간 오차와 계단 기준선 비교를 한계로 기록했다. 이용률의 현장 검증/목표 비율 보정이나 미선택 수단의 전역 반사실 실험이 아니며 운영 코드/CSV는 변경하지 않았다.

## 엘베 칸 초 단위 Swing 재생의 표현 규칙 (2026-11-30)

**프로젝트 구현/표시 정책.** 자료명: 엘베 칸 초 단위 조회·재생 계약. 작성: CampusFlow 프로젝트, 기준/확인일2026-11-30. 원본은 [구현 계약](../../apps/campusflow/docs/models/ELEVATOR_SECONDS_PLAYBACK.md), 적용은 SimulationEngine/EventCampusSimulation/SimulationSnapshot·CampusFlowFrame/TimelinePanel/FloorStackPanel·CSV ReportGenerator다. 새 외부 문헌/수치·의존성을 추가하지 않고 기존 단일 호기의 실제 이동/승하차 기록을 같은 double 초로 읽는다. 인원은 보간하지 않으며 칸 위치만 기록의 이동 시간·기존 층고 가정을 사용한다.

100ms 표시 요청·단조 경과시간×배속·초 단위 커서/분 추이·밀리초 CSV·등록층 레일/문 단계 도식은 UI/출력 계약이며 학교 실측값이 아니다. 1배는 실제1초당 시뮬레이션1초다. 동봉 가상 그룹/문4+4초·1인승하차0초/선택 비용·호기별 면적80%의 근거 상태는 아래 기록과 같고 이번 작업에서 보정/승격하지 않는다. 레일을 실제 승강로 길이/대기 공간으로 해석하지 않는다. 화면 갱신률이나 모든 짧은 단계의 노출을 보증하지 않는다. 별도 연구 worktree의 출처 대조·통합 보류는 유지한다.

## 앱 사건 운행 연결의 가상 입력 (2026-11-29)

**사용자 요청/프로젝트 임시가정.** 자료명: CampusFlow 앱 연결용 가상 사건 시나리오. 작성: 프로젝트 구현, 기준/확인일2026-11-29. 보관 원본은 [elevator_event_scenario.csv](../../apps/campusflow/data/elevator_event_scenario.csv), 적용은 ElevatorEventLoader/ElevatorEventProfile·EventCampusSimulation·Main/Export·층/통계 화면이며 [계약](../../apps/campusflow/docs/models/ELEVATOR_APP_TIMELINE.md)을 따른다. 새 외부 자료·문헌 수치·의존성은 추가하지 않았다. 기존 아래 사건 운행/선택/공통 시간축 개념과 호기별 면적 출처를 재사용한다.

활성13대를 동일 정차층 기준 가상8그룹으로 명시한 구성과 초기1층/0초는 실제 제어 그룹·초기 관측값이 아니다. 기존 사용자 승인 합산8초를 문 열기4초+닫기4초/1인승하차0초로 분리한 것은 이번 연결의 임시가정이며 세부 시간까지 사용자가 승인하거나 측정한 것으로 확대하지 않는다. 상하행 가중치1·예상대기30초·출발여유600초는 미보정 가상 실행 입력이다. 예상 대기를 실제 대기에 중복 가산하지 않는다. 기존 호기별 파생 면적·1인0.21㎡ 가정·사용자 결정 순간80%의 근거 상태는 아래 학교 면적 기록과 같으며 합산하지 않는다. `--elevator-events`로 명시적으로 선택할 때만 적용한다.

학교 시간표/CSV로 전 요일 집계 연결과 호기별 상한을 검사한 결과는 고정 시나리오의 소프트웨어 검증이다. 실제 학교 선택률·문 시간·대기열 공간/초 단위 표시 정확도 검증은 아니다. 별도 연구 worktree의 자료 대조·통합 보류는 유지한다.

## 모노레포 경로 재배치 반영 (2026-11-16)

구현/문서의 적용 경로를 `apps/campusflow`·`apps/vision` 소유 구조에 맞췄다. 원천 파일·자료의 내용과 근거 확인 상태는 변경하지 않았고 출처 원본은 이 파일 하나로 유지한다. 별도 표기 없는 Java 데이터·도구의 상대 경로는 CampusFlow 앱 루트 기준이다. 과거 검증 로그/미추적 영상·가중치의 저장 위치는 작성 당시 경로이며 이번 작업에서 사용자 로컬 파일을 자동 이동하지 않았다. 경로 대응과 검증 범위는 [재배치 안내](../RELOCATION.md)를 따른다.

사용자 결정 추가: 2026-11-16 후속 원격 DB는 MySQL 가정·현재 미연결로 설명하도록 지정했다. 기존 PostgreSQL 문서의 과거 확인을 현재 비전 연결 완료로 사용하지 않는다. 이번 경로 재배치에서는 DB 엔진·파이프라인 동작이나 원격 전송 구현을 바꾸지 않는다.

출처 정리일: 2026-11-11. 문서 재분류: 2026-11-11 (develop `18b9a73` 기준). 코드 대조 기준: `develop`의 `8f7c66d4b75217618a32932ccb95747e046f14b1`.

이 문서는 현재 저장소의 데이터·코드·설계 문서에 남아 있는 참고 자료를 구현과 연결한다. 공식 자료, 합성 결과, 논문에서 참고한 개념, 사용자 결정, 출처가 불분명한 수치를 구분한다. **공식 자료가 있다는 사실만으로 그 자료를 해석해 만든 모델의 수치까지 검증되는 것은 아니다.**

추적 중인 텍스트의 외부 링크·주석과 보관 DOCX의 텍스트·하이퍼링크를 확인했다. 과거 모든 대화·삭제된 파일·모든 PR의 첨부파일을 복원한 전수 목록은 아니다. 회의록 PDF의 이미지와 엑셀 내부 주석·숨김 시트까지 조사한 것은 아니다. 확인 범위 밖의 출처를 없다고 단정하지 않는다. 최근 건물 조사는 아직 미완료이므로 별도 절에 둔다. 문서 재분류에서는 경로와 현재 설명을 맞췄으며 외부 원문·바이너리 자료를 다시 조사하지 않았다.

## 근거 상태의 의미

| 표기 | 의미 |
|---|---|
| 공식 자료 | 기관이 공개한 자료. 게시 시점·적용 범위 안에서만 근거로 사용 |
| 보관 원본 | 저장소에 파일은 있으나 공개 원문 URL·수령 경위가 충분히 기록되지 않음 |
| 파생·합성 | 원본을 계산하거나 가상 배정으로 만든 값. 관측된 개인 기록이 아님 |
| 문헌 참고 | 모델 개념을 참고한 문헌. 캠퍼스의 실제 수치 검증과는 구분 |
| 사용자 결정·임시가정 | 구현을 위해 선택한 정책 또는 예시값. 실측값으로 인용 불가 |
| 불명확·미확인 | 식별·입수 경위·현장 대응·수치 산출 근거 중 필요한 부분이 부족함 |

이번에 원문을 다시 열지 않은 자료는 기존 조사 기록을 근거로 적었다. 과거 조사일과 이번 재확인일을 섞지 않는다.

## 1 시간표와 학생 데이터

| 자료 | 어디에 사용했나 | 근거와 한계 |
|---|---|---|
| `apps/campusflow/data/26-2_최종_시간표_수정본.xlsx` | 강좌·시간·강의실·제한인원, 층 생성 | **보관 원본.** 학교 시간표 자료로 취급하고 있으나 공식 게시 URL·다운로드 일시·원본 배포 식별자는 미기록 |
| `apps/campusflow/data/26-2_수강인원현황.xlsx` | 분반별 수강 목표와 강의실 정원 대체값 | **보관 원본.** 최종 시간표와 1,527개 분반 일치. 원본 `완료` 합 51,953석. 수집 시점 차이가 있을 수 있음 |
| `apps/campusflow/data/simulation_inputs/재적 학생 현황 (대학)_2026_0행제거.xlsx` | 합성 학생 총원·학과·학년 등 집계 기준 | **보관 원본.** 총원 8,826명에 맞춘 기준 자료. 개인별 실제 명부가 아님. 공식 원문 URL·제거한 행의 원본 대조 경위가 부족함 |
| `apps/campusflow/data/simulation_inputs/교양과목 성적 분포 (대학)_2026-10-279302499.xlsx`, `전공과목 성적 분포 (대학)_2026-10-2794048101.xlsx` | 가상 성적·GPA 분포 근사 | **보관 원본 → 합성.** 파일명의 날짜를 입수일로 확정할 수 없음. 과거 과목 성적 분포가 현재 개인의 누적 GPA를 증명하지 않음 |
| [합성 원천 CSV와 보고서](../../apps/campusflow/data/simulation_source/README.md) | 학생 프로필·수강 배정·거주 배정 | **합성.** 8,826명, 신청 46,968건. 실제 개인별 시간표가 아님. 46,968/51,953=90.40%를 실제 수강 등록률로 해석하면 안 됨 |
| `apps/campusflow/data/synthetic_student_timetables.xlsx` | 추출기에 전달하는 완성된 합성 입력 | 위 CSV에서 만든 **산출물**. 새로운 독립 근거가 아님. 출처 정리를 위해 재생성하지 않음 |
| [교시표](../../apps/campusflow/data/periods.csv) | 교시를 자정 기준 분으로 변환 | 수기 입력. 대응되는 공식 학사 안내 URL·시행 학기 근거가 별도로 연결되어 있지 않아 **공식 교시표와 대조 필요** |

처리 연결: [합성 배정 도구](../../apps/campusflow/tools/simulate_sunmoon_2026_2.py) → [입력 CSV 생성](../../apps/campusflow/tools/build_synthetic_inputs.py) → [엑셀 생성](../../apps/campusflow/tools/build_synthetic_workbook.py) → [추출기](../../apps/campusflow/tools/extract.py) → `data/generated/` → Java `DataLoader`.

런타임은 CSV를 읽는다. xlsx와 합성 도구가 실제 학생 이동을 관측하는 것은 아니다. 합성 생성기는 별도 Python 의존성을 사용하며 Java 런타임과 표준 라이브러리 기반 추출기는 구분해야 한다.

건축·식품 관련 세부전공 인원은 원천 집계에 없어서, **사용자가 선택한 개설 전공별 완료 좌석 비중**으로 가상 배분했다. 최대 잔여 방식과 학번·seed의 CRC32는 재현 가능한 정수 배정을 위한 구현 정책이다. 실제 세부전공 인원 비율을 확인한 자료가 아니다. 학군후보생 자격 자료가 없어 해당 전용 과목은 배정하지 않는다. 합성 결과의 미배정·비대면·학점 부족 한계는 [원천 설명](../../apps/campusflow/data/simulation_source/README.md)에 남아 있다.

강의실 정원은 `제한인원`을 우선 사용하고 없으면 수강인원현황의 `계`로 대체한다. 같은 강의실의 정원은 최대값, 층 정원은 해당 강의실 정원의 합이다. 이는 **수업 데이터에서 유도한 모델 분모**이며 건축물대장·소방 기준의 법정 수용 인원이 아니다. 호수로 추출한 층 목록 역시 건물 전체 층수 장부가 아니다.

## 2 지도와 보행 거리

| 출처 | 적용 위치 | 확인 상태와 한계 |
|---|---|---|
| 학교 장애학생지원센터 [안전보행 안내](https://support.sunmoon.ac.kr/html/data/data03.asp), [지도 원본](https://support.sunmoon.ac.kr/images/subpage/map02.jpg) | [장소 좌표](../../apps/campusflow/data/campus_places.csv), [보행망](../../apps/campusflow/data/campus_walks.csv), 화면 배경 | **공식 지도 → 수기 추출.** 지도상의 길·건물 위치가 출처이며 정확한 측량 좌표·보도 폭·출입 가능 시간의 근거는 아님 |
| [브이월드](https://www.vworld.kr), [위성지도](https://map.vworld.kr/map/dtkmap.do?mode=MAPW201), [검색 API](https://api.vworld.kr/req/search), [WFS](https://api.vworld.kr/req/wfs) | [API 조사 도구](../../apps/campusflow/tools/mapapi/map.py), [축척 계산](../../apps/campusflow/tools/mapapi/campus_scale.py) | 공식 공간정보 서비스. POI 대응으로 축척을 추정했고 위성 영상으로 동선을 보조 확인. API가 있다는 사실만으로 캠퍼스 내부 보도 폭을 확보한 것은 아님 |
| [학교 캠퍼스맵](https://sunmoon.ac.kr/intro/campusmap/), [360 VR](https://sunmoon.ac.kr/360vr/) | 건물·출입구 후보 위치 대조 | **공식 안내 자료.** 현재 학생 주출입구·잠금·경사·무장애 경로를 현장에서 확인한 기록은 아님 |
| [카카오맵 참조 위치](https://map.kakao.com/?urlX=516722.0&urlY=916937.0&itemId=17065189) 및 사용자 거리 문서 | [건물 쌍 45개 참고 CSV](../../apps/campusflow/data/reference/lecture_entrance_distances_provisional.csv) | **잠정 참고 자료.** 본관–인문 경로의 약 209m를 210m로 기록. 나머지를 모두 독립 실측한 자료가 아니며 10m 반올림·왕복 동일 가정 포함 |

축척 **1px=1.1063m**는 POI와 지도 좌표 8쌍을 2D 유사변환으로 적합한 **추정값**이다. [설계 기록](../../apps/campusflow/docs/architecture/ARCHITECTURE.md)은 RMS 잔차 16.5m, 최대 33.1m와 대응점 제외 시 축척 변화를 남긴다. 정밀 측량이나 모든 구간의 오차 보증으로 해석하면 안 된다. 계산 도구가 요구하는 `build/vworld_places.json` 원자료 캐시는 이 기준 커밋에 추적되지 않아, 저장소만으로 당시 적합을 그대로 재현할 근거가 부족하다. 주석의 “잔차는 지도 왜곡이지 매칭 오류가 아님”이라는 단정도 별도 검증 자료가 부족하다.

거리 문서에서 사용한 다른 캡처의 **30m/60px=0.5m/px**는 해당 이미지에만 적용한다. 런타임 지도 축척과 섞지 않는다. 건물 쌍 45개 자료는 런타임 입력이 아니며 개별 WALK 간선을 그 총거리로 치환하지 않는다. 자세한 출처는 [참고 거리 설명](../../apps/campusflow/data/reference/README.md), [거리 문서](../../apps/campusflow/docs/research/distances/README.md), [보행망 조사](../../apps/campusflow/docs/models/WALK_NETWORK.md)에 있다.

보행망의 좌표·굴곡·건물 접속점은 수기로 근사한 부분이 있다. 실제 모든 문, 횡단 위치, 유효 폭, 경사, 상시 개방 여부가 확정된 네트워크는 아니다.

## 3 생활관 자료와 출발지

| 출처 | 실제 적용 | 확실하지 않은 부분 |
|---|---|---|
| [학교 성화학숙 안내](https://smrc.sunmoon.ac.kr/dorm/index.asp) | 동 번호·건물 안내 대조 | 공개 안내의 정원과 보관 CSV 값의 기준 시점·산정 방식 대조가 필요함. 현재 웹 표를 곧바로 동일 학기 실제 입사자 수로 사용할 수 없음 |
| [공식 캠퍼스맵](https://www.sunmoon.ac.kr/intro/campusmap/), [생활관 VR 배치도](https://smrc.sunmoon.ac.kr/dormvr/campus_map_RCdata/floorplan/map2.jpg) | 기존 N/S·M/W·A/B·C/D 위치 확인 | 기존 이름의 위치와 번호가 있는 지도를 대조한 간접 근거 |
| [2024 정시모집요강 사본](https://file.megastudy.net/FileServer/UNI_HWP/non_file/24jungsi/X24E05015.pdf), 인쇄 50쪽 | 107·108·104·103동 위치 대조 | 학교 발행 자료의 **제3자 배포 사본**. 101/102, 105/106은 묶여 있어 개별 번호 확정 불가 |
| [학교 2026 한국어 안내서](https://global.sunmoon.ac.kr/data/file/student01/guide_kor_2026.pdf), PDF 58쪽 | 생활관 건물군 교차 확인 | 건물군 확인과 개별 동 번호 식별은 구분 |
| 학교 [105동 사진](https://smrc.sunmoon.ac.kr/dorm/img/b_105.JPG), [106동 사진](https://smrc.sunmoon.ac.kr/dorm/img/b_106.JPG) | C/D 건물군 보조 대조 | 기존 조사에서 같은 사진으로 기록되어 개별 105/106 식별 근거로 부족 |
| [나무위키 보조 자료](https://m.namu.moe/w/선문대학교/캠퍼스) | N=101, S=102 등의 신·구 이름 교차 확인 | **비공식 자료.** 특히 N/S 개별 대응을 학교가 직접 확정한 근거와 동급으로 쓰지 않음 |
| 2026-11-03 사용자 지정 “c 105 d 106으로 표기해줘” | C=105, D=106 표시명 | **사용자 결정.** 공식 공개 자료만으로 두 동을 각각 식별했다는 의미가 아님 |
| [생활관 정원 CSV](../../apps/campusflow/data/dorms.csv) | 합성 거주자의 동별 성별·인원 검증 | 주석에 “학교 제공 자료, 2026-08-16 확인”으로 기록. 합계 2,460명. **전달 원문·공식 URL·입사 현원/시설 정원의 구분이 부족함** |

[표시명 대응 조사](../../apps/campusflow/docs/archive/changes/DORM_DISPLAY_NAMES.md)와 [표시명 CSV](../../apps/campusflow/data/dorm_display_names.csv)는 표시를 위한 자료다. **표시명 연결은 완료됐지만 `dorms.csv`의 `place`는 모두 비어 있다.** 따라서 추출기는 숫자 동별 합성 인원은 보존·검증하면서 지도 출발 위치만 8개 노드에 균등 대용한다. 동별 정원 비율이 실제 출발지에 반영됐다고 설명하면 잘못이다.

통학생은 5개 진입 지점에 CRC32로 균등 배분한다. 실제 교통수단·교문별 유입량·셔틀 배차 자료가 없어서 정한 **임시 정책**이다. 생활관은 캠퍼스 등교 출입 노드로 쓰며, 생활관 내부 층별 이동을 모델링하지 않는다.

## 4 보행 병목과 합류 관련 논문

아래 5편은 [병목 모델 문서](../../apps/campusflow/docs/models/BOTTLENECK_MODEL.md)에 인용되어 있다. 구현은 방향별 수요·공유 처리율·진입 대기·구간 이동을 나누는 데 참고했다. 논문별 실험 조건·수치·미시 행동을 그대로 재현한 모델은 아니다.

| 문헌 | 구현과의 연결 | 이번 확인 수준 |
|---|---|---|
| Jia 외 (2024), *An experimental study of pedestrian bidirectional flow through bottlenecks*, [DOI](https://doi.org/10.1088/1742-5468/ad1bec) | 방향별 수요를 구분하는 참고. 비선형 방향비 효과 보정은 미구현 | Crossref 등록 제목·저자·연도 확인. 출판사 원문 접근 실패. 구체적 결과 설명은 기존 조사에 의존하므로 **원문 재검증 필요** |
| Mo 외 (2024), *Investigating the Dynamics of Pedestrian Flow through Different Transition Bottlenecks*, Sustainability 16(4), 1391, [원문](https://www.mdpi.com/2071-1050/16/4/1391), DOI 10.3390/su16041391 | 구역별 이동·밀도 구분 참고. 실제 합류부 면적과 국소 밀도는 미확보 | 출판사 원문 공개 본문 확인. 캠퍼스 현장 보정 자료는 아님 |
| Yu 외 (2025), *The effects of upstream guardrail layouts on regulating pedestrian merging flow*, [DOI](https://doi.org/10.1016/j.chaos.2025.116457) | 배치가 흐름에 영향을 줄 수 있다는 참고. 난간·각도 감산 계수는 적용하지 않음 | Crossref 서지정보 확인. 출판사 원문 접근 실패. **원문 결과 재검증 필요** |
| Wu 외 (2026), *Modeling and experimental study of pedestrian zipper merging behavior in narrow T-junctions areas of ships*, [DOI](https://doi.org/10.1016/j.oceaneng.2026.124766) | 합류 대기 참고. 선박 조건의 용량 수치를 캠퍼스로 옮기지 않음 | Crossref 서지정보 확인. 출판사 원문 접근 실패. **원문 결과 재검증 필요** |
| Zhang 외 (2026), *Conflict Avoidance in Pedestrian Merging in Controlled Experiments by Variance Indicator*, [arXiv v1](https://arxiv.org/html/2603.20593v1), [초록·서지](https://arxiv.org/abs/2603.20593) | 속력·속도 변동의 참고. 현재 일정한 구간 속도로는 해당 지표·충돌 회피를 재현하지 않음 | arXiv 본문·초록·저자 확인. **프리프린트이며 동료심사 완료를 확인하지 않음** |

서지정보만 재확인한 3편의 등록 기록: [Jia](https://api.crossref.org/works/10.1088/1742-5468/ad1bec), [Yu](https://api.crossref.org/works/10.1016/j.chaos.2025.116457), [Wu](https://api.crossref.org/works/10.1016/j.oceaneng.2026.124766). 등록 기록은 논문 내용 전체를 검증하는 근거가 아니다.

코드 연결: `WalkScenarioLoader`·`WalkScenario`의 설정 → `QueuedSimulation`의 공유 자원 진입 처리 → `WalkMetrics`의 수요·처리량·지연 → GUI·Export. **기본 폭 3m, 처리율 1명/m/s, 시간창 1분은 논문에서 검증한 선문대 권장값이 아니다.**

## 5 엘리베이터

출처는 [국가승강기정보센터](https://www.elevator.go.kr/opn/MainPage.do)의 개별 호기 등록정보다. 2026-11-02 조사 기록과 호기 식별자는 [조사 문서](../../apps/campusflow/docs/research/ELEVATOR_RESEARCH.md), [20대 조사 JSON](../../apps/campusflow/data/research/elevators_asan_2026-11-02.json)에 보관되어 있다. 이번 출처 정리에서 20대를 다시 조회한 것은 아니다.

등록 정원·하중·정격속도·운행구간·설치·검사 정보는 **공식 등록 사양**이다. 운행구간은 실제 정차 층 목록, 학생 이용 가능 여부 또는 현재 정상 운행의 보증이 아니다. 개별 상세 화면은 동적이어서 홈페이지 링크만으로 재현되지 않을 수 있으며 **승강기번호**로 재조회해야 한다.

실제 적용은 [호기별 설정 CSV](../../apps/campusflow/data/elevator_scenario.csv)와 [모델 문서](../../apps/campusflow/docs/models/ELEVATOR_MODEL.md)를 따른다. 2026-11-04 사용자 승인으로 13대를 활성화했다. 평균 대기 30초, 문 개폐·승하차 8초, 층고 4m, 등록범위와 앱 등록층의 교집합 전층 정차는 모두 **임시가정**이다. 실제 배차·만차 미탑승·정원에 따른 동적 대기를 계산하지 않는다.

원화관 2대는 등록 2~7층과 앱 층 대응이 미확정이다. `이공학관-2` 1대의 건물 대응도 미확정이다. 도서관 3대·학생회관 1대는 앱의 단일 층 모델 때문에 비활성이다. 이 7대를 “학교에 엘리베이터가 없어서 제외”했다고 해석하면 안 된다. 조사 문서 중 “아직 반영하지 않았다”라는 과거 본문은 문서 머리의 후속 구현 기록과 시점이 다르다.

### 승강기 시뮬레이션 참고 조사 (2026-11-25)

적용 문서: [가상 시나리오 참고 조사](../../apps/campusflow/docs/research/ELEVATOR_SIMULATION_REFERENCES.md), [이동·승강기 연산 아키텍처](../../apps/campusflow/docs/research/elevator-architecture/index.html), #115 후속 설계 검토. 아래 자료는 **문헌/도구 참고**이며 현재 운영 코드·CSV에 새 배차 알고리즘이나 수치를 적용하지 않았다. 확인일은 모두 2026-11-25다. 공식 제품 문서는 해당 제품의 동작 설명이며 캠퍼스 실측 근거가 아니다.

| ID | 자료명·저자/제공 기관·연도/기준일 | 원문 URL / 확인 범위 | 적용 범위와 한계 |
| --- | --- | --- | --- |
| ELEV-SIM-01 | David Swinarski, *Modelling elevator traffic with social distancing in a university classroom building*, BSER&T 42(1), 2021; 온라인 최초 2020-10-18 | [출판사 원문/서지](https://journals.sagepub.com/doi/10.1177/0143624420966257), [저자 공개 accepted manuscript](https://faculty.fordham.edu/dswinarski/publications/Swinarski_BSERT_2020_accepted_version.pdf). 본문 확인 | 시간표 기반 수요와 사건 운행·정원·계단 선택 가정의 분리. 특정 미국 대학/거리두기 조건의 연구이며 비율·시간 수치를 선문대 값으로 이전하지 않음 |
| ELEV-SIM-02 | Peters Research, *Group collective*, 페이지 수정일 6월 30일(연도 미표시, 추정하지 않음) | [공식 도움말](https://elevate-desktop.freshdesk.com/support/solutions/articles/203000003155-group-collective). 본문 확인 | 일반 승강장 호출과 상태에 따른 재배정 개념. 제품의 80% 질량 bypass 설정을 우리 인원 정원/임계값으로 채택하지 않음 |
| ELEV-SIM-03 | Peters Research, *Estimated time of arrival (ETA)*, 수정 2025-08-06 | [공식 도움말](https://elevate-desktop.freshdesk.com/support/solutions/articles/203000003156-estimated-time-of-arrival-eta-). 본문 확인 | 호출 응답 ETA와 운행 모드·부하 우회 비교. 실제 캠퍼스 제어기와 동일하다는 근거 없음 |
| ELEV-SIM-04 | Peters Research, *Destination control (ACA)*, 수정 2025-08-06 | [공식 도움말](https://elevate-desktop.freshdesk.com/support/solutions/articles/203000003157-destination-control-aca-). 본문 확인 | 목적층 사전 입력과 일반 상·하행 호출의 정보 차이. 캠퍼스에 해당 장치가 있다고 추정하지 않음 |
| ELEV-SIM-05 | Richard Peters, *Global Dispatcher Interface*, 제6회 Lift & Escalator Technologies 심포지엄, 2016 | [공개 논문 PDF](https://liftescalatorlibrary.org/paper_indexing/papers/00000106.pdf), [저자 기관의 발표 연도 확인](https://www.peters-research.com/dr-richard-peters). 본문·서지 확인 | Dispatcher/Controller 책임과 호출·정적/동적 상태 모델의 개념 참고. 제안 인터페이스이며 CampusFlow 통신 SDK/네트워크 의존성으로 도입하지 않음 |
| ELEV-SIM-06 | Emre Oner Tartan·Cebrail Çiflikli, *ESRA (elevator simulation, research & analysis): an open-source software tool for elevator traffic simulation, research, and analysis*, Journal of Simulation 18(5), 2024, 온라인 2024-03-21; 공개 코드 onertartan/elevator-simulator | [출판사](https://www.tandfonline.com/doi/full/10.1080/17477778.2024.2330432), [저자 저장소 고정 커밋](https://github.com/onertartan/elevator-simulator/tree/f314823a352fb422b21ed11b238cfff82d0d6591/ESRA_v1). 논문은 검색에서 제공된 출판사 서지·초록만 확인(직접 열기 403), 코드는 NearestCarDispatcher.m·Car.m·Traffic.m·UseRecordedTraffic.m 확인. 커밋 시점 2026-10-06 | 교통 수요/배차/객실 상태 분리와 기록 수요 재사용 구조 참고. 논문 전문·전체 코드·실험 결과 검증은 아님. v1 코드 열람을 최신 v3 전체 검증으로 확대하지 않음. 코드 복사/의존성 도입 없음 |
| ELEV-SIM-07 | CIBSE, *Guide D: Transportation systems in buildings*, 2025-09 | [공식 소개·목차](https://www.cibse.org/knowledge-research/knowledge-portal/guide-d-transportation-systems-in-buildings-2025/). 서지·공개 목차 확인, 전문 미열람 | 계산/시뮬레이션·교통 서술·적재·건물별 설계의 참고 체계. 상세 규칙/권장 수치를 읽었다고 주장하지 않음 |
| ELEV-SIM-08 | ISO, *ISO 8100-32:2020*, 2020-06; 공식 페이지에 2025 재확인 표기 | [공식 범위·서지](https://www.iso.org/standard/73084.html). 공개 초록/범위 확인, 표준 전문 미열람 | 사무실·호텔·주거 계획에서 계산/시뮬레이션 방법을 구분하는 범위 참고. 배차기/시뮬레이터 모델 설계, 설치 후 성능 검증은 범위 밖이며 대학의 변동 수요에 곧바로 적합 판정하지 않음 |
| ELEV-SIM-09 | Peters Research, *Random number seed for passenger generator*, 수정 2025-04-02 | [공식 도움말](https://elevate-desktop.freshdesk.com/support/solutions/articles/203000003164-random-number-seed-for-passenger-generator). 본문 확인 | 승객 도착 시각의 확률 생성과 seed 의미. 호기 선택 비율을 난수로 강제해야 한다는 근거가 아님 |
| ELEV-SIM-10 | Peters Research, *Sample size and running multiple simulations*, 수정 2025-08-06 | [공식 도움말](https://elevate-desktop.freshdesk.com/support/solutions/articles/203000041528-sample-size-and-running-multiple-simulations). 본문 확인 | 반복 실험·미완료 승객 처리와 통계 비교 개념. 제품의 실행 횟수·표준 템플릿을 CampusFlow 필수값으로 채택하지 않음 |
| ELEV-SIM-11 | Peters Research, *I have run the same simulation for 5 minutes, 15 minutes, and an hour. Why do I get different results?*, 수정 2025-08-06 | [공식 도움말](https://elevate-desktop.freshdesk.com/support/solutions/articles/203000003300-i-have-run-the-same-simulation-for-5-minutes-15-minutes-and-an-hour-why-do-i-get-different-results). 본문 확인 | 초기 빈 차/홈층과 실행 기간이 결과에 미치는 영향. ISO 시간 권고는 제품 설명으로만 읽었으며 표준 전문 직접 확인과 구분. 수업 사이 실제 피크 구간을 일률 제거하지 않음 |

**프로젝트 제안과 문헌 근거의 경계:** 시간표 기반 결정론적 요청 목록·명시적 배차 시나리오·민감도 비교를 권한다는 결론은 위 자료와 현재 저장소 특성에서 도출한 설계 제안이다. 현장 호기 그룹, 초기 위치, 실제 운행 정책, 문/승하차 시간, 계단/승강기 선택 비율은 이번 조사로 확정되지 않았다. 기존 30초·8초·4m 가정을 문헌 검증값으로 바꾸지 않는다. 상용 프로그램과 표준 구매·설치, 새 외부 의존성 추가는 하지 않았다.

### 계단/엘리베이터 선택 참고 조사 (2026-11-25)

적용 문서: [가상 시나리오 조사 8절](../../apps/campusflow/docs/research/ELEVATOR_SIMULATION_REFERENCES.md#8-계단엘리베이터-선택-연구-추가-조사). 아래는 **문헌 참고**이며 운영 입력·코드에 선택률/회귀계수를 반영하지 않았다. 모두 2026-11-25 확인했다. 기존 ELEV-SIM-01의 계단 선택 논의도 함께 참고하되 출처 레코드는 복제하지 않는다.

| ID | 자료명·저자/기관·연도 | 원문 URL / 확인 상태 | 적용 범위와 한계 |
| --- | --- | --- | --- |
| ELEV-CHOICE-01 | Nandor Hajdu·Balazs Aczel·Barnabas Szaszi, *Extending the Choice Architecture Toolbox: The Choice Context Exploration*, Sage Open, 2023-12-23 | [출판사 공개 원문](https://journals.sagepub.com/doi/10.1177/21582440231216831). 서지、방법·결과·논의 본문 확인(일부 재접속 timeout) | 대학생의 계단/엘리베이터 자기보고 선택과 혼합효과 로지스틱 모형을 참고. 목적층·동행·짐 등 요인 및 개인/건물 차이의 개념 근거. 인과적 보편 법칙/선문대 선택률이 아니며 주관식 평점을 물리 시간 단위로 변환하지 않음. 제약으로 선택지가 제한된 응답자는 해당 분석에서 제외됨. 계수·정확도 직접 채택 없음 |
| ELEV-CHOICE-02 | Ellinor K. Olander·Frank F. Eves, *Elevator availability and its impact on stair use in a workplace*, Journal of Environmental Psychology 31(2), 200–206, 2011; DOI 10.1016/j.jenvp.2011.03.001 | [대학 저장소 서지](https://openaccess.city.ac.uk/id/eprint/3359/), [공개 manuscript PDF](https://openaccess.city.ac.uk/id/eprint/3359/1/Olander%20%26%20Eves%2C%202011%2C%20Elevator%20availability%20and%20its%20impact%20on%20stair%20use%20in%20a%20workplace.pdf). PDF의 서지·초록·도입부와 제공된 검색 본문 확인. 후속 접근은 접근제한으로 전수 정독 미완료 | 가용 호기 수·건물 점유·보행량·시간대와 일상 선택의 맥락을 구분. 직장 관측 결과이며 캠퍼스의 방향별/목적층별 계수나 보편 대기시간 임계값의 근거로 사용하지 않음 |
| ELEV-CHOICE-03 | Chung Gun Lee·Jiyeon Chu·Ruoqi Mao·Hansol Kim·Eun-Young Lee·Seiyeong Park·Taeeung Kim, *Applying a deterrence nudge strategy for promoting stair usage in a university setting*, BMC Public Health 24:2195, 2024-08-13 | [출판사 공개 원문](https://link.springer.com/article/10.1186/s12889-024-19592-6), [PMC](https://pmc.ncbi.nlm.nih.gov/articles/PMC11321217/). 서지・방법・한계 본문 확인(PMC 후속 접근에 CAPTCHA 표기, 출판사 본문으로 확인) | 서울 대학 건물의 안내문 개입 전후 상행 관측. 짧은 관찰기간·1층 관측으로 실제 이동 층수 미확인, 복합 메시지/무대조 한계. 게시문 속 시간 수치나 개입 계수를 우리 시간 모델·층별 기본 선택률로 채택하지 않음 |

**설계 해석:** 층수/방향·시간/대기·개인 상황을 구분하는 선택 정책은 문헌을 참고할 수 있다. 난수 없이 일반화 비용을 비교하는 방식은 위 논문의 검증된 회귀식을 그대로 옮긴 것이 아니라 사용자 요구와 현 코드에 맞춘 프로젝트 제안이다. 계수·층별 비율·피로/짐/동행 분포는 미확정이다. 비상 피난 및 계단/에스컬레이터 연구는 평상시 계단/엘리베이터의 수치 근거로 채택하지 않았다.

2026-11-25 1차 코드 적용 범위: ELEV-SIM-04~05의 일반 호출/목적층 정보 구분 개념을 `apps/campusflow/src/campusflow/simulation/elevator/ElevatorRequest.java`, `ElevatorHallCall.java`, `ElevatorDemand.java`의 입력 계약에 참고했다. [구현 계약](../../apps/campusflow/docs/models/ELEVATOR_OPERATION_PLAN.md)에 경계를 기록했다. 새 타입은 기존 앱 경로에 연결하지 않았으며 배차·운행·정원 제한·선택 계수는 미구현이다. 요청 순서 정렬과 등록 객체 검증은 프로젝트 재현성 규칙이다. 문헌의 수치·코드를 복사하지 않았다.

2026-11-25 2단계 코어 적용 추가: ELEV-SIM-01의 사건 기반 운행/방향 대기열/정원 제한, ELEV-SIM-05의 일반 호출과 목적층 정보 경계, ELEV-SIM-06의 수요/차량 상태 분리 개념을 `apps/campusflow/src/campusflow/simulation/elevator/SingleCarSimulation.java`와 실행 설정·완료 구간·스냅샷 타입에 참고했다. [단일 호기 모델](../../apps/campusflow/docs/models/SINGLE_CAR_ELEVATOR_MODEL.md)에 방향 유지·동률·닫힘 이후 도착·초기/유휴·시간 단순화와 미탑승 집계 규칙을 명시했다. 이 세부 규칙은 프로젝트의 가상 시나리오 선택이며 현장 제어기나 문헌 구현을 그대로 복제한 것이 아니다. 예시의 3층·정원 2명·각 서비스 1초는 합성 검사용 값이며 등록 사양이나 운영 기본값이 아니다. 새 코어는 별도 명시적 API이며 기존 평균 대기 앱·보행/시간표·GUI·다호기·수단 선택에는 미연결이다. 외부 라이브러리 도입·수치/코드 복사는 하지 않았다.

2026-11-25 2b 어댑터 적용 추가: ELEV-SIM-01의 시간표 수요와 사건 운행 연결 개념을 `apps/campusflow/src/campusflow/simulation/elevator/CampusJourneyPlan.java`, `CampusElevatorSimulation.java`에 참고했다. [캠퍼스 시간축](../../apps/campusflow/docs/models/CAMPUS_ELEVATOR_TIMELINE.md)에 실제 도착/수업 종료에 따른 후속 출발, 호출 공개 시점과 차량 유지, 0초 연쇄, 공강 체류 단순화의 프로젝트 정책을 명시했다. 같은 사건 큐를 재사용하며 문헌 수치·코드를 복사하지 않았다. 접근 2m·복도 3m·서비스 1초/11초 등 예시/검사는 합성 자료로 현장 보정값이 아니다. 이전 기록의 보행/시간표 미연결은 2a 당시 상태이며, 현재 별도 API로 자유 보행/시간표를 연결했다. 보행 병목·전 캠퍼스 자동 적용·다호기·선택 정책·Main/GUI는 미통합이다. 새 외부 자료의 추가 조사는 하지 않았다.

2026-11-25 3a 적용 추가: 기존 ELEV-SIM-05~06의 수요/배차/차량 분리와 현재 상태 기반 후보 비교 개념을 `apps/campusflow/src/campusflow/simulation/elevator/ElevatorGroup.java`, `GroupElevatorSimulation.java`에 참고했다. [그룹 배차 기준](../../apps/campusflow/docs/models/ELEVATOR_GROUP_DISPATCH.md)의 미완료 요청/정원 → 직접 주행 시간 → ID 평가는 문헌 평가식 복제나 검증된 ETA가 아닌 **프로젝트 가상 정책**이다. 승객별 배정/미완료 수 관측·동일 정차층·배정 고정·호출 정각 완료 전 상태 사용을 임시 모델 가정으로 구분한다. 현장 그룹 대응이나 선택 비율의 근거가 아니다. 정책은 난수/목표 이용 비율/미탑승 목적층을 사용하지 않는다. 예시 정원 1명·서비스 각 1초는 합성 검사 수치다. 기존 캠퍼스 어댑터는 단일 호기이며, 그룹의 버튼 통합/재배정·캠퍼스 다호기·수단 선택·Main/GUI는 미연결이다. 외부 코드/수치를 복사하거나 새 자료를 추가 조사하지 않았다.

2026-11-25 3b 연결 추가: 기존 ELEV-SIM-01의 시간표 수요/운행 사건 연결과 ELEV-SIM-05~06의 수요/배차/차량 경계 개념을 `SingleCarSimulation.Timeline`, `GroupElevatorSimulation.Session`, `CampusElevatorSimulation` 그룹 생성자에 적용했다. [캠퍼스 시간축](../../apps/campusflow/docs/models/CAMPUS_ELEVATOR_TIMELINE.md)에 원인 하차 뒤 후속 호출, 같은 시각의 미처리 차량 완료를 미리 읽지 않는 순서, 계획/실제 배정 간선의 구분을 명시했다. 3a의 평가식과 승객별 식별/미완료 수 관측 가정을 유지하며 논문 평가식·현장 제어기로 확대하지 않는다. 한 명시적 그룹만 연결하며 복수 그룹·버튼 통합/재배정·수단 선택·Main/GUI는 후속이다. 예시 18/18/40초 도착 등은 합성 입력의 회귀 결과이고 현장 검증값이 아니다. 외부 자료의 추가 조사·수치/코드 복사·의존성 도입은 하지 않았다.

### 선택 정책 코드 적용 (2026-11-29)

**사용자 결정·임시가정.** 사용자가 승인한 `보행 + 방향별 가중치 × 계단시간`과 `보행 + 예상 대기 + 예상 승차 이후 시간`의 최소 비용 비교를 `ModeChoiceSettings`, `ModeChoicePlanner`, `ModeChoiceJourneyPlan`에 구현했다. 적용 계약은 [선택 모델](../../apps/campusflow/docs/models/ELEVATOR_MODE_CHOICE.md)이다. 가중치·예상 대기·예측 기준 호기·근거를 모두 명시하며 고정 기본 수치나 난수 선택률은 없다. 동률 보행·계단 우선, 계획 생성 시 선택 고정, 한 그룹/한 번 승차/WALK 접근·이탈은 프로젝트 정책이다. 실제 시간은 기존 사건 엔진으로 계산하며 선택 비용을 실제 시간에 더하지 않는다. 확인일은 2026-11-29이며 사용자 승인 대화와 해당 구현/검사 파일이 기록이다. 별도 외부 원문 URL은 없다.

기존 ELEV-CHOICE-01~03은 선택 맥락을 검토한 조사 기록이며 문헌의 확률 모형·계수·개입 효과를 이 결정론적 수식이나 선문대 수치의 검증으로 사용하지 않는다. 새 외부 자료 조사·코드/수치 복사는 하지 않았다. 별도 연구 브랜치의 한국 자료 추가와 다른 작업자의 출처 변경은 이번 코드 적용 기록에 합치지 않았으며 추후 머지 전 대조한다. 예시 계단 40m·속도 1m/s·승차/닫힘/열림/하차 1/2/3/4초와 예상 대기 21/22초는 합성 회귀 검사값이고 실제 학교/운영 기본값이 아니다. 기존 조사만 한 상태의 기록은 당시 이력으로 보존한다.

### 복수 그룹·구간 선택 연결 (2026-11-29)

**사용자 결정·임시가정.** #128 이후 다음 단계 진행 승인에 따라 `ElevatorNetwork`, `SegmentedJourneyPlan`, `CampusElevatorSimulation` 네트워크 생성자와 공유 `GroupElevatorSimulation.Session`을 연결했다. 적용 범위는 [복수 그룹 모델](../../apps/campusflow/docs/models/MULTI_GROUP_ELEVATOR_MODEL.md)이다. 명시적 그룹 소유·동일 실행 시작 시각·명시적 출입층/실외 WALK 경로·구간별 고정 선택은 프로젝트 입력 계약이며 실제 학교 그룹/출입구/제어기 대응을 확정하지 않는다. 이전 선택 비용식과 실제 시간의 분리를 유지한다. 사용자 승인 대화 및 해당 코드/검사/모델 문서가 기록이며 확인일은 2026-11-29, 별도 외부 원문 URL은 없다.

기존 ELEV-SIM-01의 시간표와 사건 운행 연결, ELEV-SIM-05~06의 배차/차량 상태 분리 개념을 여러 명시적 그룹의 공통 큐로 확장했다. 새 문헌·외부 코드/수치·의존성을 추가하지 않았다. 합성 예시의 두 그룹·정원 각 1명·8m 주행·1m/s·각 서비스 1초/11초·실외 보행 5초와 31/61/131초 결과는 회귀 검사 입력/결과다. 실측이나 현장 정확도 검증값이 아니다. 단일 선택기의 WALK 접근/한 번 승차/WALK 이탈 범위는 유지하고 여러 구간을 조립한다. 모든 출입구/그룹 조합의 전역 최적 경로나 학교 전수 실행을 구현했다고 확대하지 않는다. 별도 한국 자료 연구 worktree와 다른 작업자의 출처 변경 대조는 여전히 별도 후속이다.

### 학교 그래프·시간표 자동 계획 적용 (2026-11-29)

**사용자 결정·임시가정.** #129 이후 진행 요청과 별도 시나리오 필요성에 대한 확인에 따라 추가 CSV 없이 기존 등록 그래프/시간표와 명시적 그룹·선택 설정을 받는 `CampusJourneyPlanner`를 연결했다. [자동 계획 계약](../../apps/campusflow/docs/models/CAMPUS_JOURNEY_PLANNER.md)을 따른다. 유일한 외부 WALK 연결층을 모델 출입층으로 사용하고 모호할 때 명시를 요구하는 규칙, 그룹 간 같은 계단 가중치로 비용/동률 비교, 미활성 건물의 내부 계단 대체 경로, 명시적 출발 여유로부터 계획 출발 계산은 프로젝트 입력/생성 정책이다. 실제 출입구/제어 그룹의 확인이나 문헌 공식의 복제를 뜻하지 않는다. 사용자 승인 대화와 해당 코드/문서/검사가 기록이며 확인일은 2026-11-29, 별도 외부 원문 URL은 없다.

`CampusJourneyPlannerDataCheck`는 저장소 CSV의 합성 학생 8,826명/활성 호기 13대를 로딩하고 동일 stop 집합 8개 검증용 그룹·초기 1층·시작 0초·서비스 각 1초·가중치 1·예상 대기 30초·출발 여유 600초를 검사에만 명시한다. 수업 이동 52,007건 완료/승차 14,763건/6요일 1,734시점 인원·차량 큐/객실·정원 보존은 이 고정 설정의 연결 결과이며 해당 수치를 운영 기본값·현장 정확도/선택률·모든 설정의 성능으로 승격하지 않는다. 학교 개별 건축물대장과 실제 정차층/내부 면적은 여전히 미확보/별도 확인이며 운영 CSV의 가정을 변경하지 않았다. 새 외부 자료·의존성은 추가하지 않았고 한국 선택 자료 및 병목/면적 추가 조사는 별도 연구 worktree로 보존한다.

### 보행 처리율·실제 엘리베이터 공통 시간축 연결 (2026-11-29, #131)

**사용자 결정·임시가정.** #132 재리뷰 이후 진행 요청으로 기존 `WalkScenario` 처리율 점 대기와 실제 네트워크 운행을 `CampusElevatorSimulation`의 선택적 생성자에 연결했다. 적용 계약은 [공통 시간축](../../apps/campusflow/docs/models/WALK_ELEVATOR_TIMELINE.md)이다. 기존 WALK 양방향 공유 FCFS 진입 규칙, 초 단위 간격 `60/명당분용량`, 미지정/0 처리율을 미정으로 다루는 정책을 유지한다. 요청 ID 동률·원인 사건 이후의 후속 요청·정확한 초 경계 조회는 프로젝트 규칙이며 새로운 문헌 공식/학교 제어 정책을 복제한 것이 아니다. 사용자 승인 대화와 관련 코드/문서가 기록이며 확인일은 2026-11-29다.

기존 4절 보행 문헌의 수요/처리율/밀도/대기 구분과 ELEV-SIM-01·05~06의 시간표·배차·차량 사건 분리 개념을 연결하되 새로운 외부 원문/수치/코드·의존성을 추가하지 않았다. 별도 병목/면적 조사 worktree는 미통합 상태로 보존한다. 접근 2m/10초 간격·출구 3m/20초 간격·호기2대/정원1/각 서비스1초의 18/38/58초 결과는 합성 회귀값이다. 학교 CSV 연결은 기존 `data/walk_scenario.csv`의 현장 미검증 폭/처리율과 기존 검사 가상 그룹/시간 입력을 사용했다. 이동52,007건·승차14,763건·1,740시점 보존은 이 고정 설정의 연결 결과이며 실제 폭/대기 공간/정차층/선택률·현장 정확도 검증으로 확대하지 않는다. 운영 CSV나 객실 면적 자료를 변경/확정하지 않았다.

### 객실 면적 제한 코드 적용 (2026-11-29, #131)

Peters Research의 공식 도움말 *How does Elevate calculate the number of people in an elevator?* ([원문](https://elevate-desktop.freshdesk.com/support/solutions/articles/203000003305-how-does-elevate-calculate-the-number-of-people-in-an-elevator-), 수정2025-08-06), *Capacity factor by area* ([원문](https://elevate-desktop.freshdesk.com/support/solutions/articles/203000003236-capacity-factor-by-area), 수정2025-08-06), *Car area* ([원문](https://elevate-desktop.freshdesk.com/support/solutions/articles/203000003183-car-area), 수정2025-04-02)의 공개 공식 본문을 2026-11-29 조사에서 확인했다. 객실 바닥면적·1인 면적·면적 점유 한도를 질량/등록 사양과 구분하고 다음 승객이 한도를 넘으면 탑승시키지 않는 개념을 참고했다. 제품 기본 수치·사무실 관측 사례·계산용 평균 부하율을 학교 기본값이나 매 운행의 강제 점유 목표로 채택하지 않았다. 표준 전문 직접 확인과 구분한다.

**문헌 참고/사용자 결정·임시가정.** `ElevatorAreaLimit`·선택적 `ElevatorRunSettings` 입력·단일 호기의 모든 정원 판단·그룹 배차 분모·스냅샷에 적용했다. 계약은 [면적 제한](../../apps/campusflow/docs/models/ELEVATOR_AREA_LIMIT.md)이다. 동일 1인 면적의 `min(등록 정원, floor(사용 가능 면적×허용 비율/1인 면적))`, 10진수 경계 계산, 유효0 거부·미적용null/NaN·면적설정별 근거 기록은 프로젝트 정책이다. 새 외부 라이브러리를 도입하지 않았다.

초기 코어 구현 시점의 조사 JSON에는 객실 내부 면적 열이 없었고 학교 적용을 보류했다. 이후 아래 재게시 치수와 명시적 시나리오를 연결했다. 등록5명/합성 면적1㎡/1인0.4㎡/허용80%의 유효2명·14/15/37초 하차는 합성 회귀 예시이며 학교 실측값이 아니다. 기존 한국/병목·면적 전체 조사 문서의 다른 작업자 출처 대조/통합은 별도 후속이다. 추후 연구 기록을 합칠 때 이 코드 적용 기록과 서지를 중복 집계하지 않는다.

### 인증키 발급 없는 조회 경로 추가 확인 (2026-11-29)

| 자료·제공자·기준일 | 확인 범위·적용 | 근거 상태·한계 |
|---|---|---|
| 시설관리 위키, [승강기 정보 조회](https://fmwiki.co.kr/elevator/index.php), 발행일 미확인, 결과 조회시각 2026-11-29 | [공과대학 5038697](https://fmwiki.co.kr/elevator/index.php?no=5038697) 등 기존 20대 모두의 고유번호·학교명·설치위치를 기존 조사 JSON과 대조하고 카 폭(mm)/안길이(mm)·문 폭/높이를 확인했다. [보관 JSON](../../apps/campusflow/data/research/elevator_cabin_dimensions_republished_2026-11-29.json)은 선택 필드·개별 URL·조회시각·파생 면적을 보존한다. 활성 13대의 면적을 `data/elevator_area_scenario.csv`에 호기별로 연결했다. | **공단 API를 출처로 표기한 제3자 재게시**. 공단 원본 개별 응답 직접 확인/실측과 구분한다. 표시 단위 mm와 직사각형 면적을 사용했으며 내부 유효 면적의 정의·제외 영역은 미확인이다. 관리주체/점검자 연락정보나 전체 검사 이력은 보관 JSON에 포함하지 않는다. |
| 한국승강기안전공단, [건물별승강기제원정보 조회 서비스](https://www.data.go.kr/data/15151220/openapi.do), 등록 2025-11-04/수정 2025-11-06, 확인 2026-11-29 | 공식 안내는 카 폭/안길이와 출입구 폭/높이를 제공한다고 명시한다. | 서비스 메타데이터만 확인했다. 인증키가 필요한 공식 API를 호출하거나 로컬 .env/비밀값을 읽지 않았다. 위키 재게시 값을 공식 원본 응답으로 표시하지 않는다. |
| 국가승강기정보센터/공단, [공개 조회](https://www.elevator.go.kr/opn/MainPage.do), 게시일 미확인, 확인 2026-11-29 | 공개 HTML과 해당 페이지의 제원 호출 `elvtrSpec2`에서 공과대학 호기의 하중/정원/속도 3개 응답을 확인했다. | 이 공개 호출에는 카 치수가 없었다. 다른 공식 서비스의 치수 부재로 확대하지 않는다. 브라우저 캡처 대신 공개 HTTP 응답을 확인한 조사다. |
| Peters Research, [인원 계산 도움말](https://elevate-desktop.freshdesk.com/support/solutions/articles/203000003305-how-does-elevate-calculate-the-number-of-people-in-an-elevator-)·[면적 상한 도움말](https://elevate-desktop.freshdesk.com/support/solutions/articles/203000003236-capacity-factor-by-area), 수정 2025-08-06, 재확인 2026-11-29 | 0.21㎡/명은 유럽 사무실용 제품 기본값이며 지역·건물 유형별 조정이 필요하다는 설명을 확인했다. 계산용 평균 80%와 매 순간의 탑승 상한을 구분한다. | **문헌/제품 참고**. 이번 CSV의 0.21㎡/명은 비교에서 이어 사용한 프로젝트 임시가정이다. 한국 대학생/가방/학교 선호의 실측값이나 권장값으로 확정하지 않는다. |

**사용자 결정/임시가정과 적용 상태.** 사용자는 각 호기별 적용을 확인하고 작업 진행을 요청했으며, 후속으로 순간 면적 상한 **80%**를 선택했다. `폭×안길이/1,000,000`으로 계산한 직사각형 면적 전부를 사용 가능 면적으로 취급하는 가정과 1인0.21㎡를 각 CSV 행의 근거에 명시했다. `ElevatorAreaLoader → ElevatorAreaProfile → ElevatorAreaLimit.fromProfile → 각 호기의 실행 설정`으로 연결하며 합산 면적/그룹 공통 정원은 만들지 않는다. 본관1/인문사회관/산학협력관은 각각9명, 그 밖의 활성 호기는 각각10명이다. 80%는 사용자 선택의 **순간 상한**이며 문헌의 평균 부하율을 학교 실측 정책으로 옮긴 것이 아니다. 명시적으로 파일을 선택한 실행에만 적용하고 기존 등록 사양·활성 상태·평균 대기 GUI는 바꾸지 않는다. 계약과 값은 [학교 면적 시나리오](../../apps/campusflow/docs/models/SCHOOL_ELEVATOR_AREA_SCENARIO.md)에 있다. 별도 연구 worktree의 전체 문헌 대조/통합 보류는 유지한다.

## 6 코드에 들어간 수치와 근거가 부족한 가정

| 항목 | 현재 설정·정책 | 근거 상태 |
|---|---|---|
| 보행 속도 | 기본 1.3m/s | 코드 상수. 캠퍼스 실측·직접 인용 문헌 기록 부족 |
| 계단 한 층 이동 | 등가 거리 20m, 기본 속도에서 약 15초 | 이동시간을 맞추기 위한 추정. 실제 계단 길이가 20m라는 뜻이 아님 |
| 계단 용량 | 1개당 동시 점유 40명 | 실측 폭·시설 기준·문헌 수치 출처 부족. 명/분 처리율과 구분 |
| 계단 개수 | 본관 2, 나머지 기본 1로 집계 | 코드 주석의 주장만으로 모든 건물 실제 개수를 확인할 수 없음. **현장·도면 근거 부족** |
| 출발 분산 | 3분, 학번 기반 결정 | 관측 분포가 아닌 재현 가능한 행동 정책 |
| 수업 전 이동 기준 | 10분 기준과 실제 소요시간 역산 | 프로젝트 행동 규칙. 실제 학생 출발 행동 조사 없음 |
| 수업 후 체류 | 5분 | 프로젝트 가정. 현장 보정 없음 |
| 기존 점유율 단계 | 50%, 80% | 프로젝트 표시 기준. 보편적 안전·압사 위험 임계값이 아님 |
| 보도 `Link.capacity` | 0=미정 | 실제 통행 불가를 뜻하지 않음. 기존 점유율 병목 판정에서 제외 |
| 보행 시나리오 | 3m × 1명/m/s = 180명/분, 기본 시간창 1분 | 예시 가정. 양방향 공유, 선착순 진입. 현장 유효 폭·용량 측정 없음 |
| 합류 대기 | 다음 간선 진입 노드의 점 대기 | 줄 길이·주변 공간·뒤쪽 간선으로의 물리적 역류를 구현하지 않음 |
| 엘리베이터 시간 | 대기 30초, 문·승하차 8초, 층고 4m | 사용자 승인 임시값. 등록 사양에서 얻은 값이 아님 |
| 생활관·통학생 출발지 | 지도상 8곳·진입 5곳 균등 대용 | 관측 유입 비중 아님. 생활관 표시명 연결과 실제 배분 보정은 별개 |

상수는 [추출기](../../apps/campusflow/tools/extract.py), [시뮬레이션 엔진](../../apps/campusflow/src/campusflow/simulation/SimulationEngine.java), [기존 혼잡도 분석](../../apps/campusflow/src/campusflow/simulation/CongestionAnalyzer.java), [보행 설정](../../apps/campusflow/data/walk_scenario.csv)에 있다. 사용자 승인 여부와 경험적 타당성은 서로 다른 문제다.

`RouteFinder`의 Dijkstra 탐색, 선착순 처리, 최소제곱 적합은 코드·설계에서 확인되는 알고리즘이다. **원 논문이나 특정 교재를 직접 참고했다는 기록은 확보하지 못했다.** 출처 목록을 채우려고 고전 논문을 소급해 “참고한 자료”로 추가하지 않았다. 회귀 테스트와 `Verify`는 구현의 일관성을 확인하며, 가정값이 실제 캠퍼스를 재현한다는 검증은 아니다.

## 7 영상 인식과 데이터베이스 구현 자료

| 출처 | 용도 | 한계 |
|---|---|---|
| Google [MediaPipe Object Detector 공식 문서](https://developers.google.com/edge/mediapipe/solutions/vision/object_detector) | [영상 검출 설계](../../apps/vision/README.md), 탐지 결과·좌표·모델 사용 방식 | 이번 공식 문서 접근 확인. 객체 탐지와 사람 추적·출입 계수는 별도 기능 |
| Google [EfficientDet-Lite0 int8 v1 모델 파일](https://storage.googleapis.com/mediapipe-models/object_detector/efficientdet_lite0/int8/1/efficientdet_lite0.tflite) | 저장소의 사람 탐지 기준 모델 | [모델 설명](../../apps/vision/models/README.md)에 크기·SHA-256 보관. 파일 식별과 캠퍼스 인식 정확도 검증은 구분 |
| [PostgreSQL 18 연결 설정 공식 문서](https://www.postgresql.org/docs/18/runtime-config-connection.html) | [DB 설치 안내](../../apps/campusflow/docs/guides/POSTGRESQL_SETUP.md), 접속·수집 설정 | 운영 설정 참고. 시뮬레이터가 DB를 직접 조회한다는 증거가 아님 |
| Tailscale [빠른 시작](https://tailscale.com/docs/how-to/quickstart), [다운로드](https://tailscale.com/download) | 팀 장비 간 DB 접속 안내 | 네트워크 설치 자료. 데이터 정확도·서비스 가용성의 근거가 아님 |
| [DBeaver 공식 다운로드](https://dbeaver.io/download/) | [팀 DB 안내](../../apps/campusflow/docs/guides/POSTGRESQL_TEAM_GUIDE.md)의 접속 도구 | 도구 설치 출처 |

영상 모델은 EfficientDet-Lite0 int8 기준이며 기존 C270 실험 계획과 과거 요구사항 문서의 C920 표기가 서로 다르다. **2026-11-11 사용자가 C920 두 대를 이용한 3차원 출입 측정 방향을 지정했다.** 이는 장비·측정 방식의 요구이며 현장 검증 완료를 뜻하지 않는다. 문서 시점·목표 장비와 실제 측정 장비를 구분해야 한다. SSD MobileNetV2 같은 대안 검토를 이미 적용한 모델로 쓰지 않는다. 현재 자료만으로 교내 정확도·지속 FPS·추적 및 선 통과 계수·시뮬레이터 실시간 연동이 검증됐다고 말할 수 없다.

[CSV 수집 파이프라인](../../apps/campusflow/pipeline/README.md)은 검증·PostgreSQL 적재를 위한 별도 도구다. GUI의 CSV 입력 구조와 구분한다. 환경변수·비밀번호·장비 접속 주소는 출처 목록에 복사하지 않는다.

### C920 두 대의 3차원 측정 검토 2026년 11월 11일

다음 자료는 [스테레오 비전 설계](../../apps/vision/docs/ARCHITECTURE.md)에 참고했다. 전부 제공 기관의 공개 문서를 2026-11-11 확인했으며 실행 코드에는 아직 적용하지 않았다. OpenCV 문서는 4.13.0 기준이고 Logitech 페이지의 발행일은 확정하지 못했다.

| 자료와 제공 기관 | 참고 범위 | 확인 한계 |
|---|---|---|
| Logitech [C920 공식 사양](https://support.logi.com/hc/en-us/articles/360023307294-C920-Technical-Specifications) | USB/UVC·자동 초점·최대 1080p 30fps | 두 대 동시 성능·노출 동기화 보장 자료는 확보하지 못함 |
| OpenCV [보정과 3차원 복원](https://docs.opencv.org/4.13.0/d9/d0c/group__calib3d.html) | 내부·스테레오 보정, 대응점 삼각측량 | 함수 제공과 해당 출입구의 복원 정확도는 별개 |
| OpenCV [VideoCapture](https://docs.opencv.org/4.13.0/d8/dfe/classcv_1_1VideoCapture.html) | grab/retrieve로 다중 카메라 프레임 시차 감소 | 하드웨어 동시 노출이나 호스트 수신 시각의 정확한 촬영 시각 보장 아님 |
| OpenCV [ArUco 마커 검출](https://docs.opencv.org/4.13.0/d5/dae/tutorial_aruco_detection.html) | 실측 마커와 보정값 기반 자세 추정 | 문틀 위치 등록에 사용하는 것은 프로젝트 제안. 일반적인 문 자동 인식 검증 아님 |
| OpenCV [StereoSGBM](https://docs.opencv.org/4.13.0/d2/d85/classcv_1_1StereoSGBM.html) | 조밀한 깊이 영상 후보 | 채택·설치 각도 적합성·처리 성능 미검증 |
| Google [Pose Landmarker](https://developers.google.com/edge/mediapipe/solutions/vision/pose_landmarker) | 두 영상의 신체 대응점 후보와 신체 좌표 정의 | 모델 추가 미결정. 신체 중심 3차원 좌표가 문 기준 월드 위치를 곧바로 제공하는 것은 아님 |

문 통과면·중립 구간·상태 전이·불확실 관측 보류는 설계 제안이다. 보완 설계의 잠정 허용 오차·모델 선정은 현장 검증 전이며, 설치 간격·실제 처리 장치는 미확정이다. 문 자동 인식이나 Pi 4 성능을 확인된 사실로 취급하지 않는다.

### 3차원 측정 모델과 검증 설계 보완

2026-11-11 사용자가 비상업용 모델도 허용하며 구현·검증·수정에 사용할 설계 보완을 요청했다. 아래는 제공자 원문을 확인한 **설계 참고/선정**이며 모델 다운로드·패키지 설치·측정 완료가 아니다. 상세 설계는 [모델 선정](../../apps/vision/docs/MODEL_SELECTION.md), [구현 명세](../../apps/vision/docs/IMPLEMENTATION_SPEC.md), [검증 계획](../../apps/vision/docs/VALIDATION_PLAN.md)에 있다.

| 출처와 제공자 | 적용 범위 | 확인 수준과 한계 |
|---|---|---|
| OpenMMLab [RTMPose 설명](https://github.com/open-mmlab/mmpose/blob/main/projects/rtmpose/README.md), [MMPose 조건](https://github.com/open-mmlab/mmpose/blob/main/LICENSE) | 다중 사람 2D 관절 기본 후보 | 코드 Apache-2.0 확인. 공식 벤치마크를 C920 두 스트림의 성능으로 전용하지 않음 |
| Tau-J [RTMLib](https://github.com/Tau-J/rtmlib), [Body 모델 설정](https://github.com/Tau-J/rtmlib/blob/main/rtmlib/tools/solution/body.py), [코드 조건](https://github.com/Tau-J/rtmlib/blob/main/LICENSE) | YOLOX-m HumanArt + RTMPose-m balanced 및 경량 비교 모델 식별 | 코드 Apache-2.0, 공식 배포 URL 확인. 실제 ONNX 파일의 조건·SHA-256·리비전은 미확인 |
| Megvii [YOLOX 조건](https://github.com/Megvii-BaseDetection/YOLOX/blob/main/LICENSE) | 사람 검출기 원 코드의 조건 확인 | Apache-2.0. 모든 학습 데이터/파생 체크포인트의 조건까지 자동 확정하지 않음 |
| FoundationVision [ByteTrack 원 구현](https://github.com/FoundationVision/ByteTrack), [조건](https://github.com/FoundationVision/ByteTrack/blob/main/LICENSE) | 카메라별 로컬 추적 기본 후보 | 원 코드 MIT 확인. 카메라 간 동일 인물 대응이나 현장 ID 정확도 보장은 아님 |
| IDEA-Research [Grounding DINO](https://github.com/IDEA-Research/GroundingDINO), [tiny 모델 카드](https://huggingface.co/IDEA-Research/grounding-dino-tiny), [코드 조건](https://github.com/IDEA-Research/GroundingDINO/blob/main/LICENSE) | 텍스트 기반 문 후보 제안 | 코드/카드 Apache-2.0 표기. 문틀 3D 모서리·문 방향을 직접 확정하는 모델은 아님 |
| Meta [SAM 2](https://github.com/facebookresearch/sam2), 공식 README의 License 절 | 문 영역 보완 후보 | 공식 코드·체크포인트 Apache-2.0 명시 확인. 분할 경계가 물리 문틀 대응점이라는 보장은 없음 |
| NVIDIA [FoundationStereo](https://github.com/NVlabs/FoundationStereo), [사용 조건](https://github.com/NVlabs/FoundationStereo/blob/master/LICENSE) | 선택적 스테레오 깊이 비교 | 2025 연구·공개 구현. 조건은 비상업 연구 목적 한정. 정렬된 좌우 영상·내부 파라미터·기선 요구 확인. 다운로드 파일별 조건·현장 성능 미검증 |
| Ultralytics [YOLO11](https://docs.ultralytics.com/models/yolo11/), [추적 문서](https://docs.ultralytics.com/modes/track/), [제공자 조건 안내](https://www.ultralytics.com/license) | pose/추적 대안 검토와 기본 선정 제외 이유 | 제공자가 AGPL-3.0 또는 Enterprise 조건 안내. 사용자 비상업 허용을 코드 공개 승인으로 확대하지 않음 |

전부 2026-11-11 확인했다. 구현 명세의 비용 가중치·골반 대표점·품질 보류·파일 계약과 검증 계획의 20ms·5cm·98% 등은 **프로젝트의 초기 설계/목표 제안**이다. 논문에서 도출된 캠퍼스 검증값이나 달성 결과로 인용하지 않는다.

[로컬 3D 설명 화면](../../apps/vision/docs/overview.html)은 위 설계를 설명하기 위해 직접 만든 가상 좌표·투영·궤적·상태 전이 예시다. 카메라 입력·사람/깊이 모델·실제 관절 복원은 실행하지 않으며, 모든 공간 크기와 궤적·시간·초기 인원은 설명용 가정이다. 문 앞 되돌아감·가림·양방향 통과를 비교할 수 있지만 장비 정확도나 모델 성능 검증 자료로 사용하지 않는다.

사용자 요청으로 문틀 양옆·위쪽 벽과 벽 투명 표시를 추가했다. 벽 두께·높이·개구부는 직접 설정한 설명용 도형이며 실제 건물 치수나 광학 시뮬레이션 결과가 아니다. 3D 시점과 양쪽 가상 투영의 가림 표시를 보완하며, 벽 표시 옵션은 기존 예시 계수 결과를 바꾸지 않는다.

### Raspberry Pi 5 8GB 라이브 목표 확인

2026-11-11 사용자가 Raspberry Pi 5 8GB를 사용할 것이라고 확인했다. 가속기 보유 여부는 미확인이다. 최종 목표를 Pi 5 단독 라이브로 두고 경량 YOLOX-tiny + RTMPose-s 프로필을 첫 시험으로 정했다. 이것은 설계 판단이며 실측 성능 보장이 아니다.

- Raspberry Pi 공식 [Pi 5 제품 사양](https://www.raspberrypi.com/products/raspberry-pi-5/) — 장치의 CPU·메모리·I/O와 냉각/전원 안내 확인. 2026-11-11 접근. 사양만으로 이 두 스트림 파이프라인의 FPS를 계산하지 않음.
- ONNX Runtime 공식 [Raspberry Pi 배포 예제](https://onnxruntime.ai/docs/tutorials/iot-edge/rasp-pi-cv.html)와 [추론 빌드 안내](https://onnxruntime.ai/docs/build/inferencing.html) — Raspberry Pi/ARM 실행 경로의 근거. 예제 모델의 실행 가능성을 현재 모델 조합의 실시간 성능으로 확대하지 않음. 2026-11-11 확인.
- Raspberry Pi 공식 [AI HAT 문서](https://www.raspberrypi.com/documentation/accessories/ai-hat-plus.html) — Pi 5의 Hailo 가속기와 지원 워크로드 설명. 가속기는 선택지이며 보유·모든 선정 모델의 호환·동시 FPS를 확인한 것은 아님. 2026-11-11 확인.

기존 문서의 Pi 4 가능성은 과거 검토이며 현재 사용자 장치와 구분한다. 10쌍/s 목표는 자체 초기 시험 제안이다. Grounding DINO/SAM은 초기 설정, FoundationStereo는 PC 오프라인 비교로 분리한다. 실제 Pi의 지속 처리율·발열·전원·USB 유실·복수 인물 정확도는 아직 미검증이다.

### RTMO는 교체 확정 없이 비교 후보로 검토

2026-11-11 사용자가 RTMO를 제안하고 “고려만” 하도록 지정했다. 기본 모델 교체·설치·벤치마크는 수행하지 않았다. [모델 선정 문서](../../apps/vision/docs/MODEL_SELECTION.md)에 비교 후보로만 기록했다.

- Peng Lu 외, [RTMO 논문 서지·초록](https://arxiv.org/abs/2312.07526): 2023 최초 제출, 2024 개정·CVPR 2024 채택 표기 확인. 별도 검출기 없는 다중 인물 포즈 구조의 근거이며 이번에는 논문 전체를 재현하거나 평가하지 않았다.
- OpenMMLab [RTMO 공식 README](https://github.com/open-mmlab/mmpose/blob/main/projects/rtmo/README.md): RTMO-t body7 416×416와 RTMO-s body7 640×640의 ONNX 배포 링크·COCO 지표, 지연 측정이 V100 GPU/ONNX Runtime이라는 조건 확인. Pi 5의 속도 근거로 전용하지 않는다.
- Tau-J [RTMLib Body 설정](https://github.com/Tau-J/rtmlib/blob/main/rtmlib/tools/solution/body.py)과 [RTMO 어댑터](https://github.com/Tau-J/rtmlib/blob/main/rtmlib/tools/pose_estimation/rtmo.py): 원문 코드 확인. 공개 호출이 관절·관절 점수만 반환하고 내부 검출 박스·점수를 추적기로 전달하려면 어댑터 보완이 필요함을 확인했다.

확인일은 모두 2026-11-11이다. 복수 인물에 유리할 가능성과 비교 순서는 프로젝트 판단이며, 현장 골반 정확도·Pi FPS·실제 파일 조건/해시는 미검증이다.

### Pi 저장 장치 용량 검토

2026-11-11 공식 [시작 안내](https://www.raspberrypi.com/documentation/computers/getting-started.html)와 [Raspberry Pi SD 카드 안내](https://www.raspberrypi.com/products/sd-cards/)를 확인했다. 공식 OS 권장 용량과 프로젝트 저장 예산은 구분한다. 공식 안내는 Raspberry Pi OS용 32GB 이상, Lite용 16GB 이상을 권장하며 공식 카드 제품은 A2 등급과 32/64/128GB 구성을 안내한다.

현재 프로젝트의 제안은 원본 영상 미보관 위주이면 64GB, 개발·모델 비교·짧은 시험 영상까지 저장하면 128GB다. OS·개발 환경·경량 모델·캐시에 15~30GB를 잡는 것은 계획 여유분이며 설치 실측값이 아니다. 프레임/관절 로그는 이벤트만 저장하는 것보다 커질 수 있으므로 보존 기간·회전 정책을 별도 설정해야 한다.

영상 저장량 예시: 카메라당 압축 비트레이트를 4~8Mbps로 가정하면 두 대 합계 3.6~7.2GB/시간이다(`총 Mbps × 3600 / 8 / 1000`, 십진 GB). 해상도만으로 실제 저장량을 확정할 수 없고 비트레이트·코덱·가변률·오디오·컨테이너에 따라 달라진다. MJPEG/무압축을 이 계산으로 취급하지 않는다. 장시간 보관은 SD 용량만 늘리기보다 외부 SSD 저장을 별도 검토하는 제안이다.

### 비전 설계 재검토

2026-11-11 [비전 검토 기록](../../apps/vision/docs/REVIEW.md)을 추가했다. RTMLib [Body](https://github.com/Tau-J/rtmlib/blob/main/rtmlib/tools/solution/body.py)·[RTMO 어댑터](https://github.com/Tau-J/rtmlib/blob/main/rtmlib/tools/pose_estimation/rtmo.py)와 OpenCV [VideoCapture](https://docs.opencv.org/4.13.0/d8/dfe/classcv_1_1VideoCapture.html) 원문을 재확인했다. 공개 호출의 박스/검출 점수 전달과 검출 없음 계약, grab/retrieve의 시간 차 감소 범위를 검토했으며 실행 재현은 하지 않았다.

10Hz의 3회 관측 간격 0.2초, 한 쌍 누락 시 공백 0.2초, 가상 조건의 문 양측 관측 길이 약 0.45m 및 순차 작업자 처리 예산 100ms/쌍은 자체 산술 검토다. 실측 설치 범위·Pi 처리 속도·논문 권장값이 아니다. 설명 HTML의 30Hz 정답 궤적과 실제 관측 검증을 구분하며, RTMO는 고려 단계로 유지한다.

### 비전 기본 런타임 구현과 노캠 검증 2026년 11월 15일

`vision/campusvision/`에 기본 경로를 구현했다. 공식 배포 [YOLOX-tiny HumanArt ZIP](https://download.openmmlab.com/mmpose/v1/projects/rtmposev1/onnx_sdk/yolox_tiny_8xb8-300e_humanart-6f3252f9.zip)과 [RTMPose-s body7 ZIP](https://download.openmmlab.com/mmpose/v1/projects/rtmposev1/onnx_sdk/rtmpose-s_simcc-body7_pt-body7_420e-256x192-acd4a1ef_20230504.zip)을 실제 내려받아 ONNX/ZIP SHA-256을 `models.py`에 고정했다. 로컬 manifest의 가중치 조건은 미확인 상태로 유지한다. Python 패키지 설치 메타데이터에서 RTMLib 0.0.16 Apache-2.0, Supervision 0.27.0.post2 MIT, ONNX Runtime 1.23.2 MIT 표기를 확인했다.

- Tau-J [RTMLib YOLOX](https://github.com/Tau-J/rtmlib/blob/main/rtmlib/tools/object_detection/yolox.py)·[RTMPose](https://github.com/Tau-J/rtmlib/blob/main/rtmlib/tools/pose_estimation/rtmpose.py): 전처리·포즈 호출/좌표 계약에 사용했다. 실제 검출 신뢰도를 ByteTrack에 보존하기 위해 검출 해독 어댑터를 작성했고, 빈 박스에서 전신 포즈를 호출하지 않도록 했다.
- Roboflow [Supervision 0.27.0.post2 ByteTrack](https://github.com/roboflow/supervision/blob/0.27.0.post2/supervision/tracker/byte_tracker/core.py): 카메라별 추적 인스턴스와 원 검출 인덱스를 유지하는 실제 실행 경로다. 원 ByteTrack 직접 포팅이라는 초기 제안을 이 MIT 배포 구현으로 구체화했다.
- 기존 OpenCV 보정/삼각측량·VideoCapture 자료: 가상/실제 공통 `Rig`, 카메라 수집, 생성 체커보드 이미지의 보정 경로에 적용했다. 단조 수신 시각과 offset을 보존하며 노출 동기화를 검증한 것으로 표시하지 않는다.
- OpenCV [4.12.0 공개 샘플 이미지](https://raw.githubusercontent.com/opencv/opencv/4.12.0/samples/data/messi5.jpg): 모델이 실제 이미지에서 검출·17관절 출력을 만드는 API 연결 시험에만 사용했다. 정답 주석이 없어 탐지 수·점수를 정확도라고 해석하지 않는다. 샘플 파일은 로컬 ignored 폴더에만 있고 재배포하지 않는다.

사용자 요청으로 합성 사람 관절을 두 2D 시점에 투영한 뒤 같은 추적·대응·삼각측량·집계 코어로 재구성하는 시험을 추가했다. 서로 다른 높이의 통제된 2/4/6명 장면과 구분 근거가 없는 별도 장면을 나눴다. 이 결과는 실제 동시 측정 가능 인원·Pi FPS·카메라 성능의 근거가 아니다. 생성 체커보드도 이미지 처리/보정 논리 시험이며 실제 인쇄판이나 C920의 오차를 측정한 것이 아니다.

SQLite 트랜잭션·유한 큐·로그 회전·이벤트 일대일 평가는 프로젝트 구현이며, 검증 기록은 [TEST_RESULTS](../../apps/vision/docs/TEST_RESULTS.md), 실행 범위는 [RUNBOOK](../../apps/vision/docs/RUNBOOK.md)에 있다. 자동 문 제안·선택적 깊이 모델·외부 DB 전송과 실제 장비 검증은 후속 범위다.

## 8 최근 건물 층수 조사와 아직 쓰지 않은 자료





다음은 최근 대화에서 조사한 자료다. 위 기준 커밋의 건물·층 CSV를 이 자료로 바꾼 상태가 아니다. 모든 건물의 공적 장부를 확보한 것으로 설명하면 안 된다.

| 자료 | 확인할 수 있는 것 | 확정할 수 없는 것 |
|---|---|---|
| 학교 [원화관 1층 116호 영상연기스튜디오 안내](https://ia.sunmoon.ac.kr/ia/na/ntt/selectNttInfo.do?mi=43853&nttSn=1306943), 2024-05-13 | 학교가 1층 116호를 안내한 기록 | 건물 전체 층수·현재 모든 공간의 운영 현황. “원화관에는 1층·1xx호가 없다”는 단정은 이 자료와 맞지 않음 |
| 학교 [시설 안내](https://sisul.sunmoon.ac.kr/Page/Facilities/Apply_view.aspx?scode=H&seq=8&sgubun=A), [시설 공지](https://sisul.sunmoon.ac.kr/Page/Community/Notice_view.aspx?no=10) | 원화관 일부 호실·층 표기 대조 | 승강기 등록층과 강의실 호수의 완전한 변환표 |
| 학교 [연혁](https://festival.sunmoon.ac.kr/sub_0202.php) | 본관 지상 12층 준공 기록 | 현재 층별 수업·종교시설·출입 권한. 사용자가 말한 상부 종교시설의 정확한 층 경계는 **미확인** |
| 학교 제공 [2006년 원화관 준공 보도자료의 뉴스와이어 배포본](https://www.newswire.co.kr/newsRead.php?no=186396) | 준공 당시 지상 7층 기록 | 현행 건축물대장이나 현재 모든 층의 용도. 학교 도메인 원문은 아니므로 발행 주체와 호스팅을 구분 |
| 학교 [도서관 이용 안내](https://kli.sunmoon.ac.kr/new/web/page3-6.asp) | 안내에 적힌 일부 층의 이용 시설 | 표에 없는 층의 부재·건물 최고층·현행 모든 시설 확정 |
| 공공데이터포털 [국토교통부 건축HUB 건축물대장정보 서비스](https://www.data.go.kr/data/15134735/openapi.do), 건축HUB [표제부](https://www.hub.go.kr/portal/opn/tyb/idx-bdrg-ttlldr.do)·[층별개요](https://www.hub.go.kr/portal/opn/tyb/idx-bdrg-flr.do) | 건물 층수·층별 용도를 조회할 수 있는 공적 데이터 경로 | **서비스 안내만 확인. 캠퍼스 개별 장부 응답은 아직 확보하지 않음.** 인증키·주소/지번 대응 후 실제 레코드를 받아야 함 |

본관 12층, 승강기 등록 12층, 앱 수업용 층 목록은 서로 다른 범위를 표현한다. 기숙사는 이번 모델에서 출입 노드로만 쓰므로 내부 층 데이터를 추가할 필요가 없다.

## LLM 자연어 질의응답 도입 계획의 근거

- 자료명: 지도교수의 팀별 LLM 서비스 활용 아이디어 제안과 API 키 지원 안내. 제공자는 지도교수이며 성명·원문 발송일·공개 URL은 미확인이다.
- 확인 범위와 시점: 2026-11-11 사용자가 대화로 전달한 안내와 API 키 제공 예정 설명을 확인했다. 원본 메일·학교 API 명세·서비스 제공처는 직접 확인하지 않았다.
- 적용 문서: [질의응답 사용 계획](../../apps/campusflow/docs/requirements/LLM_QA_USAGE_PLAN.md), [공유용 Word](../../apps/campusflow/docs/report/CampusFlow_LLM_QA_사용계획_20261111.docx).
- 적용 범위: 자연어로 요일·시각·건물을 질의하고 시뮬레이션 결과를 요약하는 기능 제안에 사용했다. 기존 엔진 조회와 별도로 LLM이 계산 수치를 생성하지 않도록 계획했다.
- 근거 상태와 한계: 사용자 전달 제안과 개발 계획이다. 실제 API 연결·성능·비용·정확도 검증을 완료한 근거가 아니다. 약 4주 일정, 평가 질문 약 100개와 조건 해석 95% 목표는 제안값이며 실측 결과가 아니다. 모델·주소·인증 방식·한도는 API 제공 시 확인한다.
- 사용자 편집 결정: 문서 제목 아래 팀·이름·작성일과 프로젝트 주제 표기는 삭제했다. 문서 본문의 사용·구현 계획은 유지했다.

## 9 문 후보 자동 탐지 구현 추가 (2026-11-15)

- 자료: IDEA Research 제공 `IDEA-Research/grounding-dino-tiny` [모델 카드](https://huggingface.co/IDEA-Research/grounding-dino-tiny/blob/a2bb814dd30d776dcf7e30523b00659f4f141c71/README.md), 리비전 `a2bb814dd30d776dcf7e30523b00659f4f141c71`. 원 논문은 Liu 외, 2023 공개/2024 ECCV이며 배포 체크포인트 자체 발행일은 미확인이다. 확인일 2026-11-15. 원문 모델 카드·저장소 API 파일 메타데이터를 확인하고 실제 safetensors 689,359,096바이트를 내려받았다. SHA-256은 `1a2412ef99bd74bcd3c2a246fa1e48581f8889a1300c9051974741314fc042f3`로 고정했다. 로컬 가중치는 Git 제외 `vision/models/door/`에 보관한다.
- 자료: Hugging Face [Transformers 4.57.3 Grounding DINO 공식 문서](https://huggingface.co/docs/transformers/v4.57.3/en/model_doc/grounding-dino), 제공 Hugging Face, 버전 4.57.3, 페이지 발행일 미확인. 확인일 2026-11-15. 원문을 확인하여 `AutoProcessor`·`AutoModelForZeroShotObjectDetection`·박스 후처리를 `apps/vision/campusvision/door_detection.py`에 적용했다. 실제 설치는 PyTorch 2.9.1 CPU, torchvision 0.24.1 CPU, Transformers 4.57.3이며 PC 초기 설정 선택 의존성이다.
- 적용: `door-model`의 고정 리비전 다운로드/해시, `detect-door`의 문 후보, `accept-door`의 승인/기하 재검사와 모델·보정·입력 식별 기록. 프롬프트는 `a door. a doorway. a door frame.`이다. [자동 문 설정](../../apps/vision/docs/AUTO_DOOR.md)을 따른다.
- 프로젝트 설계/임시가정: 문 ROI에서 OpenCV Canny/윤곽 사각형을 찾고 좌우 에피폴라·삼각측량·평면·직각·크기를 검사한다. 직립/가시 사각형 가정, 0.3/0.25 검출 임계값, 기하 오차·폭/높이 한도는 첫 실험 설정이며 논문 권장값이나 현장 검증값이 아니다. 검출 박스 모서리를 물리 대응점으로 간주하지 않는다. 같은 고정 문틀인지는 운영자가 확인해야 한다.
- 확인 범위: 가상 문 이미지 두 장에 실제 모델 추론을 수행하고 기하 유효 후보 1개를 얻었다. 후보 기반 문 설정으로 합성 사람 입력을 재생하여 IN 1 / OUT 0을 확인했다. 원 이미지·결과는 Git 제외 `vision/local/auto-door-fixture`, `vision/output/auto-door-model-smoke`, `vision/output/door-model-replay`에 보관한다. 통제된 생성 이미지의 기능 시험이며 실제 문 탐지 정확도·Pi 처리율 평가가 아니다.
- 한계: 모델 카드의 Apache-2.0 표기와 프로젝트 사용 조건 검토 완료를 구분하여 `unverified_checkpoint`를 유지한다. SAM 2.1은 아직 구현/다운로드하지 않았다. 후보 승인과 보정 내부 적합은 실측 기하·노출 동기화 검증을 대신하지 않는다.

## 10 모호한 근거를 보완할 순서

1. 보관 엑셀의 공식 게시 URL 또는 수령 경위·기준일·원본 파일 식별자를 남긴다. 특히 재적·성적 집계와 생활관 정원의 기준을 명확히 한다.
2. 생활관 동별 정원과 지도 위치 연결을 별도 검토한다. 표시명 근거의 강약을 보존하고, 균등 출발 대용이 남아 있음을 해결 전까지 명시한다.
3. 실제 폭·계단 개수·보행/계단 시간·교문별 유입량·엘리베이터 시간을 확보한다. 그전에는 시나리오 가정값으로 표시한다.
4. 논문 3편의 원문 결과와 기존 요약을 대조한다. 각 논문의 실험 수치를 앱 설정의 검증값으로 확대하지 않는다.
5. 당시 VWorld 대응점 원자료와 적합 결과를 재현할 수 있게 보관한다. API 비밀키는 포함하지 않는다.
6. 건축물대장 실제 응답을 확보한 뒤 건물·층·현재 이용 용도를 대조한다. 장부의 법적 용도와 학생의 실제 접근 가능성도 구분한다.

보관 회의록·요구사항은 프로젝트 결정의 내부 기록이다. 외부 원천 자료를 대신하지 않으며, 과거 인원·테스트 수·장비명과 현재 구현이 다르면 작성 시점을 함께 확인한다. 관련 기록은 [아키텍처](../../apps/campusflow/docs/architecture/ARCHITECTURE.md), [결함 이력](../quality/DEFECTS.md), [요구사항](../../apps/campusflow/docs/requirements/REQUIREMENTS.md)에 연결되어 있다.

## MySQL 공용 DB 운영 문서 근거 갱신 (2026-11-23)

MySQL 관리자·팀원 가이드의 적용 경로는 `apps/campusflow/docs/guides/POSTGRESQL_SETUP.md`와 `POSTGRESQL_TEAM_GUIDE.md`다. 기존 경로에서 내용을 MySQL로 갱신했다. 다음 공식 원문은 2026-11-21~23 작업에서 확인했으며 게시일·문서별 갱신일은 미확인이다.

| 제공 기관·자료 | 적용 내용 | 범위와 한계 |
|---|---|---|
| Oracle MySQL 8.0 Reference Manual, [Windows root 비밀번호 복구](https://dev.mysql.com/doc/refman/8.0/en/resetting-permissions.html) | init-file 복구·정상 서비스 복귀 | 계정 복구 절차. 서버 비밀번호와 실제 복구 파일은 기록하지 않음 |
| Oracle MySQL 8.0 Reference Manual, [계정·권한](https://dev.mysql.com/doc/refman/8.0/en/creating-accounts.html) | user@host·CREATE USER·SELECT 권한 | MySQL 권한 문법. 각 팀원 서버 접속 성공은 사용자 확인 자료 |
| Oracle MySQL 8.0 Reference Manual, [수신 주소](https://dev.mysql.com/doc/refman/8.0/en/server-system-variables.html#sysvar_bind_address) | 원격 접속과 수신 인터페이스 | 특정 IP 바인딩은 부팅 시 해당 인터페이스 준비가 필요 |
| Oracle MySQL Connector/J, [Security properties](https://dev.mysql.com/doc/connectors/en/connector-j-connp-props-security.html) | allowPublicKeyRetrieval 의미와 인증 설정 | 드라이버 공개키 요청 허용. 인증서 검증과 실제 서버 보안 검증을 대신하지 않음 |
| Tailscale, [사용자 초대](https://tailscale.com/docs/features/sharing/how-to/invite-any-user), [계정 전환](https://tailscale.com/docs/features/client/fast-user-switching) | Users 가입과 Machines 기기 등록·Mac 프로필 전환 | 계정 가입과 기기의 서버 연결을 각각 확인 |

사용자 확인 자료로 MySQL 설치·적재, 팀원별 접속·학생/시간표 건수 조회, 조회 전용 권한, 재부팅 후 팀원 재접속·조회를 기록한다. 6개 테이블 전체·한글·참조 관계와 학교 내부/외부별 상세 검증 기록은 이슈 #97의 후속 항목이다. GUI의 DB 직접 조회와 vision 원격 전송 구현 완료로 확대 해석하지 않는다. 별도 초기 적재 패키지는 원천 CSV 전수 대조 및 로컬 MySQL 26.7 검증을 수행했으며 학교 서버 8.0.31의 직접 실행 검증은 사용자 보고 기준이다.

## MySQL 읽기 전용 런타임 입력 (2026-11-24)

- Oracle, *MySQL Connector/J Developer Guide, Security*, 게시일 미확인, 2026-11-24 확인. `MySqlDataLoader`의 암호화 연결 설정에 적용했다. `REQUIRED`는 TLS를 요구하며 서버 인증서의 신원까지 검증하는 모드는 아니다. 팀의 기존 사설 접속 경로와 조회 계정을 전제로 한다. [공식 원문](https://dev.mysql.com/doc/connector-j/en/connector-j-connp-props-security.html)
- Oracle, *Java SE 21 API, java.sql.Connection*, Java SE 21, 2026-11-24 확인. `MySqlDataLoader`에서 읽기 모드, 트랜잭션 격리, 자동 커밋 및 종료 처리의 JDBC 계약을 참고했다. 팀 계정의 DB 권한과 JDBC API 설정은 별개다. [공식 원문](https://docs.oracle.com/en/java/javase/21/docs/api/java.sql/java/sql/Connection.html)
- 팀 프로젝트 MySQL `campusflow`의 여섯 테이블과 추적 중인 지도·보행·승강기 설정 CSV를 2026-11-24 확인했다. DB 입력과 설정 파일 내용에 각각 SHA-256 식별자를 부여한다. 이 값은 읽은 내용의 식별자이며 적재 시점이나 실측 정확도의 증명이 아니다. 기존 CSV와의 대조 범위는 `--db-check`의 여섯 시점과 두 챗봇 질의다.

## #151 챗봇 헤더 드래그 (2026-12-05)

제공자는 사용자 대화이며 확인일은 2026-12-05다. 사용자의 플로팅 챗봇 이동 요청에 따라 기존 Swing 헤더에 드래그를 연결했다. 별도 외부 자료는 사용하지 않았다. 세션 내 위치 유지와 이동 공간 크기는 구현상 선택이며 앱 재실행에 저장하지 않는다.
