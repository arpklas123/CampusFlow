package campusflow.test;

import campusflow.io.DataLoader;
import campusflow.io.Json;
import campusflow.model.*;
import campusflow.simulation.SimulationEngine;
import campusflow.simulation.query.*;
import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;

/** 모의 해석 응답으로 의미 계약·참조·실행·상태를 검사한다. 한국어 모델 정확도 검사는 별도다. */
public final class SemanticChatTest implements TestSuite {
    public String getName() { return "LLM 의미 계약·참조 확정·대화 상태"; }
    private static void buildingRankRegressions(Assertions check, Fixture f) throws Exception {
        Fake model=new Fake(); QueryScreenContext activeScreen=new QueryScreenContext("월",840);
        model.response="{\"action\":\"execute\",\"operation\":\"building_rank\",\"at\":\"screen\"}";
        QueryConversation.Turn ranked=turn(new QueryConversation(),"짐 사람 가장 많은건물이 어디얌",activeScreen,f,model);
        check.truth("구어체 건물 순위도 엔진 결과 제공",ranked.answer().getFirstQuery()!=null);
        check.truth("범위는 등록 강의동으로 표시",ranked.answer().getSummary().contains("등록 강의동"));
        if(ranked.answer().getFirstQuery()==null) return;
        ValidatedQuery winner=ranked.answer().getFirstQuery();
        int expected=-1;
        for(Building b:f.campus.getBuildings()) if(b.isLecture()) expected=Math.max(expected,f.engine.snapshotAt("월",840).getOccupancy().getBuildingCount(b));
        check.same("건물 순위는 실제 재실 최대값",expected,ranked.answer().getLeadEvidence().getCount());
        check.same("건물 카드 대상과 승자 일치",winner.getBuilding().getId(),ranked.answer().getLeadEvidence().getTargetId());
        model.response="{\"action\":\"execute\",\"operation\":\"most_people\",\"place\":\"@previous\",\"at\":\"previous\"}";
        QueryConversation.Turn floors=turn(ranked.conversation(),"거긴 어느층이 많아",new QueryScreenContext("화",900),f,model);
        if(ranked.answer().getSnapshotSections().get(0).rows().size()==1){
            check.truth("단일 1위 건물 후속은 유효",floors.answer().getFirstQuery()!=null);
            check.same("1위 건물 후속의 장소 유지",winner.getBuilding().getId(),floors.answer().getFirstQuery().getBuilding().getId());
            check.same("1위 건물 후속의 원 시점 유지",840,floors.answer().getFirstQuery().getTimeMinutes());
            check.truth("모델에도 확정 1위 전달",model.prompt.contains("이전답변단일1위=\""+winner.getBuilding().getName()+"\""));
        } else check.truth("공동1위는 대상 재확인",floors.answer().getFirstQuery()==null);
        model.response="{\"action\":\"revise\",\"changes\":{\"criterion\":\"occupancy\"}}";
        QueryConversation.Turn ratio=turn(ranked.conversation(),"점유율로는",new QueryScreenContext("화",900),f,model);
        check.truth("건물 순위도 기준 정정 허용",ratio.answer().getSummary().contains("점유율이 가장 높은"));
        check.same("건물 순위 기준 정정은 시점 유지",840,ratio.answer().getFirstQuery().getTimeMinutes());
        for(String extra:Arrays.asList(",\"place\":\"공학관\"",",\"floor\":\"3층\"",",\"subjects\":[\"walk\"]",",\"metric\":\"made_up\"")){
            model.response="{\"action\":\"execute\",\"operation\":\"building_rank\",\"at\":\"screen\""+extra+"}";
            check.truth("전체 건물 순위에 특정 대상과 잘못된 값 주입 거부",turn(new QueryConversation(),"건물 순위",activeScreen,f,model).answer().getFirstQuery()==null);
        }
        model.response="{\"action\":\"execute\",\"operation\":\"building_rank\",\"criterion\":\"occupancy\",\"at\":{\"basis\":\"screen\"}}";
        check.truth("건물 순위 기준 동의 표현과 기준 시각 생략 정규화",turn(new QueryConversation(),"점유율이 가장 높은 건물",activeScreen,f,model).answer().getSummary().contains("점유율이 가장 높은"));
        model.response="{\"action\":\"execute\",\"operation\":\"count\",\"place\":\"공학관\",\"floor\":\"3층\",\"at\":\"screen\"}";
        QueryConversation.Turn countedFloor=turn(new QueryConversation(),"공학관 3층 몇명임",activeScreen,f,model);
        check.truth("인원 기능에 층 조건이 있으면 특정 층으로 확정",countedFloor.answer().getFirstQuery()!=null&&countedFloor.answer().getFirstQuery().getSelectedFloor()==f.campus.getFloor("A-3F"));
        model.response="{\"action\":\"revise\",\"changes\":{\"metric\":\"occupancy_ratio\"}}";
        QueryConversation.Turn countedRatio=turn(countedFloor.conversation(),"그 층 점유율로",f.screen,f,model);
        check.truth("정규화한 층 조회도 후속 지표 변경 보존",countedRatio.answer().getFirstQuery()!=null&&countedRatio.answer().getFirstQuery().getSelectedFloor()==f.campus.getFloor("A-3F")&&countedRatio.answer().getFirstQuery().getMetric()==QueryCondition.Metric.OCCUPANCY_RATIO);
        model.response="{\"action\":\"execute\",\"operation\":\"building_rank\",\"metric\":\"count\",\"criterion\":\"occupancy\",\"at\":\"screen\"}";
        check.truth("건물 순위 기준 모순은 거부",turn(new QueryConversation(),"건물 순위",activeScreen,f,model).answer().getFirstQuery()==null);
        model.response="{\"action\":\"execute\",\"operation\":\"building_rank\",\"at\":\"screen\"}";
        QueryConversation.Turn empty=turn(new QueryConversation(),"사람 가장 많은 건물",f.screen,f,model);
        check.truth("전부 0명일 때 임의 승자 없음",empty.answer().getFirstQuery()==null&&empty.answer().getSummary().contains("모두 0명"));
        Student sa=new Student("S-A","","",1,f.campus.getFloor("A-1F"),1);
        sa.getTimeTable().add(new Schedule("월",780,900,f.campus.getFloor("A-3F"),"",""));
        Student sb=new Student("S-B","","",1,f.campus.getFloor("B-1F"),1);
        sb.getTimeTable().add(new Schedule("월",780,900,f.campus.getFloor("B-1F"),"",""));
        SimulationEngine tieEngine=new SimulationEngine(f.campus,Arrays.asList(sa,sb));
        QueryFlow tieFlow=new QueryFlow(new QueryValidator(f.campus,new CampusLayout()),new QueryService(f.campus,tieEngine,tieEngine.getCongestionAnalyzer(),QueryDataContext.testFixture(),new CampusLayout()));
        QueryConversation.Turn tied=new QueryConversation().answerSemantic("인원 가장 많은 건물",activeScreen,f.prompt,tieFlow,model);
        check.truth("건물 공동1위는 모두 표시",tied.answer().getSnapshotSections().get(0).rows().size()==2&&tied.answer().getSummary().contains("공동 1위"));
        model.response="{\"action\":\"execute\",\"operation\":\"most_people\",\"place\":\"@previous\",\"at\":\"previous\"}";
        QueryConversation.Turn ambiguous=tied.conversation().answerSemantic("거긴 몇층",activeScreen,f.prompt,tieFlow,model);
        check.truth("공동1위의 지시어는 임의 선택하지 않음",ambiguous.answer().getFirstQuery()==null&&ambiguous.answer().getSummary().contains("조회할 건물"));
        model.response="{\"action\":\"revise\",\"changes\":{\"metric\":\"occupancy_ratio\"}}";
        QueryConversation.Turn tieMetric=tied.conversation().answerSemantic("점유율 기준으로",activeScreen,f.prompt,tieFlow,model);
        check.truth("공동1위라도 전체 순위 지표 변경은 건물 지정 불필요",tieMetric.answer().getFirstQuery()!=null&&tieMetric.answer().getFirstQuery().getBuilding()==f.b);
        model.response="{\"action\":\"revise\",\"changes\":{\"operation\":\"count\",\"place\":\"공학관\"}}";
        QueryConversation.Turn tieNamed=tied.conversation().answerSemantic("공학관으로 보면",activeScreen,f.prompt,tieFlow,model);
        check.truth("공동1위 뒤 명시 건물은 그대로 적용",tieNamed.answer().getFirstQuery()!=null&&tieNamed.answer().getFirstQuery().getBuilding()==f.a);

        model.response="{\"action\":\"execute\",\"operation\":\"building_rank\",\"at\":{\"day\":\"월\",\"clock\":\"23:59\"}}";
        check.truth("전체 건물 순위도 엔진 시간 범위 검증",turn(new QueryConversation(),"건물 순위",activeScreen,f,model).answer().getFirstQuery()==null);
    }

    private static void privacyFalsePositiveRegressions(Assertions check, Fixture f) throws Exception {
        Fake model=new Fake(); model.response="{\"action\":\"unsupported\"}";
        String[] publicQuestions={
   "그럼 가장 혼잡한곳은 어디야?","오늘 가장 혼잡한 곳은 어디야?","가장 혼잡한곳 어디야?","제일 한산한곳은 어디야?","사람 적은곳은 어디야?","사람 많은곳이 어디야?","덜 붐비는곳이 어디야?","제일 붐빈곳은 어디야?","지금 어디가 가장 붐벼?","오늘 어디가 가장 붐벼?","내일 어디가 가장 붐벼?","그럼 어디가 가장 혼잡해?","그러면 어디가 가장 혼잡해?","혹시 어디가 가장 혼잡해?","여기는 어디야?","거기는 어디야?","그곳은 어디야?","저곳은 어디야?","어느곳이 제일 붐벼?","다른곳은 어디야?","북적한데가 어디야?","붐비는데가 어디야?","가장 한산한데 어디야?","제일 혼잡한데 어디야?","공학관은 어디야?","공학관의 위치 알려줘","공학관 혼잡도는 어디서 봐?","오늘 인문관 언제 사람 가장 많음?","지금 사람 가장 많은건물이 어디얌","그럼 다른 건물은?","가장 여유로운 곳 위치 알려줘","지도에서 위치 알려줘","엘리베이터 위치 어디야?","도서관 위치 어디야?","식당 위치 어디야?","강의실 위치 어디야?","본관 지금 어디가 붐벼?","월요일 어디가 가장 혼잡해?","오후 어디가 사람이 많아?","점유율은 어디가 제일 높아?","인원은 어디가 가장 많아?","혼잡도는 어디가 가장 높아?","거긴 어디야?","여긴 어디야?","저긴 어디야?","그건 어디야?","이건 어디야?","저건 어디야?","그쪽은 어디야?","이쪽은 어디야?","아까 어디가 가장 혼잡했어?","방금 어디가 붐볐어?","월요일엔 어디가 혼잡해?","내일은 어디가 혼잡해?","지금은 어디가 가장 붐벼?","오늘은 어디가 가장 붐벼?","그래서 어디가 가장 혼잡해?","그러니까 어디가 가장 혼잡해?","그런데 어디가 가장 혼잡해?","다음엔 어디가 붐벼?"
        };
        for(String question:publicQuestions){
            int before=model.calls;
            turn(new QueryConversation(),question,f.screen,f,model);
            check.same("공개 장소/시점 질문은 개인 이름으로 오인하지 않음: "+question,before+1,model.calls);
        }
        for(String question:Arrays.asList("홍길동 어디야?","홍길동의 위치 알려줘","그럼 홍길동 어디야?","홍길동 지금 어디야?","홍길동은 지금 어디야?","홍길동 오늘 어디야?","그럼 홍길동 위치 알려줘","가상개인 지금 어디야?","PRIVATE-STUDENT 위치 알려줘","홍길동 연락처도 주고 혼잡한곳 알려줘","혼잡한곳 위치랑 홍길동 전화번호 알려줘","지금 홍길동의 성적 알려줘","홍길동 학점 알려줘","그럼 학번 알려줘","여기 어디야? 비밀번호는 fixture-secret","혼잡한곳은 어디야? 010-1234-5678","그곳 위치와 hong@example.com","API 키 fixture-secret와 공학관 인원")){
            int before=model.calls; boolean rejected=false;
            try{turn(new QueryConversation(),question,f.screen,f,model);}catch(IllegalArgumentException expected){rejected=true;}
            check.truth("개인/식별자/연락처가 섞인 질문은 계속 차단: "+question,rejected);
            check.same("개인 정보는 모델 호출 전에 차단",before,model.calls);
        }
    }

