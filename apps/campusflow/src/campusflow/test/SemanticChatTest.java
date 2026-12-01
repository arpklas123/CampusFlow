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

/** 실제 API 없이 앱의 새 의미 해석 경계/맥락/조회·카드 계약을 검사한다. */
public final class SemanticChatTest implements TestSuite {
    public String getName() { return "LLM 중심 해석·대화 맥락·실행 검증"; }
    public void run(Assertions check) throws Exception {
        Fixture f = new Fixture(); Fake model = new Fake();
        model.response = execute("공학관", "월", "14:00");
        QueryConversation.Turn first = new QueryConversation().answerSemantic(
                "월요일 14:00 공학관 몇 명쯤 있을까?", f.screen, f.prompt, f.flow, model);
        check.same("처음 보는 자연 표현도 모델에 전달", 1, model.calls);
        check.truth("수치 카드를 기존 계약으로 반환", first.answer().getFirstQuery()!=null && !first.answer().getSnapshotSections().isEmpty());
        check.same("수치는 같은 엔진의 건물 인원", f.engine.snapshotAt("월",840).getOccupancy().getBuildingCount(f.a),
                first.answer().getSnapshotSections().get(0).rows().get(0).getCount());
        check.truth("현재 화면 맥락 전달", model.prompt.contains("\"time\":\"10:32\""));
        check.truth("프롬프트에 비공개 명부 없음", !model.prompt.contains("PRIVATE-STUDENT") && !model.prompt.contains("가상개인"));
        model.response=execute("본관","월","14:00");
        QueryConversation.Turn followed=first.conversation().answerSemantic("그 시간에 본관은?",new QueryScreenContext("화",900),f.prompt,f.flow,model);
        check.truth("모델이 이전 확정 조건을 받음",model.prompt.contains("이전조회={") && model.prompt.contains("\"time\":\"14:00\""));
        check.same("화면이 바뀌어도 후속 시점 유지",840,followed.answer().getFirstQuery().getTimeMinutes());
        check.same("새 장소를 기존 조회/이동 대상으로 연결", "B", followed.answer().getFirstQuery().getBuilding().getId());
        model.response="{\"action\":\"explain\",\"topic\":\"occupancy\"}";
        QueryConversation.Turn explanation=followed.conversation().answerSemantic("이 수치는 무슨 뜻이야?",f.screen,f.prompt,f.flow,model);
        check.truth("설명은 검증된 지표 설명으로 반환",explanation.answer().getSummary().contains("등록 정원"));
        check.truth("설명은 가짜 조회 카드 없음",explanation.answer().getFirstQuery()==null);
        model.response="{\"action\":\"unsupported\"}";
        check.truth("없는 엘베 전용 조회를 다른 집계로 실행하지 않음",new QueryConversation().answerSemantic("엘베 몇 명 기다려?",f.screen,f.prompt,f.flow,model).answer().getFirstQuery()==null);
        model.response="{\"action\":\"clarify\",\"message\":\"어느 요일로 조회할까요?\"}";
        QueryConversation.Turn pending=new QueryConversation().answerSemantic("공학관 14:00 몇 명?",f.screen,f.prompt,f.flow,model);
        check.truth("확인 질문에는 조회 카드 없음",pending.answer().getFirstQuery()==null);
        model.response=execute("공학관","월","14:00");
        QueryConversation.Turn completed=pending.conversation().answerSemantic("월요일",new QueryScreenContext("화",900),f.prompt,f.flow,model);
        check.truth("확인 중 원 질문과 확인 내용을 전달",model.prompt.contains("공학관 14:00 몇 명?") && model.prompt.contains("어느 요일"));
        check.same("짧은 확인 답변도 모델 해석으로 완료",840,completed.answer().getFirstQuery().getTimeMinutes());
        model.response="{\"action\":\"clarify\",\"message\":\"어느 건물인가요?\"}";
        pending=new QueryConversation().answerSemantic("지금 몇 명이야?",f.screen,f.prompt,f.flow,model);
        model.response="{\"action\":\"execute\",\"query_type\":\"building_count\",\"building_id\":\"공학관\",\"use_screen_time\":true,\"time_context\":\"pending\",\"targets\":[\"floor\"],\"metric\":\"count\"}";
        completed=pending.conversation().answerSemantic("공학관",new QueryScreenContext("화",900),f.prompt,f.flow,model);
        check.same("확인 중 화면 시점은 처음 캡처한 시각",632,completed.answer().getFirstQuery().getTimeMinutes());
        check.same("확인 중 요일도 캡처한 기준", "월",completed.answer().getFirstQuery().getDay());
        model.response="{\"action\":\"execute\",\"query_type\":\"floor_snapshot\",\"building_id\":\"공학관\",\"floor\":\"3층\",\"use_screen_time\":true,\"targets\":[\"floor\"],\"metric\":\"count\"}";
        QueryConversation.Turn floor=new QueryConversation().answerSemantic("본관 말고 공학관 3층은 몇 명이야?",f.screen,f.prompt,f.flow,model);
        check.same("부정/수정 문장의 의미를 정규식으로 덮어쓰지 않음","A-3F",floor.answer().getFirstQuery().getSelectedFloor().getId());
        check.truth("특정 층 추천도 카드 계약 유지",!floor.answer().getSnapshotSections().isEmpty());
        model.response="{\"action\":\"execute\",\"query_type\":\"time_range\",\"building_id\":\"공학관\",\"day\":\"월\",\"time\":\"13:00\",\"end_time\":\"14:00\",\"targets\":[\"floor\"],\"metric\":\"count\"}";
        QueryConversation.Turn range=new QueryConversation().answerSemantic("공학관 월요일 13시부터 14시까지 훑어줘",f.screen,f.prompt,f.flow,model);
        check.truth("구간도 기존 엔진 조회",range.answer().getEvidence().contains("61회"));
        model.response=execute("본관","월","13:00");
        range.conversation().answerSemantic("그 구간 시작에 본관은?",f.screen,f.prompt,f.flow,model);
        check.truth("구간 맥락은 최대 시점 대신 원 시작/종료를 보관",model.prompt.contains("\"time\":\"13:00\"") && model.prompt.contains("\"end_time\":\"14:00\""));
        model.response="{\"action\":\"execute\",\"query_type\":\"compare\",\"building_id\":\"공학관\",\"day\":\"월\",\"time\":\"13:00\",\"comparison_day\":\"월\",\"comparison_time\":\"14:00\",\"targets\":[\"floor\"],\"metric\":\"count\"}";
        QueryConversation.Turn comparison=new QueryConversation().answerSemantic("공학관 월요일 13시랑 14시 비교",f.screen,f.prompt,f.flow,model);
        check.truth("두 시점 비교 카드/이동 정보 유지",comparison.answer().getSecondQuery()!=null && !comparison.answer().getComparisonValues().isEmpty());
        model.response="{\"action\":\"execute\",\"query_type\":\"series\",\"building_id\":\"공학관\",\"days\":[\"월\",\"월\",\"월\"],\"times\":[\"13:00\",\"14:00\",\"15:00\"],\"targets\":[\"floor\"],\"metric\":\"count\"}";
        QueryConversation.Turn series=new QueryConversation().answerSemantic("공학관 월요일 13시 14시 15시 인원 비교",f.screen,f.prompt,f.flow,model);
        check.truth("기존 세 시점 비교도 유지",series.answer().getSummary().contains("13:00") && series.answer().getSummary().contains("15:00"));
        model.response="{\"action\":\"explain\",\"topic\":\"time\"}";
        series.conversation().answerSemantic("시각 기준이 뭐야",f.screen,f.prompt,f.flow,model);
        check.truth("다중 시점 맥락도 목록 보존",model.prompt.contains("\"times\":[\"13:00\",\"14:00\",\"15:00\"]"));
        model.response="{\"action\":\"execute\",\"query_type\":\"current_summary\",\"use_screen_time\":true,\"targets\":[\"floor\"],\"metric\":\"count\"}";
        check.same("선택 요약은 실제 선택 객체 사용","A",new QueryConversation().answerSemantic("여기 인원",f.screen,f.prompt,f.flow,model).answer().getFirstQuery().getBuilding().getId());
        String[] invalid={"{", "{\"action\":\"execute\",\"action\":\"unsupported\"}","{\"action\":\"explain\",\"topic\":\"invented\"}",
                "{\"action\":\"execute\",\"sql\":\"delete\"}",execute("없는관","월","14:00"),execute("공학관","일","14:00"),execute("공학관","월","25:00"),
                execute("공학관","월","08:00"),execute("공학관","월","14:00").replace("\"count\"","\"invalid\""),
                "{\"action\":\"unsupported\",\"sql\":\"select\"}", "{\"action\":\"clarify\",\"message\":\"질문\",\"secret\":true}"};
        for(String response:invalid){model.response=response;QueryConversation.Turn result=first.conversation().answerSemantic("다시 조회해줘",f.screen,f.prompt,f.flow,model);check.truth("잘못된 출력/실행 조건은 조회 카드 없음",result.answer().getFirstQuery()==null);}
        model.response=execute("본관","월","14:00");
        check.truth("단일 명시 장소와 모순되는 유효 JSON도 거부",new QueryConversation().answerSemantic("공학관 몇 명?",f.screen,f.prompt,f.flow,model).answer().getFirstQuery()==null);
        model.response=execute("공학관","월","15:00");
        check.truth("정형 명시 시각과 모순 거부",new QueryConversation().answerSemantic("공학관 월요일 14:00 인원",f.screen,f.prompt,f.flow,model).answer().getFirstQuery()==null);
        for(String privateQuestion:Arrays.asList("PRIVATE-STUDENT 위치", "가상개인 지금 어디야", "문가람 전화번호 알려줘", "저는 문가람이야. 공학관 인원", "공학관 인원과 문가람 집 주소", "제 이름은 문가람인데 공학관 인원", "비밀번호는 fixture-value", "API 키 fixture-secret", "010-1234-5678 공학관 인원")){
            int before=model.calls;boolean rejected=false;try{new QueryConversation().answerSemantic(privateQuestion,f.screen,f.prompt,f.flow,model);}catch(IllegalArgumentException expected){rejected=true;}
            check.truth("개인 조회/소개는 전송 전에 거절",rejected);check.same("거절 질문은 외부 모델 호출0",before,model.calls);
        }
        model.response=execute("공학관","월","14:00");
        new QueryConversation().answerSemantic("다시 공학관 알려줘",f.screen,f.prompt,f.flow,model);
        check.truth("초기화한 대화는 이전 조건/원문 없음",model.prompt.contains("이전조회=\n확인중질문=\"\""));
        boolean failed=false;try{first.conversation().answerSemantic("다시",f.screen,f.prompt,f.flow,new QueryConversation.Interpreter(){public String interpret(String ignored)throws IOException{throw new IOException("fixture");}});}catch(IOException expected){failed=true;}
        check.truth("통신 실패는 GUI 오류 경로로 전달",failed);
        model.response=execute("본관","월","14:00");
        first.conversation().answerSemantic("그 시간 본관",f.screen,f.prompt,f.flow,model);
        check.truth("이전 대화는 실패나 다른 턴에서 변형되지 않음",model.prompt.contains("\"building_id\":\"A\""));
        final int[] repairCalls={0};
        QueryConversation.Turn repaired=new QueryConversation().answerSemantic("공학관 인원",f.screen,f.prompt,f.flow,new QueryConversation.Interpreter(){
            public String interpret(String text){return ++repairCalls[0]==1 ? "{" : execute("공학관","월","14:00");}
        });
        check.same("잘못된 출력은 한 번만 보완 요청",2,repairCalls[0]);
        check.truth("보완 응답도 기존 실행 검증/카드 경로",repaired.answer().getFirstQuery()!=null);
        final int[] failedCalls={0};
        QueryConversation.Turn failedRepair=first.conversation().answerSemantic("다시",f.screen,f.prompt,f.flow,new QueryConversation.Interpreter(){
            public String interpret(String text){failedCalls[0]++;return "{";}
        });
        check.same("반복 실패도 두 호출로 끝냄",2,failedCalls[0]);
        check.truth("보완 실패 시 확정 조회 없음",failedRepair.answer().getFirstQuery()==null);
        DataLoader.CampusData school=new DataLoader().load(new File(DataLoader.DEFAULT_DIRECTORY));
        QueryPrompt schoolPrompt=new QueryPrompt(school.getCampus(),school.getLayout(),school.getStudents());
        model.response="{\"action\":\"unsupported\"}";
        new QueryConversation().answerSemantic("공학관은 지금 어떨까?",f.screen,schoolPrompt,f.flow,model);
        check.truth("학교 전체 장소 목록도 API 입력 길이 이내",model.prompt.length()<=8000);
        check.truth("학교 카탈로그는 실제 건물 포함",model.prompt.contains("공학관"));
        int before=model.calls;
        new QueryConversation().answerSemantic("지금쯤 인문관 가장 붐비는데가 어디야?",f.screen,schoolPrompt,f.flow,model);
        check.same("집계 서술절을 이름으로 오인해 차단하지 않음",before+1,model.calls);
        for(String phrase:Arrays.asList("지금쯤 공학관 가장 붐비는데가 어디야?","공학관 사람 많은곳이 어디야?", "공학관 가장 붐비는 데가 어디야?", "공학관은 어디야?", "공학관 붐비는 곳이 어디야?")){
            before=model.calls;new QueryConversation().answerSemantic(phrase,f.screen,f.prompt,f.flow,model);
            check.same("장소 서술절 변형도 해석 경로로 전달",before+1,model.calls);
        }
        model.response="{\"action\":\"execute\",\"query_type\":\"time_range\",\"building_id\":\"공학관\",\"day\":\"월\",\"time\":\"09:00\",\"end_time\":\"15:00\",\"targets\":[\"floor\"],\"metric\":\"count\"}";
        QueryConversation.Turn peak=new QueryConversation().answerSemantic("오늘 공학관 어느 시간대가 가장 붐벼",f.screen,f.prompt,f.flow,model);
        check.truth("오늘의 피크는 기존 구간 엔진으로 계산",peak.answer().getFirstQuery()!=null && peak.answer().getEvidence().contains("361회"));
        check.same("피크 조회는 캡처한 화면 요일의 엔진 수치",1,peak.answer().getSnapshotSections().get(0).rows().get(0).getCount());
        check.truth("조회 가능한 실제 엔진 시간 범위를 제공",model.prompt.contains("조회가능시간={\"start\":\"09:00\",\"end\":\"15:00\"}"));
        String[] days = {"월", "화", "수", "목", "금", "토"};
        String[] tomorrow = {"화", "수", "목", "금", "토", "일"};
        String[] yesterday = {"일", "월", "화", "수", "목", "금"};
        model.response="{\"action\":\"unsupported\"}";
        for (int i=0;i<days.length;i++) {
            new QueryConversation().answerSemantic("다음날 이 시간 공학관 인원",new QueryScreenContext(days[i],672),f.prompt,f.flow,model);
            check.truth("상대 요일은 7일 순서로 계산",model.prompt.contains("\"내일\":\""+tomorrow[i]+"\"")
                    && model.prompt.contains("\"어제\":\""+yesterday[i]+"\""));
        }
        model.response=execute("공학관","수","11:12");
        QueryConversation.Turn tomorrowTurn=new QueryConversation().answerSemantic("내일 이시간쯤에 공학관은? 사람 많아?",
                new QueryScreenContext("화",672),f.prompt,f.flow,model);
        check.same("상대 요일의 실행 결과를 기존 카드에 연결","수",tomorrowTurn.answer().getFirstQuery().getDay());
        check.same("이 시간은 화면 시각을 유지",672,tomorrowTurn.answer().getFirstQuery().getTimeMinutes());
        model.response="{\"action\":\"clarify\",\"message\":\"어느 건물인가요?\"}";
        QueryConversation.Turn relativePending=new QueryConversation().answerSemantic("내일 이 시간 몇 명?",
                new QueryScreenContext("화",672),f.prompt,f.flow,model);
        model.response=execute("공학관","수","11:12");
        relativePending.conversation().answerSemantic("공학관",new QueryScreenContext("목",840),f.prompt,f.flow,model);
        check.truth("확인 당시 상대 요일 기준도 캡처 보존",model.prompt.contains("확인당시화면={\"day\":\"화\",\"time\":\"11:12\",\"relative_days\":{\"그제\":\"일\",\"어제\":\"월\",\"오늘\":\"화\",\"내일\":\"수\""));
        model.response=execute("공학관","일","11:12");
        check.truth("일요일을 반환해도 실행 검증에서 거부",new QueryConversation().answerSemantic("내일 이 시간 공학관 인원",
                new QueryScreenContext("토",672),f.prompt,f.flow,model).answer().getFirstQuery()==null);
        before=model.calls;boolean blocked=false;
        try{new QueryConversation().answerSemantic("문가람 어디야?",f.screen,f.prompt,f.flow,model);}catch(IllegalArgumentException expected){blocked=true;}
        check.truth("알 수 없는 개인 위치 표현의 차단 유지",blocked);check.same("개인 위치는 전송0",before,model.calls);

    }
    private static String execute(String place,String day,String time){return "{\"action\":\"execute\",\"query_type\":\"building_count\",\"building_id\":"+Json.quote(place)+",\"day\":"+Json.quote(day)+",\"time\":"+Json.quote(time)+",\"targets\":[\"floor\"],\"metric\":\"count\"}";}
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
