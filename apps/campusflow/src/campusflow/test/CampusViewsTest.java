package campusflow.test;

import campusflow.gui.CampusFlowFrame;
import campusflow.model.*;
import campusflow.simulation.*;
import campusflow.simulation.elevator.ElevatorCarSnapshot;
import campusflow.simulation.query.*;
import java.awt.*;
import java.lang.reflect.*;
import java.time.*;
import java.util.*;
import javax.swing.*;
import javax.swing.text.JTextComponent;

/** 모의 의미 JSON + 실제 집계/사건 스냅샷을 연결한다. 한국어 모델 정확도는 별도다. */
public final class CampusViewsTest implements TestSuite {
    public String getName(){return "학교 전체 조회·호기 현황·카드 연결";}
    public void run(final Assertions check)throws Exception{
        final SemanticChatTest.Fixture f=new SemanticChatTest.Fixture();
        final QueryScreenContext screen=new QueryScreenContext("월",840);
        SemanticChatTest.Fake model=new SemanticChatTest.Fake();
        model.response=json("campus_summary","");
        final QueryFlow.ChatAnswer summary=answer(new QueryConversation(),"학교 전체 지금 몇 명이야?",screen,f.prompt,f.flow,model).answer();
        SimulationSnapshot expected=f.engine.snapshotAt("월",840);
        int total=expected.getInClassCount()+expected.getWaitingCount()+expected.getMovingCount();
        check.truth("전체 요약은 엔진 집계 합",summary.getSummary().contains("집계 인원은 "+total+"명"));
        check.truth("전체 요약에 가짜 건물 이동 대상 없음",summary.getFirstQuery()==null);
        check.truth("전체 요약 카드 상세 보유",summary.getComparisonValues().contains("수업 전후 층 체류")&&summary.getComparisonValues().contains("하위 집계"));
        QueryConversation.Turn base=answer(new QueryConversation(),"전체 요약",screen,f.prompt,f.flow,model);
        model.response="{\"action\":\"revise\",\"changes\":{\"at\":{\"clock\":\"14:01\"}}}";
        QueryConversation.Turn later=answer(base.conversation(),"1분 뒤로",new QueryScreenContext("화",900),f.prompt,f.flow,model);
        check.truth("전체 요약도 정정 시 요일 유지",later.answer().getSummary().contains("월요일 14:01"));
        model.response="{\"action\":\"execute\",\"operation\":\"count\",\"place\":\"공학관\",\"at\":\"previous\"}";
        check.same("건물 없는 요약 뒤에도 이전 시각 참조",841,answer(later.conversation(),"그 시간 공학관",screen,f.prompt,f.flow,model).answer().getFirstQuery().getTimeMinutes());
        model.response=json("campus_rank",",\"subjects\":[\"floor\"]");
        QueryConversation.Turn ranked=answer(new QueryConversation(),"학교 전체에서 인원 많은 층",screen,f.prompt,f.flow,model);
        check.truth("전체 층 순위에 등록 층 연결",ranked.answer().getFirstQuery()!=null&&ranked.answer().getFirstQuery().getSelectedFloor()==f.campus.getFloor("A-3F"));
        check.truth("층 순위에 건물명이 함께 표시",ranked.answer().getLeadEvidence().getDisplayName().contains("공학관"));
        model.response="{\"action\":\"execute\",\"operation\":\"floor\",\"place\":\"@previous\",\"floor\":\"@previous\",\"at\":\"previous\",\"metric\":\"occupancy_ratio\"}";
        QueryConversation.Turn focused=answer(ranked.conversation(),"그 층 점유율은?",new QueryScreenContext("화",900),f.prompt,f.flow,model);
        check.truth("전체 층 순위의 단일 결과를 후속 참조",focused.answer().getFirstQuery()!=null&&focused.answer().getFirstQuery().getSelectedFloor()==f.campus.getFloor("A-3F"));
        check.same("전체 층 결과의 시각 유지",840,focused.answer().getFirstQuery().getTimeMinutes());
        controlledRanks(check,f,model);
        elevators(check,model);
        for(String response:Arrays.asList(json("campus_summary",",\"place\":\"공학관\""),json("campus_summary",",\"metric\":\"occupancy_ratio\""),json("campus_rank",",\"subjects\":[\"walk\"],\"metric\":\"occupancy_ratio\""),json("campus_rank",",\"subjects\":[\"floor\",\"stair\"]"),json("campus_rank",",\"subjects\":[\"invented\"]"),json("campus_rank",",\"metric\":\"count\",\"criterion\":\"occupancy\""),json("elevator",",\"car\":\"missing\""),json("elevator",",\"floor\":\"3층\""),json("elevator",",\"metric\":\"occupancy_ratio\""))){
            model.response=response;
            check.truth("새 의미 기능도 미허용/모순 조건 미실행",answer(new QueryConversation(),"다시 조회",screen,f.prompt,f.flow,model).answer().getFirstQuery()==null);
        }
        model.response=json("elevator",",\"place\":\"공학관\"");
        check.truth("없는 활성 호기는 실제0명으로 표시하지 않음",answer(new QueryConversation(),"공학관 엘베",screen,f.prompt,f.flow,model).answer().getSummary().contains("활성 등록 엘리베이터가 없습니다"));
        int before=model.calls;answer(new QueryConversation(),"호기 위치 어디야?",screen,f.prompt,f.flow,model);
        check.same("공개 호기 표현은 이름 조회로 오인하지 않음",before+1,model.calls);
        model.response=json("campus_summary","");
        check.truth("새 읽기 경로도 명시한 건물을 버리지 못함",answer(new QueryConversation(),"공학관 인원",screen,f.prompt,f.flow,model).answer().getComparisonValues().isBlank());
        model.response="{\"action\":\"execute\",\"operation\":\"campus_summary\",\"at\":{\"day\":\"월\",\"clock\":\"23:59\"}}";
        check.truth("요약도 엔진 시간 범위 적용",answer(new QueryConversation(),"전체 조회",screen,f.prompt,f.flow,model).answer().getComparisonValues().isBlank());
        model.response=json("campus_summary","");
        QueryConversation.Turn noPlace=answer(new QueryConversation(),"전체 조회",screen,f.prompt,f.flow,model);
        model.response="{\"action\":\"execute\",\"operation\":\"count\",\"place\":\"@previous\",\"at\":\"previous\"}";
        check.truth("전체 요약 뒤 건물 지시어는 임의 선택 안 함",answer(noPlace.conversation(),"거기는",screen,f.prompt,f.flow,model).answer().getFirstQuery()==null);
        model.response=json("campus_summary","");
        QueryFlow unknown=new QueryFlow(new QueryValidator(f.campus,new CampusLayout()),new QueryService(f.campus,f.engine,f.engine.getCongestionAnalyzer()));
        boolean blocked=false;try{answer(new QueryConversation(),"전체 조회",screen,f.prompt,unknown,model);}catch(IllegalStateException expectedFailure){blocked=true;}
        check.truth("새 전체 조회도 데이터 출처 확인 필수",blocked);
        if(GraphicsEnvironment.isHeadless())System.out.println("         전체 요약 카드 JFrame 검사 생략: 헤드리스");
        else SwingUtilities.invokeAndWait(new Runnable(){public void run(){
            CampusFlowFrame frame=new CampusFlowFrame(f.engine,new CampusLayout(),Clock.fixed(Instant.parse("2026-12-01T05:00:00Z"),ZoneOffset.UTC),new CampusFlowFrame.TimeNotice(){public void show(String ignored){}});
            try{
                Field field=CampusFlowFrame.class.getDeclaredField("chatHistory");field.setAccessible(true);Object history=field.get(frame);
                Method show=history.getClass().getDeclaredMethod("showAnswer",QueryFlow.ChatAnswer.class);show.setAccessible(true);show.invoke(history,summary);
                String text=text((Component)history);
                check.truth("이동 대상 없는 학교 전체 카드 상세 렌더",text.contains("수업 전후 층 체류")&&text.contains("하위 집계"));
            }catch(Exception failure){throw new RuntimeException(failure);}finally{frame.dispose();}
        }});
    }
    private void controlledRanks(Assertions check,final SemanticChatTest.Fixture f,SemanticChatTest.Fake model)throws Exception{
        final Link stair=f.campus.getLinks().get(0), walk=f.campus.getLinks().get(1);
        SimulationEngine engine=new SimulationEngine(f.campus,Collections.<Student>emptyList()){
            public int getDayStartMinutes(){return 540;}public int getDayEndMinutes(){return 1200;}
            public SimulationSnapshot snapshotAt(String day,int minute){
                Occupancy o=new Occupancy();o.addToFloor(f.campus.getFloor("A-1F"),5);o.addToFloor(f.campus.getFloor("A-3F"),5);o.addToFloor(f.campus.getFloor("B-1F"),1);o.addToLink(stair,2);o.addToLink(walk,3);o.addQueuedAt(f.campus.getFloor("A-1F"),2);
                return new SimulationSnapshot(day,minute,o,Collections.<Link>emptyList(),Collections.<String>emptyList(),7,7,4,Collections.<String,Integer>emptyMap());
            }
        };
        QueryFlow flow=new QueryFlow(new QueryValidator(f.campus,new CampusLayout()),new QueryService(f.campus,engine,engine.getCongestionAnalyzer(),QueryDataContext.testFixture(),new CampusLayout()));
        QueryScreenContext screen=new QueryScreenContext("월",840);
        model.response=json("campus_summary","");QueryFlow.ChatAnswer sum=answer(new QueryConversation(),"전체 요약",screen,f.prompt,flow,model).answer();
        check.truth("대기열을 전체 합계에 중복 가산하지 않음",sum.getSummary().contains("집계 인원은 18명"));
        model.response=json("campus_rank",",\"subjects\":[\"floor\"]");QueryConversation.Turn tied=answer(new QueryConversation(),"전체 층 순위",screen,f.prompt,flow,model);
        check.same("전체 층 공동1위 모두 표시",2,tied.answer().getSnapshotSections().get(0).rows().size());
        model.response="{\"action\":\"execute\",\"operation\":\"floor\",\"place\":\"@previous\",\"floor\":\"@previous\",\"at\":\"previous\"}";
        check.truth("공동1위는 임의 층 참조 안 함",answer(tied.conversation(),"그 층",screen,f.prompt,flow,model).answer().getFirstQuery()==null);
        for(String target:Arrays.asList("stair","walk")){
            model.response=json("campus_rank",",\"subjects\":[\""+target+"\"]");QueryFlow.ChatAnswer rank=answer(new QueryConversation(),"전체 순위",screen,f.prompt,flow,model).answer();
            check.same("전체 간선 순위는 기존 이동 인원 사용","stair".equals(target)?2:3,rank.getLeadEvidence().getCount());
            check.truth("실제 등록 간선으로 이동 대상 연결",rank.getFirstQuery().getSelectedLink()==("stair".equals(target)?stair:walk));
            if("walk".equals(target))check.truth("보행로 순위를 미정 점유율로 표시하지 않음",!rank.getLeadEvidence().isRatioAvailable()&&rank.getSummary().contains("진입 대기 인원순과 다릅니다"));
        }
    }
    private void elevators(Assertions check,SemanticChatTest.Fake model)throws Exception{
        ElevatorAppTimelineTest.Fixture f=new ElevatorAppTimelineTest.Fixture();SimulationEngine engine=f.engine();CampusLayout layout=new CampusLayout();
        QueryPrompt prompt=new QueryPrompt(f.campus,layout,f.students);QueryFlow flow=new QueryFlow(new QueryValidator(f.campus,layout),new QueryService(f.campus,engine,engine.getCongestionAnalyzer(),QueryDataContext.testFixture(),layout));
        Elevator car=f.campus.getElevators().get(0);
        for(int minute=0;minute<=5;minute++){
            model.response=json("elevator",",\"car\":\""+car.getId()+"\"");
            QueryFlow.ChatAnswer read=answer(new QueryConversation(),"시험관 엘베 현황",new QueryScreenContext("월",minute),prompt,flow,model).answer();
            ElevatorCarSnapshot actual=engine.snapshotAt("월",minute).getElevatorStates().get(car);
            check.truth("사건 탑승과 유효 한도는 호기 스냅샷 그대로",read.getComparisonValues().contains("탑승 "+actual.getOnboardCount()+"명 / 유효 한도 "+actual.getBoardingCapacity()+"명"));
            check.truth("승강장 대기도 같은 호기 스냅샷",read.getComparisonValues().contains("승강장 대기 "+actual.getQueuedCount()+"명"));
            check.truth("호기 조회는 실제 건물로 이동",read.getFirstQuery().getBuilding()==car.getBuilding());
        }
        check.truth("호기 카탈로그는 ID/소속 건물 제공",model.prompt.contains("등록호기=")&&model.prompt.contains("\"car\":\""+car.getId()+"\""));
        model.response=json("elevator",",\"car\":\""+car.getId()+"\",\"place\":\"출발지\"");
        check.truth("다른 건물의 호기 주입은 거부",answer(new QueryConversation(),"호기 조회",new QueryScreenContext("월",1),prompt,flow,model).answer().getFirstQuery()==null);
        SimulationEngine mean=new SimulationEngine(f.campus,f.students);QueryFlow meanFlow=new QueryFlow(new QueryValidator(f.campus,layout),new QueryService(f.campus,mean,mean.getCongestionAnalyzer(),QueryDataContext.testFixture(),layout));
        model.response=json("elevator",",\"place\":\"시험관\"");QueryFlow.ChatAnswer average=answer(new QueryConversation(),"시험관 엘베 현황",new QueryScreenContext("월",Math.max(0,mean.getDayStartMinutes())),prompt,meanFlow,model).answer();
        check.truth("평균 모드 수요를 실제 탑승으로 표시하지 않음",average.getSummary().contains("실제 객실 탑승 인원이 아닙니다")&&average.getComparisonValues().contains("이용 수요"));
        SimulationEngine missing=new SimulationEngine(f.campus,f.students){public boolean usesElevatorEvents(){return true;}};
        QueryFlow missingFlow=new QueryFlow(new QueryValidator(f.campus,layout),new QueryService(f.campus,missing,missing.getCongestionAnalyzer(),QueryDataContext.testFixture(),layout));
        QueryFlow.ChatAnswer unavailable=answer(new QueryConversation(),"시험관 엘베 현황",new QueryScreenContext("월",Math.max(0,missing.getDayStartMinutes())),prompt,missingFlow,model).answer();
        check.truth("사건 호기 상태 미제공을 탑승0명으로 추정하지 않음",unavailable.getSummary().contains("합계 미정")&&!unavailable.getSummary().contains("합계 0명"));

    }
    private static String json(String operation,String extra){return "{\"action\":\"execute\",\"operation\":\""+operation+"\",\"at\":\"screen\""+extra+"}";}
    private static QueryConversation.Turn answer(QueryConversation c,String question,QueryScreenContext screen,QueryPrompt prompt,QueryFlow flow,SemanticChatTest.Fake model)throws Exception{return c.answerSemantic(question,screen,prompt,flow,model);}
    private static String text(Component c){StringBuilder b=new StringBuilder();if(c instanceof JLabel)b.append(((JLabel)c).getText());if(c instanceof JTextComponent)b.append(((JTextComponent)c).getText());if(c instanceof Container)for(Component child:((Container)c).getComponents())b.append(text(child));return b.toString();}
}