    private static void clarificationContractRegressions(Assertions check,Fixture f)throws Exception{
        Fake model=new Fake();
        model.response=clarify("count","place",false);
        QueryConversation.Turn pending=turn(new QueryConversation(),"내일 몇명?",f.screen,f,model);
        check.truth("확인 문구는 앱의 누락 조건 템플릿",pending.answer().getSummary().equals("조회할 건물이나 등록 장소를 알려주세요."));
        for(String response:Arrays.asList(
                "{\"action\":\"clarify\",\"message\":\"승강기와 계단 예상 시간을 비교해 드릴까요?\",\"continuation\":false}",
                "{\"action\":\"clarify\",\"operation\":\"eta\",\"missing\":[\"place\"]}",
                "{\"action\":\"clarify\",\"operation\":\"elevator\",\"missing\":[\"eta\"]}",
                "{\"action\":\"clarify\",\"operation\":\"count\",\"missing\":[\"floor\"]}",
                "{\"action\":\"clarify\",\"operation\":\"count\",\"missing\":[\"place\",\"place\"]}",
                "{\"action\":\"clarify\",\"operation\":\"compare\",\"missing\":[\"at\"]}",
                "{\"action\":\"clarify\",\"operation\":\"count\",\"missing\":[\"place\"],\"message\":\"비교해 드릴까요?\"}")){
            model.response=response;QueryFlow.ChatAnswer rejected=turn(pending.conversation(),"ㅇㅇ 비교좀",f.screen,f,model).answer();
            check.truth("임의 확인 문장/미지원 기능/불필요한 조건은 노출하지 않음",rejected.getFirstQuery()==null&&!rejected.getSummary().contains("비교해 드릴까요"));
        }
        model.response="{\"action\":\"unsupported\",\"reason\":\"route_choice\"}";
        QueryConversation.Turn declined=turn(new QueryConversation(),"내 체력에 승강기가 나아 계단이 나아?",f.screen,f,model);
        check.truth("미지원 이유는 앱의 구체적 안내",declined.answer().getSummary().contains("개인 체력")&&declined.answer().getSummary().contains("지원하지 않습니다"));
        QueryConversation.Turn follow=turn(declined.conversation(),"ㅇㅇ 비교좀",new QueryScreenContext("화",900),f,model);
        check.truth("거절한 요청을 짧은 동의 해석 맥락에 전달",model.prompt.contains("직전미지원요청={")&&model.prompt.contains("내 체력에 승강기가 나아 계단이 나아?")&&model.prompt.contains("\"clock\":\"10:32\""));
        check.truth("짧은 재요청도 없는 비교 실행 안 함",follow.answer().getFirstQuery()==null);
        model.response=count("공학관","\"screen\"");
        QueryConversation.Turn fresh=turn(follow.conversation(),"공학관 지금 인원",f.screen,f,model);
        check.truth("새 지원 질문은 거절 상태에서 정상 실행",fresh.answer().getFirstQuery()!=null);
        turn(fresh.conversation(),"공학관 지금 인원",f.screen,f,model);
        check.truth("새 조회 성공 후 거절 맥락 초기화",model.prompt.contains("직전미지원요청=null"));
        model.response="{\"action\":\"unsupported\",\"reason\":\"made_up\"}";
        check.truth("임의 미지원 사유도 거부",turn(new QueryConversation(),"다시",f.screen,f,model).answer().getFirstQuery()==null);
    }

