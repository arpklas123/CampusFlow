package campusflow.test;

import campusflow.model.*;
import campusflow.algorithm.RouteFinder;
import campusflow.simulation.*;
import campusflow.simulation.elevator.*;
import campusflow.simulation.query.*;
import java.util.*;

/** 계산 금값·등록 경로·모드 차이·대화 보완·원 엔진 비변경을 검사한다. */
public final class RouteComparisonTest implements TestSuite {
    public String getName(){return "챗봇 계단·승강기 시간 비교·출발/기한";}
    public void run(Assertions check)throws Exception {
        ElevatorAppTimelineTest.Fixture f=new ElevatorAppTimelineTest.Fixture();
        SimulationEngine events=f.engine(), mean=new SimulationEngine(f.campus,f.students);
        QueryService service=new QueryService(f.campus,events,events.getCongestionAnalyzer(),QueryDataContext.testFixture());
        RouteComparisonRequest request=new RouteComparisonRequest("월",1,f.building,f.one,f.three,2);
        RouteComparisonResult result=service.compareRoute(request);
        check.near("계단은 기존 기본속도의 등록 경로 이동시간",8/1.3,result.stairSeconds(),1e-9);
        ElevatorEtaEstimate best=null;
        for(GroupElevatorSimulation group:events.getElevatorTimeline("월").getGroupSimulations().values()) {
            ElevatorEtaEstimate eta=group.estimateAt(60,f.one,f.three,0);
            if(best==null||eta.getAlightingCompleteSeconds()<best.getAlightingCompleteSeconds())best=eta;
        }
        check.truth("이벤트 가상 ETA 제공",result.elevatorSeconds()!=null&&result.eventMode());
        check.near("실제 엔진 ETA 합과 카드 연산 동일",best.getWaitingSeconds()+best.getRidingSeconds(),result.elevatorSeconds(),0);
        check.near("대기 분해 동일",best.getWaitingSeconds(),result.waitingSeconds(),0);
        check.near("승차 분해 동일",best.getRidingSeconds(),result.ridingSeconds(),0);
        check.same("ETA 배정 호기",best.getElevator().getId(),result.elevatorId());
        int count=events.snapshotAt("월",1).getMovingCount();
        service.compareRoute(request);service.compareRoute(new RouteComparisonRequest("월",0,f.building,f.three,f.one,null));
        check.same("순서 바꾼 가상 호출은 실제 이동 인원 불변",count,events.snapshotAt("월",1).getMovingCount());
        QueryService means=new QueryService(f.campus,mean,mean.getCongestionAnalyzer(),QueryDataContext.testFixture());
        RouteComparisonResult fixed=means.compareRoute(request);
        check.near("평균 모드는 등록 대기·주행·문 시간",200,fixed.elevatorSeconds(),0);
        check.truth("평균 모드를 실시간 예측으로 혼동하지 않음",!fixed.eventMode());
        RouteFinder finder=RouteFinder.withinBuildingOnFoot(f.campus,f.building,1);
        check.truth("기존 탐색에서 승강기와 외부 지름길 제외",finder.findLinks(f.one,f.three).size()==1&&finder.findLinks(f.one,f.three).get(0).getType()==LinkType.STAIR&&finder.findLinks(f.one,f.home).isEmpty());
        boolean invalid=false;try{service.compareRoute(new RouteComparisonRequest("월",1,f.building,f.home,f.three,null));}catch(IllegalArgumentException expected){invalid=true;}
        check.truth("다른 건물 층 주입 거부",invalid);
        invalid=false;try{new QueryService(f.campus,events,events.getCongestionAnalyzer()).compareRoute(request);}catch(IllegalStateException expected){invalid=true;}
        check.truth("가상 비교도 데이터 출처 필수",invalid);
        check.near("같은 층은 이동 없음",0,service.compareRoute(new RouteComparisonRequest("월",1,f.building,f.one,f.one,null)).elevatorSeconds(),0);
        CampusLayout layout=new CampusLayout();QueryPrompt prompt=new QueryPrompt(f.campus,layout,f.students);
        QueryFlow flow=new QueryFlow(new QueryValidator(f.campus,layout),service);
        SemanticChatTest.Fake model=new SemanticChatTest.Fake();QueryScreenContext screen=new QueryScreenContext("월",1);
        String route="{\"action\":\"execute\",\"operation\":\"route_compare\",\"place\":\"시험관\",\"from_floor\":\"1층\",\"to_floor\":\"3층\"";
        model.response=route+",\"at\":{\"day\":\"월\",\"clock\":\"00:01\"},\"arrive_by\":{\"day\":\"월\",\"clock\":\"00:02\"}}";
        QueryConversation.Turn answer=turn(new QueryConversation(),"계단 승강기 비교",screen,prompt,flow,model);
        check.truth("같은 기존 카드로 목적층과 출발시각 연결",answer.answer().getFirstQuery()!=null&&answer.answer().getFirstQuery().getSelectedFloor()==f.three&&answer.answer().getFirstQuery().getTimeMinutes()==1);
        check.truth("시간 기준과 예상 소요시간 명시",answer.answer().getSummary().contains("시간 기준")&&answer.answer().getSummary().contains("계단 6.2초"));
        check.truth("도착 기한과 초 단위 도착·여유 표시",answer.answer().getComparisonValues().contains("00:01:07")&&answer.answer().getComparisonValues().contains("53.8초 여유"));
        check.truth("미래 호출·개인 체력 한계는 별도 상세에 보존",answer.answer().getDetails().contains("미래 신규 호출은 제외")&&answer.answer().getDetails().contains("개인 체력"));
        model.response=route+",\"at\":\"screen\",\"arrive_by\":{\"day\":\"월\",\"clock\":\"00:02\"}}";
        check.truth("기한 있는 비교에 묵시적 화면 시각을 출발로 가정하지 않음",turn(new QueryConversation(),"도착 기한 비교",screen,prompt,flow,model).answer().getSummary().contains("출발 시각"));
        model.response="{\"action\":\"revise\",\"changes\":{\"operation\":\"floor\",\"floor\":\"@previous\"}}";
        check.truth("비교 후 목적층 조회로 전환",turn(answer.conversation(),"그 층 인원은",screen,prompt,flow,model).answer().getFirstQuery().getSelectedFloor()==f.three);
        model.response=route+",\"arrive_by\":{\"day\":\"월\",\"clock\":\"00:02\"}}";
        QueryConversation.Turn pending=turn(new QueryConversation(),"시험관 1층에서 3층까지 00:02까지 가려면",screen,prompt,flow,model);
        check.truth("모델이 출발 누락 실행해도 기한을 출발로 사용 안 함",pending.answer().getFirstQuery()==null&&pending.answer().getSummary().contains("출발 시각"));
        model.response="{\"action\":\"clarify\",\"operation\":\"route_compare\",\"answer\":\"compare\",\"missing\":[\"clock\"],\"continuation\":true}";
        pending=turn(pending.conversation(),"ㅇㅇ 비교좀",new QueryScreenContext("화",3),prompt,flow,model);
        check.truth("짧은 동의는 출발시간을 만들어내지 않음",pending.answer().getFirstQuery()==null&&pending.answer().getSummary().contains("출발"));
        model.response=route+",\"at\":{\"basis\":\"pending\",\"clock\":\"00:01\"},\"arrive_by\":{\"basis\":\"pending\",\"clock\":\"00:02\"}}";
        QueryConversation.Turn completed=turn(pending.conversation(),"00:01 출발",new QueryScreenContext("화",3),prompt,flow,model);
        check.truth("보완은 원 질문 요일·층·기한을 유지",completed.answer().getFirstQuery()!=null&&completed.answer().getFirstQuery().getDay().equals("월")&&completed.answer().getComparisonValues().contains("도착 기한 00:02"));
        check.truth("모델 맥락에도 원질문·짧은 동의·확인계약 보존",model.prompt.contains("00:02까지")&&model.prompt.contains("ㅇㅇ 비교좀")&&model.prompt.contains("\"operation\":\"route_compare\""));
        model.response=route+",\"at\":{\"day\":\"월\",\"clock\":\"00:01\"},\"arrive_by\":{\"day\":\"화\",\"clock\":\"00:02\"}}";
        check.truth("기한과 출발 다른 날 거부",turn(new QueryConversation(),"비교",screen,prompt,flow,model).answer().getFirstQuery()==null);
        for(String extra:List.of(",\"from_floor\":1",",\"metric\":\"count\"",",\"car\":\"A\"")) {
            model.response=route+",\"at\":\"screen\""+extra+"}";
            check.truth("잘못된 층 타입·범위 필드는 미실행",turn(new QueryConversation(),"비교",screen,prompt,flow,model).answer().getFirstQuery()==null);
        }
        SimulationEngine missingEngine=new SimulationEngine(f.campus,f.students){public boolean usesElevatorEvents(){return true;} public CampusElevatorSimulation getElevatorTimeline(String day){return null;}};
        RouteComparisonResult missing=new QueryService(f.campus,missingEngine,missingEngine.getCongestionAnalyzer(),QueryDataContext.testFixture()).compareRoute(request);
        check.truth("사건 상태 없으면 고정 평균 대기로 대체하지 않음",missing.elevatorSeconds()==null&&missing.stairSeconds()!=null&&missing.eventMode());
        check.truth("기본 카드에서 긴 가정 설명 분리",!answer.answer().getComparisonValues().contains("미래 신규 호출")&&answer.answer().getComparisonValues().split("\\n").length==2);
        for(String requested:List.of("wait","arrival","travel")) {
            model.response=route+",\"answer\":\""+requested+"\",\"at\":\"screen\"}";
            QueryConversation.Turn focused=turn(new QueryConversation(),"승강기 시간 조회",screen,prompt,flow,model);
            check.truth("요청 항목 외 계단 비교는 표시하지 않음 "+requested,!focused.answer().getSummary().contains("계단")&&!focused.answer().getComparisonValues().contains("계단")&&focused.answer().getFirstQuery()!=null);
            if("wait".equals(requested)) {
                check.truth("대기 질문에 도착/소요시간을 섞지 않음",focused.answer().getSummary().contains("예상 대기시간")&&!focused.answer().getComparisonValues().contains("도착"));
                model.response="{\"action\":\"revise\",\"changes\":{\"at\":{\"clock\":\"00:02\"}}}";
                check.truth("시각 보완/정정에도 대기 의도 유지",turn(focused.conversation(),"00:02로",screen,prompt,flow,model).answer().getSummary().contains("예상 대기시간"));
            }
        }
        model.response=route+",\"answer\":\"wait\",\"at\":{\"basis\":\"screen\",\"offset_days\":1}}";
        check.truth("정확한 clock이 없는 시간 객체는 화면 시각으로 채우지 않음",turn(new QueryConversation(),"승강기 시간 조회",screen,prompt,flow,model).answer().getSummary().contains("출발 시각"));
        followupClock(check,f,prompt,flow,model);
        render(check,events,answer.answer());
        noStairsOrElevator(check);
    }
    private static void followupClock(Assertions check,ElevatorAppTimelineTest.Fixture f,QueryPrompt prompt,QueryFlow flow,SemanticChatTest.Fake model)throws Exception {
        QueryScreenContext original=new QueryScreenContext("월",1),changedScreen=new QueryScreenContext("금",3);
        model.response="{\"action\":\"execute\",\"operation\":\"route_compare\",\"answer\":\"wait\",\"place\":\"시험관\",\"from_floor\":\"1층\",\"to_floor\":\"3층\",\"at\":\"screen\"}";
        QueryConversation.Turn first=turn(new QueryConversation(),"이동 대기 조회",original,prompt,flow,model);
        for(boolean explicitClarify:new boolean[]{false,true}) {
            model.response=explicitClarify
                    ?"{\"action\":\"clarify\",\"operation\":\"route_compare\",\"answer\":\"wait\",\"missing\":[\"clock\"],\"basis\":\"previous\",\"changes\":{\"at\":{\"basis\":\"previous\",\"offset_days\":1}}}"
                    :"{\"action\":\"revise\",\"changes\":{\"at\":{\"basis\":\"previous\",\"offset_days\":1,\"clock\":\"reference\"}}}";
            QueryConversation.Turn pending=turn(first.conversation(),"그럼 다음 날 아침은?",changedScreen,prompt,flow,model);
            check.truth("후속 모호한 시각은 확인 "+explicitClarify,pending.answer().getFirstQuery()==null&&pending.answer().getSummary().contains("출발 시각"));
            model.response="{\"action\":\"clarify\",\"operation\":\"route_compare\",\"answer\":\"wait\",\"missing\":[\"clock\"],\"continuation\":true}";
            QueryConversation.Turn repeated=turn(pending.conversation(),"응 그거",new QueryScreenContext("토",4),prompt,flow,model);
            check.truth("미완성 정정에 경로·변경 요일을 보존",model.prompt.contains("\"draft\":{")&&model.prompt.contains("\"day\":\"화\"")&&model.prompt.contains("\"from_floor\":\"1층\"")&&model.prompt.contains("\"to_floor\":\"3층\""));
            model.response="{\"action\":\"revise\",\"changes\":{\"at\":{\"clock\":\"00:02\"}}}";
            QueryConversation.Turn completed=turn(repeated.conversation(),"00:02",new QueryScreenContext("토",4),prompt,flow,model);
            ValidatedQuery q=completed.answer().getFirstQuery();
            check.truth("시각만 보완해도 기존 건물·목적층 유지 "+explicitClarify,q!=null&&q.getBuilding()==f.building&&q.getSelectedFloor()==f.three);
            check.truth("시각 보완은 변경하려던 요일 유지 "+explicitClarify,q!=null&&q.getDay().equals("화")&&q.getTimeMinutes()==2);
            check.truth("출발층과 질문 항목도 유지",completed.answer().getSummary().contains("1층 → 3층")&&completed.answer().getSummary().contains("예상 대기시간"));
            model.response="{\"action\":\"revise\",\"changes\":{\"at\":{\"clock\":\"00:03\"}}}";
            turn(completed.conversation(),"00:03으로",original,prompt,flow,model);
            check.truth("정정 완료 후 미완성 조건 해제",model.prompt.contains("확인조건=null"));
        }
        final int[] repairedCalls={0};
        QueryConversation.Interpreter repairedClarify=new QueryConversation.Interpreter(){public String interpret(String ignored){
            return ++repairedCalls[0]==1
                ?"{\"action\":\"clarify\",\"operation\":\"route_compare\",\"answer\":\"wait\",\"missing\":[\"clock\"]}"
                :"{\"action\":\"clarify\",\"operation\":\"route_compare\",\"answer\":\"wait\",\"missing\":[\"clock\"],\"basis\":\"previous\",\"changes\":{\"at\":{\"basis\":\"previous\",\"offset_days\":1}}}";
        }};
        QueryConversation.Turn repaired=first.conversation().answerSemantic("다음 날은?",changedScreen,prompt,flow,repairedClarify);
        check.same("새 질문/후속 구분 누락은 기존 1회 형식 보정 사용",2,repairedCalls[0]);
        model.response="{\"action\":\"revise\",\"changes\":{\"at\":{\"clock\":\"00:02\"}}}";
        QueryFlow.ChatAnswer repairedAnswer=turn(repaired.conversation(),"00:02",changedScreen,prompt,flow,model).answer();
        check.truth("형식 보정 후에도 경로·변경 요일 유지",repairedAnswer.getFirstQuery()!=null&&repairedAnswer.getFirstQuery().getDay().equals("화")&&repairedAnswer.getFirstQuery().getBuilding()==f.building);
        model.response="{\"action\":\"clarify\",\"operation\":\"route_compare\",\"answer\":\"wait\",\"missing\":[\"place\",\"from_floor\",\"to_floor\"],\"basis\":\"new\"}";
        QueryConversation.Turn fresh=turn(first.conversation(),"다른 이동 대기 조회",changedScreen,prompt,flow,model);
        model.response="{\"action\":\"clarify\",\"operation\":\"route_compare\",\"answer\":\"wait\",\"missing\":[\"clock\"],\"continuation\":true}";
        turn(fresh.conversation(),"시간도 확인",changedScreen,prompt,flow,model);
        check.truth("새 질문은 이전 확정 경로·정정 초안을 이어받지 않음",model.prompt.contains("이전조회=null")&&!model.prompt.substring(model.prompt.lastIndexOf("\n이전조회=")).contains("\"draft\":{")&&!model.prompt.substring(model.prompt.lastIndexOf("\n이전조회=")).contains("\"from_floor\":\"1층\""));
    }