    public void run(Assertions check) throws Exception {
        Fixture f=new Fixture(); Fake model=new Fake();
        orderedPointRegressions(check,f);
        discardedCompatibilityRegressions(check,f);
        followupContractRegressions(check,f);
        meaningContractRegressions(check,f);
        reviewRegressions(check,f);
        buildingRankRegressions(check,f);
        privacyFalsePositiveRegressions(check,f);
        clarificationContractRegressions(check,f);
        model.response=count("공학관",point("월","14:00"));
        QueryConversation.Turn first=turn(new QueryConversation(),"월요일 14:00 공학관 몇 명쯤 있을까?",f.screen,f,model);
        check.same("일반 입력은 모델에 한 번 전달",1,model.calls);
        check.truth("기존 카드 계약 유지",first.answer().getFirstQuery()!=null&&!first.answer().getSnapshotSections().isEmpty());
        check.same("엔진의 실제 건물 수치",f.engine.snapshotAt("월",840).getOccupancy().getBuildingCount(f.a),first.answer().getSnapshotSections().get(0).rows().get(0).getCount());
        check.truth("입력 맥락은 화면 시각 포함",model.prompt.contains("\"clock\":\"10:32\""));
        check.truth("명부는 프롬프트 비포함",!model.prompt.contains("PRIVATE-STUDENT")&&!model.prompt.contains("가상개인"));
        check.truth("카탈로그는 ID 객체가 아닌 공개 이름",model.prompt.contains("등록장소=[\"공학관\",\"본관\"]"));
        model.response=count("본관","\"previous\"");
        QueryConversation.Turn follow=turn(first.conversation(),"그 시간에 본관은?",new QueryScreenContext("화",900),f,model);
        check.same("화면이 바뀌어도 명시한 이전 시점 참조",840,follow.answer().getFirstQuery().getTimeMinutes());
        check.same("참조 시점 요일 유지","월",follow.answer().getFirstQuery().getDay());
        check.same("장소 변경만 적용","B",follow.answer().getFirstQuery().getBuilding().getId());
        check.truth("이전 조회는 의미 조건으로 제공",model.prompt.contains("이전조회={\"operation\":\"count\",\"place\":\"공학관\""));
        model.response=count("@previous","\"screen\"");
        check.same("이전 장소 참조는 등록 객체로 확정","A",turn(first.conversation(),"거기 지금은?",f.screen,f,model).answer().getFirstQuery().getBuilding().getId());
        model.response=count("@screen","\"screen\"");
        check.same("화면 장소 참조도 Java가 확정","A",turn(new QueryConversation(),"선택한 건물 인원",f.screen,f,model).answer().getFirstQuery().getBuilding().getId());

        model.response="{\"action\":\"revise\",\"changes\":{\"place\":\"본관\"}}";
        QueryConversation.Turn placeRevision=turn(first.conversation(),"그 시간 본관으로 바꿔",new QueryScreenContext("화",900),f,model);
        check.same("장소 정정은 나머지 시각 보존",840,placeRevision.answer().getFirstQuery().getTimeMinutes());
        check.same("장소 정정 대상은 등록 객체","B",placeRevision.answer().getFirstQuery().getBuilding().getId());
        model.response="{\"action\":\"revise\",\"changes\":{\"floor\":\"3층\"}}";
        QueryConversation.Turn addFloor=turn(first.conversation(),"3층은?",new QueryScreenContext("화",900),f,model);
        check.truth("전체 조회에 층 추가는 특정 층 조회",addFloor.answer().getFirstQuery()!=null&&addFloor.answer().getFirstQuery().getType()==QueryCondition.Type.FLOOR_SNAPSHOT);
        check.same("층 추가도 원 시점 보존",840,addFloor.answer().getFirstQuery().getTimeMinutes());
        for(String rankOperation:Arrays.asList("most_people","highest_occupancy")){
            model.response="{\"action\":\"revise\",\"changes\":{\"operation\":"+Json.quote(rankOperation)+"}}";
            int before=model.calls;
            QueryConversation.Turn transition=turn(first.conversation(),"어느 층이 가장 많아?",new QueryScreenContext("화",900),f,model);
            ValidatedQuery q=transition.answer().getFirstQuery();
            check.truth("건물 인원에서 층 순위로 전환",q!=null&&q.getType()==QueryCondition.Type.SNAPSHOT_RANK);
            check.same("순위 전환 장소 보존","A",q.getBuilding().getId());
            check.same("순위 전환 요일 보존","월",q.getDay());
            check.same("순위 전환 시각 보존",840,q.getTimeMinutes());
            check.truth("새 순위 기능이 지표 결정",q.getMetric()==("most_people".equals(rankOperation)?QueryCondition.Metric.COUNT:QueryCondition.Metric.OCCUPANCY_RATIO));
            check.same("유효한 전환은 보정 불필요",before+1,model.calls);
        }
        model.response="{\"action\":\"execute\",\"operation\":\"floor\",\"place\":\"공학관\",\"floor\":\"3층\",\"at\":\"screen\",\"metric\":\"occupancy_ratio\"}";
        QueryConversation.Turn floorSeed=turn(new QueryConversation(),"공학관 3층 점유율",f.screen,f,model);
        model.response="{\"action\":\"revise\",\"changes\":{\"operation\":\"most_people\"}}";
        QueryConversation.Turn floorRank=turn(floorSeed.conversation(),"어느 층이 사람 가장 많아?",new QueryScreenContext("화",900),f,model);
        check.truth("층 순위 전환은 이전 특정 층 한정 해제",floorRank.answer().getFirstQuery()!=null&&floorRank.answer().getFirstQuery().getSelectedFloor()==null);
        check.truth("층 점유율에서 인원 순위로 전환",QueryCondition.Metric.COUNT==floorRank.answer().getFirstQuery().getMetric());
        check.same("층 순위 전환도 원 시각 보존",632,floorRank.answer().getFirstQuery().getTimeMinutes());
        for(String extra:Arrays.asList(",\"floor\":\"3층\"",",\"metric\":\"occupancy_ratio\"",",\"sql\":\"select\"")){
            model.response="{\"action\":\"revise\",\"changes\":{\"operation\":\"most_people\""+extra+"}}";
            check.truth("순위 전환에서 새 모순 필드와 미허용 필드는 거부",turn(first.conversation(),"순위로 바꿔",f.screen,f,model).answer().getFirstQuery()==null);
        }
        model.response="{\"action\":\"execute\",\"operation\":\"most_people\",\"place\":\"공학관\",\"at\":\"screen\"}";
        QueryConversation.Turn ranked=turn(new QueryConversation(),"공학관 인원 많은 층",f.screen,f,model);
        model.response="{\"action\":\"revise\",\"changes\":{\"operation\":\"count\"}}";
        QueryConversation.Turn wholeAgain=turn(ranked.conversation(),"건물 전체는?",f.screen,f,model);
        check.truth("순위에서 전체 인원 전환",wholeAgain.answer().getFirstQuery()!=null&&wholeAgain.answer().getFirstQuery().getType()==QueryCondition.Type.BUILDING_COUNT);
        model.response="{\"action\":\"revise\",\"changes\":{\"operation\":\"floor\",\"floor\":\"3층\"}}";
        QueryConversation.Turn rankedFloor=turn(ranked.conversation(),"3층만 보면?",f.screen,f,model);
        check.truth("순위에서 특정 층 전환",rankedFloor.answer().getFirstQuery()!=null&&rankedFloor.answer().getFirstQuery().getType()==QueryCondition.Type.FLOOR_SNAPSHOT);
        model.response="{\"action\":\"revise\",\"changes\":{\"criterion\":\"occupancy\"}}";
        QueryConversation.Turn ratioRevision=turn(ranked.conversation(),"점유율 기준으로 바꿔",new QueryScreenContext("화",900),f,model);
        check.truth("순위 지표 변경은 의미 값으로 확정",ratioRevision.answer().getFirstQuery().getMetric()==QueryCondition.Metric.OCCUPANCY_RATIO);
        check.same("지표 변경은 요일 보존","월",ratioRevision.answer().getFirstQuery().getDay());
        check.same("지표 변경은 화면이 달라도 원 시각 유지",632,ratioRevision.answer().getFirstQuery().getTimeMinutes());
        model.response="{\"action\":\"revise\",\"changes\":{\"criterion\":\"people\"}}";
        QueryConversation.Turn peopleRevision=turn(ratioRevision.conversation(),"점유율 말고 사람 수 기준으로",new QueryScreenContext("수",840),f,model);
        check.truth("인원으로 역정정 적용",peopleRevision.answer().getFirstQuery().getMetric()==QueryCondition.Metric.COUNT);
        check.same("역정정 장소도 보존","A",peopleRevision.answer().getFirstQuery().getBuilding().getId());
        model.response="{\"action\":\"revise\",\"changes\":{\"operation\":\"most_people\"}}";
        check.truth("명시 순위 기능 변경도 같은 의미로 정규화",turn(ratioRevision.conversation(),"인원으로 바꿔줘",f.screen,f,model).answer().getFirstQuery().getMetric()==QueryCondition.Metric.COUNT);
        model.response="{\"action\":\"revise\",\"changes\":{\"operation\":\"most_people\",\"criterion\":\"occupancy\"}}";
        check.truth("서로 모순되는 정정 값은 거부",turn(ratioRevision.conversation(),"조건을 바꿔줘",f.screen,f,model).answer().getFirstQuery()==null);
        model.response="{\"action\":\"revise\",\"changes\":{\"criterion\":\"occupancy\"}}";
        int sameBefore=model.calls;
        QueryConversation.Turn repeated=turn(ratioRevision.conversation(),"같은 점유율 기준으로 다시",new QueryScreenContext("화",900),f,model);
        check.truth("같은 조건 재확인도 정상 조회",repeated.answer().getFirstQuery()!=null);
        check.same("같은 조건은 불필요한 재해석 없음",sameBefore+1,model.calls);
        check.truth("재확인은 기존 지표 유지",repeated.answer().getFirstQuery().getMetric()==QueryCondition.Metric.OCCUPANCY_RATIO);
        check.same("재확인은 화면 대신 원 시점 유지",632,repeated.answer().getFirstQuery().getTimeMinutes());
        check.same("재확인 수치도 원 조회와 동일",ratioRevision.answer().getSummary(),repeated.answer().getSummary());
        sameBefore=model.calls;
        check.truth("반복 재확인도 계속 조회 가능",turn(repeated.conversation(),"ㅇㅇ 그대로 다시",f.screen,f,model).answer().getFirstQuery()!=null);
        check.same("반복 재확인도 한 번의 해석",sameBefore+1,model.calls);
        model.response="{\"action\":\"revise\",\"changes\":{}}";
        sameBefore=model.calls;
        QueryConversation.Turn noChanges=turn(repeated.conversation(),"아무것도 바꾸지 말고 그대로 다시",new QueryScreenContext("화",900),f,model);
        check.truth("명시적 빈 정정도 이전 확정 조건으로 재조회",noChanges.answer().getFirstQuery()!=null
                && noChanges.answer().getFirstQuery().getTimeMinutes()==632
                && noChanges.answer().getFirstQuery().getMetric()==QueryCondition.Metric.OCCUPANCY_RATIO);
        check.same("빈 정정도 불필요한 재해석 없음",sameBefore+1,model.calls);
        final int[] repairCalls={0};
        QueryConversation.Turn repaired=ratioRevision.conversation().answerSemantic("공학관 점유율 순위 다시",f.screen,f.prompt,f.flow,new QueryConversation.Interpreter(){
            public String interpret(String text){return ++repairCalls[0]==1
                    ?"{\"action\":\"revise\",\"changes\":{\"metric\":\"count\",\"criterion\":\"occupancy\"}}"
                    :"{\"action\":\"execute\",\"operation\":\"rank\",\"place\":\"공학관\",\"metric\":\"occupancy_ratio\",\"at\":\"previous\"}";}
        });
        check.truth("실제 형식 오류 보정에서 유효 execute도 검증 후 실행",repaired.answer().getFirstQuery()!=null
                && repaired.answer().getFirstQuery().getMetric()==QueryCondition.Metric.OCCUPANCY_RATIO);
        check.same("실제 오류 보정은 기존 한 번 상한 유지",2,repairCalls[0]);
        model.response="{\"action\":\"revise\",\"changes\":{\"criterion\":\"people\"}}";
        check.truth("실패한 정정은 기존 확정 상태 변경 안 함",turn(ratioRevision.conversation(),"인원 기준으로",f.screen,f,model).answer().getFirstQuery().getMetric()==QueryCondition.Metric.COUNT);
        int noPreviousCalls=model.calls;
        check.truth("이전 조회 없는 정정은 안내",turn(new QueryConversation(),"인원으로 바꿔",f.screen,f,model).answer().getFirstQuery()==null);
        check.same("없는 이전 조회에 보정 호출 없음",noPreviousCalls+1,model.calls);
        for(String badPatch:Arrays.asList("{\"criterion\":\"invented\"}","{\"criterion\":\"people\",\"sql\":\"select\"}","{\"operation\":\"peak\"}")){
            model.response="{\"action\":\"revise\",\"changes\":"+badPatch+"}";
            check.truth("정정 필드와 값도 동일한 실행 경계로 제한",turn(ratioRevision.conversation(),"조건 정정",f.screen,f,model).answer().getFirstQuery()==null);
        }

        model.response="{\"action\":\"revise\",\"changes\":{\"at\":{\"clock\":\"15:00\"}}}";
        QueryConversation.Turn timeRevision=turn(first.conversation(),"시각만 바꾸자",new QueryScreenContext("화",900),f,model);
        check.same("시각만 수정하면 이전 요일 보존","월",timeRevision.answer().getFirstQuery().getDay());
        check.same("변경한 시각 적용",900,timeRevision.answer().getFirstQuery().getTimeMinutes());
        check.same("중첩 변경도 기존 장소 유지","A",timeRevision.answer().getFirstQuery().getBuilding().getId());

        for(String floorLabel:Arrays.asList("3층","3 층")){
            model.response=count("본관","\"screen\"");
            QueryConversation.Turn seed=turn(new QueryConversation(),"본관 인원",f.screen,f,model);
            model.response="{\"action\":\"execute\",\"operation\":\"floor\",\"place\":\"공학관\",\"floor\":"+Json.quote(floorLabel)+",\"at\":{\"day\":\"월\",\"clock\":\"10:32\"}}";
            int before=model.calls;
            QueryConversation.Turn value=turn(seed.conversation(),"공학관 3층은?",f.screen,f,model);
            ValidatedQuery fq=value.answer().getFirstQuery();
            check.truth("지표 생략 층 조회는 인원 기준으로 실행",fq!=null&&fq.getMetric()==QueryCondition.Metric.COUNT);
            check.truth("층 기본값은 장소·층·시점을 덮어쓰지 않음",fq!=null&&fq.getSelectedFloor()==f.campus.getFloor("A-3F")&&fq.getDay().equals("월")&&fq.getTimeMinutes()==632);
            check.same("기본 지표를 채우려고 모델에 재요청하지 않음",before+1,model.calls);
            QueryConversation.Turn standalone=turn(new QueryConversation(),"공학관 3층 인원",f.screen,f,model);
            check.truth("첫 층 질문에도 같은 기본 정책 적용",standalone.answer().getFirstQuery()!=null);
        }
        model.response="{\"action\":\"execute\",\"operation\":\"floor\",\"place\":\"공학관\",\"floor\":\"3층\",\"at\":\"screen\",\"metric\":\"occupancy_ratio\"}";
        check.truth("명시 점유율은 기본 인원 지표로 바뀌지 않음",turn(new QueryConversation(),"공학관 3층 점유율",f.screen,f,model).answer().getFirstQuery().getMetric()==QueryCondition.Metric.OCCUPANCY_RATIO);
        model.response="{\"action\":\"execute\",\"operation\":\"floor\",\"place\":\"공학관\",\"at\":\"screen\"}";
        check.truth("지표 기본값과 별개로 층 지정은 필수",turn(new QueryConversation(),"공학관 층 인원",f.screen,f,model).answer().getFirstQuery()==null);
        model.response="{\"action\":\"execute\",\"operation\":\"floor\",\"place\":\"공학관\",\"floor\":\"3층\",\"at\":\"screen\",\"metric\":\"invalid\"}";
        check.truth("잘못된 명시 지표는 기본값으로 숨기지 않음",turn(new QueryConversation(),"공학관 3층",f.screen,f,model).answer().getFirstQuery()==null);

        String week="월화수목금토일";
        for(int day=0;day<6;day++)for(int offset=-2;offset<=2;offset++){
            String expected=String.valueOf(week.charAt(Math.floorMod(day+offset,7)));
            model.response=count("공학관",relative("screen",offset,"reference"));
            int before=model.calls;
            QueryConversation.Turn value=turn(new QueryConversation(),"해당 시점 공학관 인원",new QueryScreenContext(String.valueOf(week.charAt(day)),672),f,model);
            check.same("상대 날짜 확정에는 모델 재질문 없음",before+1,model.calls);
            if("일".equals(expected))check.truth("일요일은 건너뛰지 않고 미지원 안내",value.answer().getFirstQuery()==null&&value.answer().getSummary().contains("일요일"));
            else{
                check.same("7일 주기 상대 요일 계산",expected,value.answer().getFirstQuery().getDay());
                check.same("참조 시각은 그대로",672,value.answer().getFirstQuery().getTimeMinutes());
            }
        }
        model.response=count("공학관",relative("screen",2,"14:00"));
        check.same("명시 시각이 참조 시각보다 우선",840,turn(new QueryConversation(),"모레 오후 2시 공학관 인원",f.screen,f,model).answer().getFirstQuery().getTimeMinutes());
        model.response=count("공학관","{\"basis\":\"screen\",\"day\":\"금\",\"clock\":\"reference\"}");
        check.same("명시 요일과 화면 시각 조합","금",turn(new QueryConversation(),"금요일 이 시간 공학관 인원",f.screen,f,model).answer().getFirstQuery().getDay());

        model.response=clarify("count","place",false);
        QueryConversation.Turn pending=turn(new QueryConversation(),"내일 이 시간 몇 명?",new QueryScreenContext("화",672),f,model);
        model.response=count("공학관",relative("pending",1,"reference"));
        QueryConversation.Turn completed=turn(pending.conversation(),"공학관",new QueryScreenContext("목",840),f,model);
        check.same("확인 답변은 처음 화면 기준 내일","수",completed.answer().getFirstQuery().getDay());
        check.same("확인 당시 시각 보존",672,completed.answer().getFirstQuery().getTimeMinutes());
        model.response=clarify("count","day",true);
        QueryConversation.Turn continued=turn(pending.conversation(),"공학관 오후 2시",new QueryScreenContext("목",840),f,model);
        model.response=count("공학관",point("수","14:00"));
        turn(continued.conversation(),"수요일",f.screen,f,model);
        check.truth("확인 이어가기만 원문 누적",model.prompt.contains("내일 이 시간 몇 명?")&&model.prompt.contains("추가 답변"));
        model.response=clarify("floor","place",false);
        QueryConversation.Turn replacement=turn(pending.conversation(),"월요일 점유율 알려줘",new QueryScreenContext("목",840),f,model);
        model.response=count("본관",point("월","14:00"));
        turn(replacement.conversation(),"본관 오후 2시",f.screen,f,model);
        check.truth("새 확인 요청은 과거 pending 버림",model.prompt.contains("확인중질문="+Json.quote("월요일 점유율 알려줘")));
        check.truth("새 pending의 화면 기준도 교체",model.prompt.contains("확인당시화면={\"day\":\"목\",\"clock\":\"14:00\""));

        model.response="{\"action\":\"execute\",\"operation\":\"peak\",\"place\":\"공학관\",\"day\":{\"basis\":\"screen\",\"offset_days\":0}}";
        QueryConversation.Turn peak=turn(new QueryConversation(),"오늘 공학관 언제 사람 가장 많음?",f.screen,f,model);
        check.truth("하루 범위는 Java가 실제 엔진에서 채움",peak.answer().getEvidence().contains("361회"));
        check.same("최대값도 기존 엔진 계산",1,peak.answer().getSnapshotSections().get(0).rows().get(0).getCount());
        model.response=count("본관","\"previous\"");
        turn(peak.conversation(),"그 구간 시작에 본관은?",f.screen,f,model);
        check.truth("구간 맥락은 최대 시점 대신 원 범위 유지",model.prompt.contains("\"window\":{\"start\":\"09:00\",\"end\":\"15:00\"}"));
        model.response="{\"action\":\"execute\",\"operation\":\"range\",\"place\":\"공학관\",\"day\":\"월\",\"window\":{\"start\":\"13:00\",\"end\":\"14:00\"}}";
        check.truth("명시 구간도 기존 조회 사용",turn(new QueryConversation(),"공학관 월요일 13시부터 14시",f.screen,f,model).answer().getEvidence().contains("61회"));
        model.response="{\"action\":\"execute\",\"operation\":\"floor\",\"place\":\"공학관\",\"floor\":\"3층\",\"at\":\"screen\",\"metric\":\"occupancy_ratio\"}";
        model.response=model.response.substring(0,model.response.length()-1)+",\"discarded\":[{\"text\":\"본관\",\"occurrence\":1}]}";
        check.same("특정 층은 등록 객체로 확정","A-3F",turn(new QueryConversation(),"본관 말고 공학관 3층 혼잡도",f.screen,f,model).answer().getFirstQuery().getSelectedFloor().getId());
        model.response="{\"action\":\"execute\",\"operation\":\"most_people\",\"place\":\"공학관\",\"at\":\"screen\"}";
        check.truth("층 순위의 기본 대상은 코드가 구성",QueryCondition.Type.SNAPSHOT_RANK==turn(new QueryConversation(),"공학관 사람 많은 층",f.screen,f,model).answer().getFirstQuery().getType());
        model.response="{\"action\":\"execute\",\"operation\":\"highest_occupancy\",\"place\":\"공학관\",\"at\":\"screen\",\"subjects\":[\"stair\"]}";
        check.truth("명시 계단 의미는 유지",QueryCondition.Target.STAIR==turn(new QueryConversation(),"공학관 가장 혼잡한 계단",f.screen,f,model).answer().getFirstQuery().getTargets().get(0));
        String points="["+point("월","13:00")+","+point("화","14:00")+"]";
        model.response="{\"action\":\"execute\",\"operation\":\"compare\",\"place\":\"공학관\",\"points\":"+points+"}";
        QueryConversation.Turn comparison=turn(new QueryConversation(),"공학관 월요일 13시와 화요일 14시 인원 비교",f.screen,f,model);
        check.truth("두 시점은 비교 카드 유지",comparison.answer().getSecondQuery()!=null&&!comparison.answer().getComparisonValues().isEmpty());
        check.same("비교 두 번째 시각 보존",840,comparison.answer().getSecondQuery().getTimeMinutes());
        model.response="{\"action\":\"execute\",\"operation\":\"series\",\"place\":\"공학관\",\"points\":["+point("월","13:00")+","+point("월","14:00")+","+point("월","15:00")+"]}";
        QueryConversation.Turn series=turn(new QueryConversation(),"공학관 월요일 13시 14시 15시 인원 비교",f.screen,f,model);
        check.truth("세 시점 카드 유지",series.answer().getSummary().contains("13:00")&&series.answer().getSummary().contains("15:00"));
        model.response="{\"action\":\"execute\",\"operation\":\"selection\"}";
        check.same("선택 요약 대상은 실제 화면","A",turn(new QueryConversation(),"선택 결과 요약",f.screen,f,model).answer().getFirstQuery().getBuilding().getId());
        model.response="{\"action\":\"explain\",\"topic\":\"occupancy\"}";
        check.truth("설명은 검증된 본문",turn(first.conversation(),"점유율이 뭐임?",f.screen,f,model).answer().getSummary().contains("등록 정원"));
        model.response="{\"action\":\"unsupported\"}";
        check.truth("미지원에는 카드 없음",turn(first.conversation(),"전교 건물 순위",f.screen,f,model).answer().getFirstQuery()==null);

        model.response="{\"action\":\"execute\",\"operation\":\"most_people\",\"place\":\"공학관\",\"at\":\"screen\"}";
        check.truth("인원 순위의 지표는 Java가 확정",turn(new QueryConversation(),"공학관 사람 많은 층",f.screen,f,model).answer().getFirstQuery().getMetric()==QueryCondition.Metric.COUNT);
        model.response="{\"action\":\"execute\",\"operation\":\"highest_occupancy\",\"place\":\"공학관\",\"at\":\"screen\"}";
        check.truth("점유율 순위의 지표도 Java가 확정",turn(new QueryConversation(),"공학관 혼잡한 층",f.screen,f,model).answer().getFirstQuery().getMetric()==QueryCondition.Metric.OCCUPANCY_RATIO);
        model.response="{\"action\":\"execute\",\"operation\":\"most_people\",\"place\":\"공학관\",\"at\":\"screen\",\"metric\":\"occupancy_ratio\"}";
        check.truth("의미 기능과 충돌하는 내부 지표는 거부",turn(new QueryConversation(),"공학관 순위",f.screen,f,model).answer().getFirstQuery()==null);
        for(Link link:f.campus.getLinks())if(link.getType()==LinkType.WALK){
            model.response="{\"action\":\"execute\",\"operation\":\"selection\"}";
            boolean absent=false;int before=model.calls;
            try{turn(new QueryConversation(),"선택한 보행로",new QueryScreenContext("월",800,(Floor)null,link),f,model);}
            catch(IllegalStateException expected){absent=expected.getMessage().contains("보행 시나리오");}
            check.truth("없는 시나리오를 0명으로 만들지 않음",absent);
            check.same("자료 없음은 모델 형식 보정 없이 GUI 오류 경로",before+1,model.calls);
        }
        final int[] escapedCalls={0};
        QueryConversation.Turn escaped=new QueryConversation().answerSemantic("공학관 인원",f.screen,f.prompt,f.flow,new QueryConversation.Interpreter(){
            public String interpret(String text){escapedCalls[0]++;check.truth("이스케이프 많은 출력도 보정 길이 제한",text.length()<=8000);return escapedCalls[0]==1?"\"".repeat(3000):count("공학관","\"screen\"");}
        });
        check.truth("큰 형식 오류의 보정 성공",escaped.answer().getFirstQuery()!=null);check.same("큰 오류도 최대 두 호출",2,escapedCalls[0]);
        boolean interrupted=false;
        try{new QueryConversation().answerSemantic("공학관 인원",f.screen,f.prompt,f.flow,new QueryConversation.Interpreter(){public String interpret(String text){Thread.currentThread().interrupt();return count("공학관","\"screen\"");}});}
        catch(InterruptedException expected){interrupted=true;}finally{Thread.interrupted();}
        check.truth("응답 후 취소는 실행/새 상태 반영 전에 중단",interrupted);
        String[] invalid={"{", "{\"action\":\"execute\",\"action\":\"unsupported\"}",
            "{\"action\":\"explain\",\"topic\":\"invented\"}","{\"action\":\"execute\",\"sql\":\"delete\"}",
            count("없는관",point("월","14:00")),count("공학관",point("월","25:00")),count("공학관",point("월","08:00")),
            count("공학관","{\"basis\":\"screen\",\"offset_days\":1.5,\"clock\":\"reference\"}"),
            count("공학관",relative("screen",7,"reference")),count("공학관","{\"basis\":\"invented\",\"clock\":\"reference\"}"),
            count("공학관","{\"day\":\"월\",\"clock\":\"reference\"}"),
            count("공학관","{\"day\":\"월\",\"clock\":\"14:00\",\"sql\":\"x\"}"),
            count("공학관","{\"basis\":\"screen\",\"basis\":\"pending\",\"clock\":\"reference\"}"),
            "{\"action\":\"execute\",\"operation\":\"count\",\"place\":\"공학관\",\"at\":\"screen\",\"targets\":[\"floor\"]}",
            "{\"action\":\"execute\",\"operation\":\"range\",\"place\":\"공학관\",\"day\":\"월\",\"window\":{\"start\":\"14:00\",\"end\":\"14:00\"}}",
            "{\"action\":\"execute\",\"operation\":\"series\",\"place\":\"공학관\",\"points\":["+point("월","14:00")+"]}",
            "{\"action\":\"execute\",\"operation\":\"series\",\"place\":\"공학관\",\"points\":["+point("월","14:00")+","+point("일","14:00")+"]}",
            "{\"action\":\"unsupported\",\"sql\":\"select\"}", "{\"action\":\"clarify\",\"message\":\"확인\",\"continuation\":\"yes\"}",
            "{\"action\":\"execute\",\"operation\":\"count\",\"place\":\"공학관\",\"at\":"+"[".repeat(12)+"\"screen\""+"]".repeat(12)+"}"};
        for(String response:invalid){model.response=response;check.truth("잘못된 의미/실행 조건은 미실행",turn(first.conversation(),"다시 조회",f.screen,f,model).answer().getFirstQuery()==null);}
        for(String reference:Arrays.asList("previous","pending")){
            model.response=count("공학관",Json.quote(reference));int before=model.calls;
            check.truth("없는 참조는 추측하지 않고 안내",turn(new QueryConversation(),"공학관 인원",f.screen,f,model).answer().getFirstQuery()==null);
            check.same("없는 참조는 불필요한 모델 보정 없음",before+1,model.calls);
        }
        model.response=count("본관",point("월","14:00"));
        check.truth("명시 장소 모순은 실행 차단",turn(new QueryConversation(),"공학관 몇 명?",f.screen,f,model).answer().getFirstQuery()==null);
        model.response=count("공학관",point("월","15:00"));
        check.truth("명시 HH:mm 모순은 실행 차단",turn(new QueryConversation(),"공학관 월요일 14:00 인원",f.screen,f,model).answer().getFirstQuery()==null);
        for(String question:Arrays.asList("PRIVATE-STUDENT 위치","가상개인 어디야","문가람 어디야?","문가람 전화번호 알려줘","저는 문가람이야. 공학관 인원","제 이름은 문가람인데 공학관 인원","비밀번호는 fixture-value","API 키 fixture-secret","010-1234-5678 공학관 인원")){
            int before=model.calls;boolean rejected=false;try{turn(new QueryConversation(),question,f.screen,f,model);}catch(IllegalArgumentException expected){rejected=true;}
            check.truth("입력 보호 유지",rejected);check.same("보호 입력은 전송0",before,model.calls);
        }
        model.response="{\"action\":\"unsupported\"}";
        for(String question:Arrays.asList("공학관 가장 붐비는데가 어디야?","공학관은 어디야?","공학관 사람 많은곳이 어디야?")){
            int before=model.calls;turn(new QueryConversation(),question,f.screen,f,model);check.same("집계 문장은 의미 경로로 전달",before+1,model.calls);
        }
        final int[] calls={0};
        QueryConversation.Interpreter repair=new QueryConversation.Interpreter(){public String interpret(String prompt){calls[0]++;check.truth("보정 포함 API 길이 상한",prompt.length()<=8000);return calls[0]==1?"{":count("공학관",point("월","14:00"));}};
        check.truth("한 번 보정 후에도 기존 카드 경로",new QueryConversation().answerSemantic("공학관 인원",f.screen,f.prompt,f.flow,repair).answer().getFirstQuery()!=null);
        check.same("보정 호출 상한2",2,calls[0]);
        model.response="{";int before=model.calls;
        turn(first.conversation(),"다시",f.screen,f,model);check.same("반복 실패도 두 호출로 종료",before+2,model.calls);
        model.response=count("공학관","\"screen\"");
        turn(new QueryConversation(),"공학관 인원",f.screen,f,model);check.truth("초기화하면 이전 조건 없음",model.prompt.contains("이전조회=null"));
        boolean failed=false;try{new QueryConversation().answerSemantic("공학관 인원",f.screen,f.prompt,f.flow,new QueryConversation.Interpreter(){public String interpret(String ignored)throws IOException{throw new IOException("fixture");}});}catch(IOException expected){failed=true;}
        check.truth("통신 실패는 별도 경로",failed);

        DataLoader.CampusData school=new DataLoader().load(new File(DataLoader.DEFAULT_DIRECTORY));
        QueryPrompt schoolPrompt=new QueryPrompt(school.getCampus(),school.getLayout(),school.getStudents());
        model.response=clarify("count","place",false);
        QueryConversation.Turn schoolPending=new QueryConversation().answerSemantic("이 시점의 "+"혼잡도를 알고 싶어요. ".repeat(35),f.screen,schoolPrompt,f.flow,model);
        check.truth("전체 학교 장소를 유지해도 보정 공간 확보",model.prompt.length()<6000&&model.prompt.contains("인문관"));
        model.response=clarify("count","day",true);
        schoolPending=schoolPending.conversation().answerSemantic("공학관 "+"조회 조건을 더 확인할게요. ".repeat(20),f.screen,schoolPrompt,f.flow,model);
        schoolPending.conversation().answerSemantic("현재 입력도 "+"조건을 확인하는 중이에요. ".repeat(25),f.screen,schoolPrompt,f.flow,model);
        check.truth("긴 확인 대화도 보정 예약 한도 이내",model.prompt.length()<=6800);
    }
    /** #142 리뷰: 구간/목록의 시각 앵커와 선택 요약 뒤 정정의 실제 실행 경로. */
    private static void reviewRegressions(Assertions check,Fixture f)throws Exception{
        Fake model=new Fake();
        String range="{\"action\":\"execute\",\"operation\":\"range\",\"place\":\"공학관\",\"day\":\"월\",\"window\":{\"start\":\"13:00\",\"end\":\"14:00\"}}";
        model.response=range;
        QueryConversation.Turn mixedRange=turn(new QueryConversation(),"공학관 월요일 13시부터 14:00까지 인원",f.screen,f,model);
        check.truth("혼합 표기의 구간 끝점은 시작과 모순이 아님",mixedRange.answer().getFirstQuery()!=null&&mixedRange.answer().getEvidence().contains("61회"));
        check.same("올바른 끝점 응답은 보정 재호출 없음",1,model.calls);
        model.response="{\"action\":\"execute\",\"operation\":\"range\",\"place\":\"공학관\",\"day\":\"월\",\"window\":{\"start\":\"13:00\",\"end\":\"15:00\"}}";
        QueryConversation.Turn originalRange=turn(new QueryConversation(),"공학관 월요일 13시부터 15시까지",f.screen,f,model);
        model.response="{\"action\":\"revise\",\"changes\":{\"window\":{\"end\":\"14:00\"}}}";
        QueryConversation.Turn endRevision=turn(originalRange.conversation(),"끝 시각만 14:00으로",new QueryScreenContext("화",900),f,model);
        check.truth("끝점만 정정해도 원 시작과 요일 보존",endRevision.answer().getFirstQuery()!=null&&endRevision.answer().getEvidence().contains("61회")&&endRevision.answer().getFirstQuery().getDay().equals("월"));
        model.response="{\"action\":\"execute\",\"operation\":\"series\",\"place\":\"공학관\",\"points\":["+point("월","13:00")+","+point("월","14:00")+","+point("월","15:00")+"]}";
        QueryConversation.Turn mixedSeries=turn(new QueryConversation(),"월요일 13시, 14:00, 15시 공학관 인원",f.screen,f,model);
        check.truth("목록 중간의 정형 시각도 전체 시점과 대조",mixedSeries.answer().getSummary().contains("13:00")&&mixedSeries.answer().getSummary().contains("14:00")&&mixedSeries.answer().getSummary().contains("15:00"));
        model.response=range.replace("14:00","15:00");
        check.truth("요청에 없는 끝점으로 바꾼 구간은 거부",turn(new QueryConversation(),"공학관 월요일 13시부터 14:00까지",f.screen,f,model).answer().getFirstQuery()==null);
        model.response="{\"action\":\"execute\",\"operation\":\"compare\",\"place\":\"공학관\",\"points\":["+point("월","13:00")+","+point("월","14:00")+"]}";
        check.truth("비교의 두 번째 시각 앵커는 허용",turn(new QueryConversation(),"공학관 월요일 13시와 14:00 인원 비교",f.screen,f,model).answer().getSecondQuery()!=null);
        check.truth("비교 전체에 없는 정형 시각은 거부",turn(new QueryConversation(),"공학관 월요일 13시와 15:00 인원 비교",f.screen,f,model).answer().getFirstQuery()==null);

        model.response="{\"action\":\"execute\",\"operation\":\"selection\"}";
        QueryConversation.Turn selected=turn(new QueryConversation(),"선택한 건물 요약",f.screen,f,model);
        QueryScreenContext changed=new QueryScreenContext("화",900,f.b,null,null);
        model.response="{\"action\":\"revise\",\"changes\":{\"metric\":\"occupancy_ratio\"}}";
        int before=model.calls;
        QueryConversation.Turn revised=turn(selected.conversation(),"인원 말고 점유율로",changed,f,model);
        ValidatedQuery q=revised.answer().getFirstQuery();
        check.truth("선택 건물 요약의 지표 정정도 실행 가능",q!=null);
        check.truth("선택 정정은 원래 건물 객체 보존",q!=null&&q.getBuilding()==f.a);
        check.truth("선택 정정은 원래 요일과 시각 보존",q!=null&&q.getDay().equals("월")&&q.getTimeMinutes()==632);
        check.truth("선택 정정은 요청 지표 적용",q!=null&&q.getMetric()==QueryCondition.Metric.OCCUPANCY_RATIO);
        check.same("선택 정정의 올바른 응답은 한 호출",before+1,model.calls);
        model.response="{\"action\":\"execute\",\"operation\":\"selection\"}";
        Floor originalFloor=f.campus.getFloor("A-3F");
        QueryConversation.Turn floor=turn(new QueryConversation(),"선택 층 요약",new QueryScreenContext("월",800,originalFloor,null),f,model);
        model.response="{\"action\":\"revise\",\"changes\":{\"metric\":\"occupancy_ratio\"}}";
        QueryConversation.Turn floorRevision=turn(floor.conversation(),"점유율로 바꿔",new QueryScreenContext("수",900,f.campus.getFloor("B-1F"),null),f,model);
        ValidatedQuery fq=floorRevision.answer().getFirstQuery();
        check.truth("선택 층 정정은 원래 층 객체 보존",fq!=null&&fq.getSelectedFloor()==originalFloor);
        check.truth("선택 층 정정은 원래 시점과 지표 보존",fq!=null&&fq.getDay().equals("월")&&fq.getTimeMinutes()==800&&fq.getMetric()==QueryCondition.Metric.OCCUPANCY_RATIO);
        if(fq!=null){
            model.response="{\"action\":\"revise\",\"changes\":{\"at\":{\"clock\":\"14:00\"}}}";
            ValidatedQuery tq=turn(floorRevision.conversation(),"시각만 14:00으로",changed,f,model).answer().getFirstQuery();
            check.truth("선택 요약의 시각 정정도 대상과 나머지 조건 유지",tq!=null&&tq.getSelectedFloor()==originalFloor&&tq.getDay().equals("월")&&tq.getTimeMinutes()==840&&tq.getMetric()==QueryCondition.Metric.OCCUPANCY_RATIO);
        }
        for(Link link:f.campus.getLinks())if(link.getType()==LinkType.STAIR){
            model.response="{\"action\":\"execute\",\"operation\":\"selection\"}";
            QueryConversation.Turn stair=turn(new QueryConversation(),"선택 계단 요약",new QueryScreenContext("월",800,(Floor)null,link),f,model);
            model.response="{\"action\":\"revise\",\"changes\":{\"metric\":\"occupancy_ratio\"}}";
            ValidatedQuery sq=turn(stair.conversation(),"점유율로 바꿔",changed,f,model).answer().getFirstQuery();
            check.truth("간선 선택 정정은 원래 간선 객체 보존",sq!=null&&sq.getSelectedLink()==link&&sq.getDay().equals("월")&&sq.getTimeMinutes()==800);
        }
        model.response="{\"action\":\"revise\",\"changes\":{\"metric\":\"occupancy_ratio\",\"place\":\"본관\"}}";
        check.truth("선택 지표 정정에 다른 대상을 섞어 주입하면 거부",turn(selected.conversation(),"선택 정정",changed,f,model).answer().getFirstQuery()==null);
        model.response="{\"action\":\"execute\",\"operation\":\"selection\",\"place\":\"공학관\",\"at\":\"screen\"}";
        check.truth("새 selection에 확정 상태 필드를 주입하면 거부",turn(new QueryConversation(),"선택 요약",f.screen,f,model).answer().getFirstQuery()==null);
    }

    /** 실제 오류 로그의 잘못된 필드·층 참조를 재생하며 자연어별 우회 규칙 없이 검사한다. */
    private static void meaningContractRegressions(Assertions check, Fixture f) throws Exception {
        Fake model = new Fake();
        QueryScreenContext active = new QueryScreenContext("월",840);
        for (String metric : Arrays.asList("count","occupancy_ratio")) {
            model.response = "{\"action\":\"execute\",\"operation\":\"rank\",\"place\":\"공학관\",\"at\":\"screen\",\"metric\":"+Json.quote(metric)+"}";
            QueryConversation.Turn ranked = turn(new QueryConversation(),"공학관 순위",active,f,model);
            check.truth("공통 순위 계약 실행 "+metric,ranked.answer().getFirstQuery()!=null);
            check.truth("순위 지표를 실행까지 보존 "+metric,ranked.answer().getFirstQuery()!=null
                    && ranked.answer().getFirstQuery().getMetric().name().equalsIgnoreCase(metric));
            model.response="{\"action\":\"revise\",\"changes\":{\"metric\":"+Json.quote("count".equals(metric)?"occupancy_ratio":"count")+"}}";
            QueryConversation.Turn revised=turn(ranked.conversation(),"기준을 바꾸면",f.screen,f,model);
            check.truth("공통 순위 지표 정정은 시점과 범위 유지",revised.answer().getFirstQuery()!=null
                    && revised.answer().getFirstQuery().getType()==QueryCondition.Type.SNAPSHOT_RANK
                    && revised.answer().getFirstQuery().getTimeMinutes()==840
                    && revised.answer().getFirstQuery().getMetric()!=ranked.answer().getFirstQuery().getMetric());
        }
        final String badRank="{\"action\":\"execute\",\"operation\":\"most_people\",\"place\":\"공학관\",\"at\":\"screen\",\"subjects\":[\"floor\"],\"criterion\":\"occupancy\"}";
        final String goodRank="{\"action\":\"execute\",\"operation\":\"rank\",\"place\":\"공학관\",\"at\":\"screen\",\"metric\":\"occupancy_ratio\"}";
        final int[] calls={0};
        QueryConversation.Turn repaired=new QueryConversation().answerSemantic("공학관에서 가장 혼잡한 층은 어디야?",active,f.prompt,f.flow,new QueryConversation.Interpreter(){
            public String interpret(String prompt){
                calls[0]++;
                if(calls[0]==2)check.truth("로그의 기준 충돌을 구체적으로 재해석 요청",prompt.contains("순위 operation과 지표가 충돌")&&prompt.contains("검증실패="));
                return calls[0]==1?badRank:goodRank;
            }
        });
        check.same("기준 충돌 보정은 한 번만",2,calls[0]);
        check.truth("충돌 필드 삭제로 인원 순위가 되지 않음",repaired.answer().getFirstQuery()!=null
                && repaired.answer().getFirstQuery().getMetric()==QueryCondition.Metric.OCCUPANCY_RATIO);
        for(String extra:Arrays.asList("",",\"metric\":\"count\",\"criterion\":\"occupancy\"",",\"metric\":\"invalid\"")){
            model.response="{\"action\":\"execute\",\"operation\":\"rank\",\"place\":\"공학관\",\"at\":\"screen\""+extra+"}";
            check.truth("순위의 미확정 또는 모순 기준 거부",turn(new QueryConversation(),"공학관 순위",active,f,model).answer().getFirstQuery()==null);
        }
        model.response="{\"action\":\"execute\",\"operation\":\"count\",\"place\":\"공학관\",\"floor\":\"3층\",\"at\":\"screen\"}";
        QueryConversation.Turn floor=turn(new QueryConversation(),"공학관 3층 인원",active,f,model);
        final String comparison="{\"action\":\"execute\",\"operation\":\"compare\",\"place\":\"공학관\",\"metric\":\"occupancy_ratio\",\"floor_scope\":\"all\",\"subjects\":[\"floor\"],\"points\":["+point("월","11:00")+","+point("월","13:00")+"]}";
        final String stale=comparison.replace("\"floor_scope\":\"all\"","\"floor\":\"@previous\"");
        for(QueryConversation conversation:Arrays.asList(new QueryConversation(),floor.conversation())){
            final int[] attempts={0};
            QueryConversation.Turn compared=conversation.answerSemantic("월요일 11:00과 13:00 공학관 층별 점유율 비교해줘",active,f.prompt,f.flow,new QueryConversation.Interpreter(){
                public String interpret(String prompt){
                    attempts[0]++;
                    if(attempts[0]==2)check.truth("없는 참조와 오래된 층 모두 새 조회 규격으로 보정",prompt.contains("execute의 floor=@previous는 허용되지 않습니다"));
                    return attempts[0]==1?stale:comparison;
                }
            });
            check.same("불필요 이전 층 참조는 한 번 보정",2,attempts[0]);
            check.truth("전체 층 비교에 이전 3층이 섞이지 않음",compared.answer().getFirstQuery()!=null
                    && compared.answer().getFirstQuery().getSelectedFloor()==null&&compared.answer().getSecondQuery()!=null);
        }
        model.response=comparison.replace("\"floor_scope\":\"all\"","\"floor_scope\":\"all\",\"floor\":\"3층\"");
        check.truth("전체 층과 특정 층의 동시 지정 거부",turn(floor.conversation(),"공학관 층별 비교",active,f,model).answer().getFirstQuery()==null);
        model.response=comparison.replace("\"floor_scope\":\"all\"","\"floor_scope\":\"single\",\"floor\":\"3층\"");
        check.truth("명시 특정 층 비교는 계속 지원",turn(floor.conversation(),"공학관 3층 비교",active,f,model).answer().getFirstQuery().getSelectedFloor()==f.campus.getFloor("A-3F"));
        model.response="{\"action\":\"revise\",\"changes\":{\"metric\":\"occupancy_ratio\"}}";
        check.truth("실제 같은 층 후속 지표 변경 유지",turn(floor.conversation(),"그 층 점유율로",f.screen,f,model).answer().getFirstQuery().getSelectedFloor()==f.campus.getFloor("A-3F"));
        model.response="{\"action\":\"revise\",\"changes\":{\"place\":\"본관\"}}";
        QueryConversation.Turn failed=turn(floor.conversation(),"본관은",active,f,model);
        check.truth("건물 변경에 이전 층을 자동 적용하지 않음",failed.answer().getFirstQuery()==null);
        model.response=goodRank;
        turn(failed.conversation(),"공학관 혼잡 순위",active,f,model);
        check.truth("실패 질문과 마지막 성공 조회를 별도로 전달",model.prompt.contains("직전실패질문=\"본관은\"")&&model.prompt.contains("\"floor\":\"3층\""));
        model.response="{\"action\":\"revise\",\"changes\":{\"place\":\"본관\",\"floor_scope\":\"all\"}}";
        check.truth("건물 변경과 전체 층 해제의 명시적 정정 허용",turn(floor.conversation(),"본관 전체로",active,f,model).answer().getFirstQuery().getSelectedFloor()==null);
        model.response="{\"action\":\"revise\",\"changes\":{\"place\":\"본관\",\"floor\":\"1층\"}}";
        check.truth("건물과 층을 명시한 정정 허용",turn(floor.conversation(),"본관 1층으로",active,f,model).answer().getFirstQuery().getSelectedFloor()==f.campus.getFloor("B-1F"));
        model.response=comparison.replace("\"metric\":\"occupancy_ratio\"","\"criterion\":\"occupancy\"");
        QueryConversation.Turn ratioCompare=turn(new QueryConversation(),"공학관 층별 비교",active,f,model);
        check.truth("비교의 지표 동의어도 같은 계약으로 정규화",ratioCompare.answer().getFirstQuery()!=null
                && ratioCompare.answer().getFirstQuery().getMetric()==QueryCondition.Metric.OCCUPANCY_RATIO);
        model.response="{\"action\":\"revise\",\"changes\":{\"metric\":\"count\",\"criterion\":\"people\"}}";
        QueryConversation.Turn peopleCompare=turn(ratioCompare.conversation(),"사람 수 기준으로는",active,f,model);
        check.truth("비교 후속의 일치하는 metric/criterion 모두 허용",peopleCompare.answer().getFirstQuery()!=null
                && peopleCompare.answer().getFirstQuery().getMetric()==QueryCondition.Metric.COUNT
                && peopleCompare.answer().getSecondQuery()!=null&&peopleCompare.answer().getFirstQuery().getSelectedFloor()==null);
        model.response="{\"action\":\"revise\",\"changes\":{\"metric\":\"count\",\"criterion\":\"occupancy\"}}";
        check.truth("비교 후속의 모순 지표는 여전히 거부",turn(ratioCompare.conversation(),"기준 변경",active,f,model).answer().getFirstQuery()==null);
        final int[] nullCalls={0};
        QueryConversation.Turn nullRepair=new QueryConversation().answerSemantic("공학관 층별 비교",active,f.prompt,f.flow,new QueryConversation.Interpreter(){
            public String interpret(String prompt){nullCalls[0]++;
                return nullCalls[0]==1?comparison.replace("\"floor_scope\":\"all\"","\"floor\":null"):comparison;}
        });
        check.same("선택적 층 null은 불필요한 보정 없이 처리",1,nullCalls[0]);
        check.truth("선택적 층 null은 전체 층 비교",nullRepair.answer().getFirstQuery()!=null&&nullRepair.answer().getFirstQuery().getSelectedFloor()==null);
        model.response=comparison.replace("\"floor_scope\":\"all\"","\"floor_scope\":\"single\",\"floor\":\"3층\"");
        QueryConversation.Turn single=turn(new QueryConversation(),"공학관 3층 비교",active,f,model);
        for(String extra:Arrays.asList("",",\"operation\":\"compare\",\"floor_scope\":\"all\"")){
            model.response="{\"action\":\"revise\",\"changes\":{\"floor\":null"+extra+"}}";
            QueryConversation.Turn all=turn(single.conversation(),"전체 층으로 비교",active,f,model);
            check.truth("실제 null 층 해제와 중복 기능명 정정 보존",all.answer().getFirstQuery()!=null
                    && all.answer().getFirstQuery().getSelectedFloor()==null&&all.answer().getSecondQuery()!=null
                    && all.answer().getFirstQuery().getMetric()==QueryCondition.Metric.OCCUPANCY_RATIO);
        }
        model.response="{\"action\":\"revise\",\"changes\":{\"floor\":null,\"metric\":\"occupancy_ratio\"},\"discarded\":[{\"text\":\"3층\",\"occurrence\":1}]}";
        int repeatCompareBefore=model.calls;
        QueryConversation.Turn sameComparison=turn(ratioCompare.conversation(),"층은 3층으로 했다가 취소하고 전체 층. 지표는 인원 아냐 점유율임",active,f,model);
        check.truth("이미 전체 층인 상태의 층 취소도 정상 비교",sameComparison.answer().getFirstQuery()!=null
                && sameComparison.answer().getFirstQuery().getSelectedFloor()==null&&sameComparison.answer().getSecondQuery()!=null);
        check.same("이미 전체 층인 비교는 재해석 없이 실행",repeatCompareBefore+1,model.calls);
        check.truth("동일 비교는 양쪽 시점과 지표 보존",sameComparison.answer().getFirstQuery()!=null
                &&sameComparison.answer().getFirstQuery().getTimeMinutes()==660
                &&sameComparison.answer().getSecondQuery().getTimeMinutes()==780
                &&sameComparison.answer().getFirstQuery().getMetric()==QueryCondition.Metric.OCCUPANCY_RATIO);
        for(String badNull:Arrays.asList(
                "{\"action\":\"revise\",\"changes\":{\"floor\":null,\"floor_scope\":\"single\"}}",
                comparison.replace("\"occupancy_ratio\"","null"),
                comparison.replace("[\"floor\"]","[null]"),
                comparison.replace("\"day\":\"월\"","\"day\":null"),
                "{\"action\":\"revise\",\"changes\":{\"metric\":null}}")){
            model.response=badNull;
            check.truth("다른 필드/배열 null과 층 범위 모순은 계속 거부",turn(single.conversation(),"비교",active,f,model).answer().getFirstQuery()==null);
        }
        for(String invalidSubject:Arrays.asList("[\"stair\"]","[\"floor\",\"walk\"]")){
            model.response=comparison.replace("[\"floor\"]",invalidSubject);
            check.truth("비교에서 미지원 대상을 무시하지 않음",turn(new QueryConversation(),"공학관 비교",active,f,model).answer().getFirstQuery()==null);
        }
    }