    private static void render(Assertions check,SimulationEngine engine,QueryFlow.ChatAnswer answer)throws Exception {
        if(java.awt.GraphicsEnvironment.isHeadless()){System.out.println("         시간 비교 카드 JFrame 검사 생략: 헤드리스");return;}
        javax.swing.SwingUtilities.invokeAndWait(new Runnable(){public void run(){
            campusflow.gui.CampusFlowFrame frame=new campusflow.gui.CampusFlowFrame(engine,new CampusLayout(),java.time.Clock.fixed(java.time.Instant.parse("2026-12-01T05:00:00Z"),java.time.ZoneOffset.UTC),new campusflow.gui.CampusFlowFrame.TimeNotice(){public void show(String ignored){}});
            try {
                java.lang.reflect.Field field=frame.getClass().getDeclaredField("chatHistory");field.setAccessible(true);Object history=field.get(frame);
                java.lang.reflect.Method show=history.getClass().getDeclaredMethod("showAnswer",QueryFlow.ChatAnswer.class);show.setAccessible(true);show.invoke(history,answer);
                String text=text((java.awt.Component)history);
                check.truth("기존 JFrame 카드에 시간·기한 상세 표시",text.contains("(대기 ")&&text.contains("도착 기한 00:02")&&text.contains("미래 신규 호출은 제외"));
                check.truth("기존 카드의 등록 건물 상세 버튼 표시",text.contains("시험관 층별 상세 보기"));
                javax.swing.JButton toggle=(javax.swing.JButton)find((java.awt.Component)history,true);
                java.awt.Component details=find((java.awt.Component)history,false);
                check.truth("계산 기준은 기본 접힘",toggle!=null&&details!=null&&!details.isVisible());
                if(toggle!=null&&details!=null){toggle.doClick();check.truth("계산 기준 열기",details.isVisible());toggle.doClick();check.truth("계산 기준 다시 접기",!details.isVisible());}
            }catch(Exception failure){throw new RuntimeException(failure);}finally{frame.dispose();}
        }});
    }
    private static java.awt.Component find(java.awt.Component component,boolean button) {
        if(button&&component instanceof javax.swing.JButton&&((javax.swing.JButton)component).getText().startsWith("계산 기준"))return component;
        if(!button&&component instanceof javax.swing.JTextArea&&((javax.swing.JTextArea)component).getText().contains("미래 신규 호출은 제외"))return component;
        if(component instanceof java.awt.Container)for(java.awt.Component child:((java.awt.Container)component).getComponents()){
            java.awt.Component found=find(child,button);if(found!=null)return found;
        }
        return null;
    }
    private static String text(java.awt.Component component) {
        StringBuilder text=new StringBuilder();
        if(component instanceof javax.swing.text.JTextComponent)text.append(((javax.swing.text.JTextComponent)component).getText());
        if(component instanceof javax.swing.AbstractButton)text.append(((javax.swing.AbstractButton)component).getText());
        if(component instanceof java.awt.Container)for(java.awt.Component child:((java.awt.Container)component).getComponents())text.append(text(child));
        return text.toString();
    }
    private static void noStairsOrElevator(Assertions check) {
        Campus campus=new Campus();Building building=new Building("B","시험관",PlaceKind.LECTURE,0,0);campus.addBuilding(building);
        Floor a=new Floor("A",building,"1",10,1),b=new Floor("B",building,"2",10,1);campus.addFloor(a);campus.addFloor(b);
        SimulationEngine engine=new SimulationEngine(campus,List.of());
        QueryService service=new QueryService(campus,engine,engine.getCongestionAnalyzer(),QueryDataContext.testFixture());
        RouteComparisonResult result=service.compareRoute(new RouteComparisonRequest("월",600,building,a,b,null));
        check.truth("경로 없음은 0초가 아닌 미정",result.stairSeconds()==null&&result.elevatorSeconds()==null&&!result.stairReason().isBlank()&&!result.elevatorReason().isBlank());
    }
    private static QueryConversation.Turn turn(QueryConversation c,String q,QueryScreenContext screen,QueryPrompt prompt,QueryFlow flow,SemanticChatTest.Fake model)throws Exception {
        return c.answerSemantic(q,screen,prompt,flow,model);
    }
}