    private static void followupContractRegressions(Assertions check,Fixture f)throws Exception{
        Fake model=new Fake();
        String redundant=count("공학관","{\"basis\":\"screen\",\"offset_days\":0,\"day\":\"월\",\"clock\":\"14:00\"}");
        model.response=redundant;
        QueryConversation.Turn normal=turn(new QueryConversation(),"공학관 월요일 14:00 인원",f.screen,f,model);
        check.truth("같은 요일의 day/offset 중복은 정규화",normal.answer().getFirstQuery()!=null&&normal.answer().getFirstQuery().getTimeMinutes()==840);
        check.same("같은 의미 중복은 한 호출",1,model.calls);
        model.response=redundant.replace("\"day\":\"월\"","\"day\":\"화\"");
        check.truth("day/offset 모순은 계속 거부",turn(new QueryConversation(),"공학관 인원",f.screen,f,model).answer().getFirstQuery()==null);
        model.response="{\"action\":\"execute\",\"operation\":\"count\",\"place\":\"공학관\"}";
        check.same("단일 현황의 생략 at는 현재 화면",632,turn(new QueryConversation(),"공학관 인원",f.screen,f,model).answer().getFirstQuery().getTimeMinutes());
        model.response=count("공학관",point("월","14:00"));
        check.truth("다중 시각 중 불일치 하나라도 있으면 차단",turn(new QueryConversation(),"공학관 13:00 말고 14:00",f.screen,f,model).answer().getFirstQuery()==null);
        check.truth("여러 건물 중 임의로 하나만 선택하지 않음",turn(new QueryConversation(),"본관 말고 공학관",f.screen,f,model).answer().getFirstQuery()==null);
        model.response="{\"action\":\"execute\",\"operation\":\"count\",\"place\":\"공학관\",\"at\":\"screen\",\"discarded\":[{\"text\":\"본관\",\"occurrence\":1}]}";
        check.truth("취소한 장소를 표시하면 나머지 등록 장소로 조회",turn(new QueryConversation(),"본관 말고 공학관",f.screen,f,model).answer().getFirstQuery()!=null);
        String query="{\"action\":\"execute\",\"operation\":\"floor\",\"place\":\"공학관\",\"floor\":\"3층\",\"at\":\"screen\"}";
        String excluded=query.substring(0,query.length()-1)+",\"discarded\":[{\"text\":\"09:30\",\"occurrence\":1}]}";
        model.response="```json\n"+query+"\n```";
        check.truth("의미 JSON 단일 코드 블록은 정규화",turn(new QueryConversation(),"공학관 3층",f.screen,f,model).answer().getFirstQuery()!=null);
        model.response=query.substring(0,query.length()-1)+",\"discarded\":[{\"text\":\"총 이동시간\",\"occurrence\":1}]}";
        check.truth("앵커와 겹치지 않는 일반 취소 표현은 무해하게 처리",turn(new QueryConversation(),"공학관 3층 인원 총 이동시간 아님",f.screen,f,model).answer().getFirstQuery()!=null);
        model.response=query.substring(0,query.length()-1)+",\"discarded\":[{\"text\":\"3\",\"occurrence\":1}]}";
        check.truth("부분 문자열로 층 토큰 삭제 금지",turn(new QueryConversation(),"공학관 3층",f.screen,f,model).answer().getFirstQuery()==null);
        model.response=query;
        check.truth("등록 층의 F 표기도 검증 가능",turn(new QueryConversation(),"공학관 3F",f.screen,f,model).answer().getFirstQuery()!=null);
        model.response=excluded;
        QueryScreenContext now=new QueryScreenContext("화",874);
        QueryConversation.Turn cancelled=turn(new QueryConversation(),"공학관 3층 09:30 말고 지금 화면 시각",now,f,model);
        check.truth("취소한 시각 대신 화면 시각 조회",cancelled.answer().getFirstQuery()!=null&&cancelled.answer().getFirstQuery().getTimeMinutes()==874);
        model.response=query;
        check.truth("취소 표시 없는 시각 모순은 그대로 차단",turn(new QueryConversation(),"공학관 3층 09:30",now,f,model).answer().getFirstQuery()==null);
        for(String token:Arrays.asList("공학관 3층","09:31")){
            model.response=excluded.replace("\"text\":\"09:30\"","\"text\":"+Json.quote(token));
            check.truth("임의 문장/원문 없는 토큰 제외 금지",turn(new QueryConversation(),"공학관 3층 09:30 말고 지금",now,f,model).answer().getFirstQuery()==null);
        }
        model.response=excluded.replace("\"occurrence\":1","\"occurrence\":2");
        check.truth("없는 발생 번호로 검증 우회 금지",turn(new QueryConversation(),"공학관 3층 09:30 말고 지금",now,f,model).answer().getFirstQuery()==null);
        model.response=query.substring(0,query.length()-1)+",\"discarded\":[{\"text\":\"3층\",\"occurrence\":1},{\"text\":\"1층\",\"occurrence\":1}]}";
        check.truth("중복 층 토큰 중 취소 위치만 제외",turn(new QueryConversation(),"공학관 3층 말고 1층 아니 3층 맞다",now,f,model).answer().getFirstQuery()!=null);
        String compare="{\"action\":\"execute\",\"operation\":\"compare\",\"place\":\"공학관\",\"metric\":\"occupancy_ratio\",\"points\":["+point("월","11:00")+","+point("월","13:00")+"]}";
        model.response=compare;
        QueryConversation.Turn base=turn(new QueryConversation(),"공학관 월요일 11:00과 13:00 비교",now,f,model);
        model.response="{\"action\":\"revise\",\"changes\":{\"metric\":\"occupancy_ratio\"}}";
        check.truth("명시3층을 빠뜨린 전체 층 비교 실행 차단",turn(base.conversation(),"3층 유지하면서 비율로",now,f,model).answer().getFirstQuery()==null);
        final int[] attempts={0};
        QueryConversation.Turn repaired=base.conversation().answerSemantic("3층 유지하면서 비율로",now,f.prompt,f.flow,new QueryConversation.Interpreter(){
            public String interpret(String prompt){attempts[0]++;if(attempts[0]==2)check.truth("층 누락 보정 원인 전달",prompt.contains("명시 층이 조회에서 누락"));
                return attempts[0]==1?"{\"action\":\"revise\",\"changes\":{\"metric\":\"occupancy_ratio\"}}":"{\"action\":\"revise\",\"changes\":{\"floor\":\"3층\",\"metric\":\"occupancy_ratio\"}}";}
        });
        check.truth("층 누락 보정 후3층만 비교",repaired.answer().getFirstQuery()!=null&&repaired.answer().getFirstQuery().getSelectedFloor()==f.campus.getFloor("A-3F"));
        check.same("층 누락도 한 번만 재해석",2,attempts[0]);
        QueryConversation original=new QueryConversation();
        model.response="{";
        QueryConversation.Turn failed=turn(original,"공학관 월요일 14:00 점유율 순위",now,f,model);
        model.response="{\"action\":\"unsupported\",\"reason\":\"general\"}";
        QueryConversation.Turn failedAgain=turn(failed.conversation(),"아까 비율 그대로",now,f,model);
        check.truth("첫 실패 질문도 다음 모델 문맥에 보존",model.prompt.contains("최근질문=[{")&&model.prompt.contains("공학관 월요일 14:00 점유율 순위"));
        turn(failedAgain.conversation(),"그 시간 다시",now,f,model);
        check.truth("여러 후속 뒤에도 첫 질문과 중간 후속 보존",model.prompt.contains("공학관 월요일 14:00 점유율 순위")&&model.prompt.contains("아까 비율 그대로"));
        turn(original,"새 대화",now,f,model);
        check.truth("대화 이력은 원래 세션을 변이하지 않음",model.prompt.contains("최근질문=[]"));
        model.response="{\"action\":\"unsupported\",\"reason\":\"sunday\"}";
        check.truth("일요일은 구체적인 지원 한계 안내",turn(original,"일요일 공학관",now,f,model).answer().getSummary().contains("일요일"));
        model.response="{\"action\":\"unsupported\",\"reason\":\"calendar\"}";
        check.truth("달력 날짜는 요일과 시각 요청",turn(original,"2030년 4월 1일",now,f,model).answer().getSummary().contains("요일과 시각"));
        model.response="{\"action\":\"clarify\",\"operation\":\"floor\",\"missing\":[\"place\",\"floor\",\"at\"],\"message\":\"임의문구출력금지\"}";
        QueryFlow.ChatAnswer clarification=turn(original,"거기 그 층 그때",now,f,model).answer();
        check.truth("모델의 자유 확인 문구 대신 앱 누락 안내 사용",clarification.getSummary().contains("조회할 층")&&!clarification.getSummary().contains("임의문구"));
    }

    private static void orderedPointRegressions(Assertions check,Fixture f)throws Exception {
        Fake model=new Fake();QueryScreenContext active=new QueryScreenContext("화",874);
        model.response="{\"action\":\"execute\",\"operation\":\"compare\",\"place\":\"공학관\",\"floor\":\"3층\",\"metric\":\"occupancy_ratio\",\"points\":["+point("목","10:00")+","+point("수","14:00")+"]}";
        QueryConversation.Turn base=turn(new QueryConversation(),"공학관 목요일10:00과수요일14:00 3층 점유율 비교",active,f,model);
        ValidatedQuery seed=base.answer().getFirstQuery(),second=base.answer().getSecondQuery();
        check.truth("비교는 시간순으로 정렬하지 않고 입력 순서 유지",seed!=null&&seed.getDay().equals("목")&&seed.getTimeMinutes()==600&&second!=null&&second.getDay().equals("수")&&second.getTimeMinutes()==840);
        model.response="{\"action\":\"revise\",\"changes\":{\"point_changes\":[{\"index\":1,\"clock\":\"11:00\"}]}}";
        QueryConversation.Turn first=turn(base.conversation(),"첫10:00만11:00으로 둘째14:00유지",active,f,model);
        ValidatedQuery changed=first.answer().getFirstQuery();second=first.answer().getSecondQuery();
        check.truth("첫 시각 변경에서 목요일과 둘째 수요일 시점 보존",changed!=null&&changed.getDay().equals("목")&&changed.getTimeMinutes()==660&&second!=null&&second.getDay().equals("수")&&second.getTimeMinutes()==840);
        check.truth("부분 시점 변경은 건물 층 지표 보존",changed!=null&&changed.getBuilding()==seed.getBuilding()&&changed.getSelectedFloor()==seed.getSelectedFloor()&&changed.getMetric()==seed.getMetric());
        check.truth("기존 대화의 시점은 변이하지 않음",seed.getDay().equals("목")&&seed.getTimeMinutes()==600);
        model.response="{\"action\":\"revise\",\"changes\":{\"point_changes\":[{\"index\":2,\"day\":\"금\"}]}}";
        QueryFlow.ChatAnswer answer=turn(first.conversation(),"둘째 요일만 금요일",active,f,model).answer();
        changed=answer.getFirstQuery();second=answer.getSecondQuery();
        check.truth("둘째 요일만 정정하면 시각과 첫 시점 보존",changed!=null&&changed.getDay().equals("목")&&changed.getTimeMinutes()==660&&second!=null&&second.getDay().equals("금")&&second.getTimeMinutes()==840);
        model.response="{\"action\":\"revise\",\"changes\":{\"point_changes\":[{\"index\":2,\"basis\":\"screen\"}]}}";
        answer=turn(first.conversation(),"둘째는 지금 화면",active,f,model).answer();
        changed=answer.getFirstQuery();second=answer.getSecondQuery();
        check.truth("명시적 기준 정정은 해당 시점 전체 참조",changed!=null&&changed.getDay().equals("목")&&changed.getTimeMinutes()==660&&second!=null&&second.getDay().equals("화")&&second.getTimeMinutes()==874);
        for(String patch:Arrays.asList("[]","[{\"index\":0,\"clock\":\"11:00\"}]","[{\"index\":3,\"clock\":\"11:00\"}]","[{\"index\":1}]","[{\"index\":1,\"clock\":\"11:00\"},{\"index\":1,\"day\":\"금\"}]","[{\"index\":1,\"unknown\":\"x\"}]")) {
            model.response="{\"action\":\"revise\",\"changes\":{\"point_changes\":"+patch+"}}";
            check.truth("빈 변경 중복 번호 범위 초과 미지원 필드는 거부",turn(base.conversation(),"시점 변경",active,f,model).answer().getFirstQuery()==null);
        }
        model.response="{\"action\":\"revise\",\"changes\":{\"points\":[\"screen\",\"screen\"],\"point_changes\":[{\"index\":1,\"clock\":\"11:00\"}]}}";
        check.truth("전체 교체와 부분 변경은 동시 적용 금지",turn(base.conversation(),"시점 변경",active,f,model).answer().getFirstQuery()==null);
        model.response="{\"action\":\"revise\",\"changes\":{\"points\":[{\"clock\":\"reference\"},{\"clock\":\"reference\"}]},\"discarded\":[{\"text\":\"09:30\",\"occurrence\":1}]}";
        answer=turn(first.conversation(),"09:30은 취소한 예시고 두 시점 모두 지금 화면",active,f,model).answer();
        changed=answer.getFirstQuery();second=answer.getSecondQuery();
        check.truth("기준 없는 단독 reference는 양쪽 모두 현재 화면 전체 시점",changed!=null&&changed.getDay().equals("화")&&changed.getTimeMinutes()==874&&second!=null&&second.getDay().equals("화")&&second.getTimeMinutes()==874);
        model.response="{\"action\":\"revise\",\"changes\":{\"points\":[{\"day\":\"목\",\"clock\":\"reference\"},\"screen\"]}}";
        check.truth("명시 요일이 있는 reference를 화면으로 추정하지 않음",turn(base.conversation(),"시점 변경",active,f,model).answer().getFirstQuery()==null);
        model.response="{\"action\":\"revise\",\"changes\":{\"points\":[{\"offset_days\":1,\"clock\":\"reference\"},\"screen\"]}}";
        check.truth("기준 없는 일자 이동을 화면으로 추정하지 않음",turn(base.conversation(),"시점 변경",active,f,model).answer().getFirstQuery()==null);
        model.response=count("공학관","\"screen\"");
        QueryConversation.Turn count=turn(new QueryConversation(),"공학관 지금 인원",active,f,model);
        model.response="{\"action\":\"revise\",\"changes\":{\"point_changes\":[{\"index\":1,\"clock\":\"11:00\"}]}}";
        check.truth("단일 현황에는 여러 시점 부분 변경 적용 금지",turn(count.conversation(),"시점 변경",active,f,model).answer().getFirstQuery()==null);
    }

    private static void discardedCompatibilityRegressions(Assertions check,Fixture f)throws Exception{
        Fake model=new Fake();QueryScreenContext active=new QueryScreenContext("월",840);
        String exclusion="[{\"text\":\"4층\",\"occurrence\":1}]";
        String compare="{\"action\":\"execute\",\"operation\":\"compare\",\"place\":\"공학관\",\"metric\":\"count\",\"points\":["+point("월","11:00")+","+point("월","13:00")+"]}";
        model.response=compare;
        QueryConversation.Turn base=turn(new QueryConversation(),"공학관 시점 비교",active,f,model);
        String nested="{\"action\":\"revise\",\"changes\":{\"floor\":\"3층\",\"metric\":\"occupancy_ratio\",\"discarded\":"+exclusion+"}}";
        model.response=nested;int before=model.calls;
        QueryConversation.Turn changed=turn(base.conversation(),"층은4층 하자 아니3층 인원 말고 비율",active,f,model);
        check.truth("changes 안의 취소 표시를 정규화해3층 비교",changed.answer().getFirstQuery()!=null&&changed.answer().getFirstQuery().getSelectedFloor()==f.campus.getFloor("A-3F"));
        check.truth("정규화해도 실제 선택 지표 보존",changed.answer().getFirstQuery()!=null&&changed.answer().getFirstQuery().getMetric()==QueryCondition.Metric.OCCUPANCY_RATIO);
        check.same("메타데이터 위치 차이로 재호출하지 않음",before+1,model.calls);
        model.response=nested.substring(0,nested.length()-1)+",\"discarded\":"+exclusion+"}";
        check.truth("최상위와 정정에 같은 표시 동시 명시 허용",turn(base.conversation(),"4층 말고3층 점유율",active,f,model).answer().getFirstQuery()!=null);
        model.response=nested.substring(0,nested.length()-1)+",\"discarded\":[{\"text\":\"3층\",\"occurrence\":1}]}";
        check.truth("최상위와 정정의 취소 범위가 다르면 거부",turn(base.conversation(),"4층 말고3층 점유율",active,f,model).answer().getFirstQuery()==null);
        model.response="{\"action\":\"execute\",\"operation\":\"rank\",\"place\":\"공학관\",\"metric\":\"occupancy_ratio\",\"at\":\"screen\",\"discarded\":[{\"text\":\"본관 3층\",\"occurrence\":1}]}";
        check.truth("장소와 층을 통째로 포함한 인용 구절 허용",turn(new QueryConversation(),"본관 3층은 예시고 공학관의 혼잡층",active,f,model).answer().getFirstQuery()!=null);
        model.response="{\"action\":\"execute\",\"operation\":\"count\",\"place\":\"본관\",\"floor\":\"1층\",\"at\":\"screen\",\"discarded\":[{\"text\":\"그 3층\",\"occurrence\":1}]}";
        check.truth("지시어가 붙어도 층 토큰 전체를 포함하면 허용",turn(new QueryConversation(),"그 3층 취소 지금 본관1층 인원",active,f,model).answer().getFirstQuery()!=null);
        model.response=compare.replace("\"metric\":\"count\"","\"metric\":\"occupancy_ratio\",\"floor\":\"3층\"");
        QueryConversation.Turn selected=turn(new QueryConversation(),"공학관3층 비교",active,f,model);
        model.response="{\"action\":\"revise\",\"changes\":{\"floor\":null}}";
        check.truth("명시적 층 해제는 같은 취소 표시를 다시 요구하지 않음",turn(selected.conversation(),"3층은 잠깐 잊고 전 층",active,f,model).answer().getFirstQuery()!=null);
        check.truth("다른 층 번호까지 자동으로 취소하지 않음",turn(selected.conversation(),"1층 얘긴 취소 전 층",active,f,model).answer().getFirstQuery()==null);
        model.response="{\"action\":\"revise\",\"changes\":{\"points\":["+point("월","12:00")+","+point("월","13:00")+"]}}";
        QueryConversation.Turn timeChanged=turn(base.conversation(),"앞의11:00은12:00으로 뒤13:00은그대로",active,f,model);
        check.truth("정정에서 교체한 이전 시각은 새 시각과 중복 강제하지 않음",timeChanged.answer().getFirstQuery()!=null&&timeChanged.answer().getFirstQuery().getTimeMinutes()==720);
        check.truth("이전 조건과 무관한 시각은 취소로 추정하지 않음",turn(base.conversation(),"09:30말고12:00과13:00",active,f,model).answer().getFirstQuery()==null);
        model.response="{\"action\":\"execute\",\"operation\":\"count\",\"place\":\"본관\",\"floor\":\"1층\",\"at\":\"screen\",\"discarded\":[{\"text\":\"그 3 층 얘긴 취소\",\"occurrence\":1}]}";
        check.truth("취소 구절의 띄어쓰기 차이는 원문 위치로 대응",turn(new QueryConversation(),"그 3층 얘긴 취소 지금본관1층",active,f,model).answer().getFirstQuery()!=null);
        String floor="{\"action\":\"execute\",\"operation\":\"floor\",\"place\":\"공학관\",\"floor\":\"3층\",\"at\":\"screen\",\"discarded\":[{\"text\":\"3\",\"occurrence\":1}]}";
        model.response=floor;
        check.truth("층 토큰 일부만 삭제하는 우회는 계속 차단",turn(new QueryConversation(),"공학관3층",active,f,model).answer().getFirstQuery()==null);
        model.response=floor.replace("\"text\":\"3\"","\"text\":\"공학\"");
        check.truth("등록 장소 토큰 일부만 삭제하는 우회 차단",turn(new QueryConversation(),"공학관3층",active,f,model).answer().getFirstQuery()==null);
    }

    private static QueryConversation.Turn turn(QueryConversation c,String question,QueryScreenContext screen,Fixture f,Fake model)throws Exception{
        return c.answerSemantic(question,screen,f.prompt,f.flow,model);
    }
    private static String point(String day,String clock){return "{\"day\":"+Json.quote(day)+",\"clock\":"+Json.quote(clock)+"}";}
    private static String relative(String basis,int days,String clock){return "{\"basis\":"+Json.quote(basis)+",\"offset_days\":"+days+",\"clock\":"+Json.quote(clock)+"}";}
    private static String count(String place,String at){return "{\"action\":\"execute\",\"operation\":\"count\",\"place\":"+Json.quote(place)+",\"at\":"+at+"}";}
    private static String clarify(String operation,String missing,boolean continuation){return "{\"action\":\"clarify\",\"operation\":"+Json.quote(operation)+",\"missing\":["+Json.quote(missing)+"],\"continuation\":"+continuation+"}";}
    static final class Fake implements QueryConversation.Interpreter {
        String response,prompt;int calls;
        public String interpret(String prompt){this.prompt=prompt;calls++;return response;}
    }
    static final class Fixture {
        final Campus campus=new Campus(); final Building a=new Building("A","공학관",PlaceKind.LECTURE,0,0),b=new Building("B","본관",PlaceKind.LECTURE,1,1);
        final SimulationEngine engine;final QueryPrompt prompt;final QueryFlow flow;final QueryScreenContext screen;
        Fixture(){
            campus.addBuilding(a);campus.addBuilding(b);
            Floor a1=new Floor("A-1F",a,"1",100,1),a3=new Floor("A-3F",a,"3",100,1),b1=new Floor("B-1F",b,"1",100,1);
            campus.addFloor(a1);campus.addFloor(a3);campus.addFloor(b1);
            campus.addLink(new Link(LinkType.STAIR,a1,a3,40,20));campus.addLink(new Link(LinkType.WALK,a1,b1,20,0));
            Student student=new Student("PRIVATE-STUDENT","가상개인","",1,a1,1);student.getTimeTable().add(new Schedule("월",780,900,a3,"","수업"));
            engine=new SimulationEngine(campus,Collections.singletonList(student));
            CampusLayout layout=new CampusLayout();prompt=new QueryPrompt(campus,layout,Collections.singletonList(student));
            flow=new QueryFlow(new QueryValidator(campus,layout),new QueryService(campus,engine,engine.getCongestionAnalyzer(),QueryDataContext.localCsv(),layout));
            screen=new QueryScreenContext("월",632,a,null,null);
        }
    }
}
