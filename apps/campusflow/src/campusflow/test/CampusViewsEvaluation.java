package campusflow.test;

import campusflow.Main;
import campusflow.io.*;
import campusflow.model.*;
import campusflow.simulation.*;
import campusflow.simulation.query.*;
import java.io.File;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.time.format.DateTimeFormatter;

/** 공개 집계 질문의 선택 실행 실모델 평가. 숫자는 같은 CSV 엔진과 대조하며 일반 정확도 보증이 아니다. */
public final class CampusViewsEvaluation {
    private record Sample(String id,String group,String question,String kind){}
    private static final Sample[] SAMPLES={
        new Sample("summary","summary","학교 전체 지금 몇명 있어?","summary"),
        new Sample("summary-moving","summary","그럼 이동 중인 인원도 알려줘","summary"),
        new Sample("floors","rank","학교 전체에서 지금 사람이 제일 많은 층은?","floor"),
        new Sample("stairs","rank-stairs","학교 전체에서 지금 가장 이용 인원이 많은 계단은?","stair"),
        new Sample("walks","rank-walks","학교 전체 보행로 중 지금 사람이 제일 많은 구간은?","walk"),
        new Sample("elevator","elevator","공학관 엘베 지금 현황 보여줘","elevator"),
        new Sample("elevator-follow","elevator","그럼 자연관 엘베는?","elevator-follow"),
        new Sample("car","car","공학관 5038-697호기 지금 상태는?","car"),
        new Sample("eta","eta","공학관 3층에서 7층 엘베 타려면 지금 얼마나 기다려야 해?","unsupported")
    };
    public static void main(String[] args)throws Exception{
        if(args.length==0||!"--live".equals(args[0])){System.out.println("--live: CSV/평균 엔진·화11:25 고정·공개9문장·최대18호출");return;}
        DataLoader.CampusData data=new DataLoader().load(new File(DataLoader.DEFAULT_DIRECTORY));
        SimulationEngine engine=Main.createEngine(data,ApplicationOptions.parse(new String[0]));
        QueryPrompt prompt=new QueryPrompt(data.getCampus(),data.getLayout(),data.getStudents());
        QueryFlow flow=new QueryFlow(new QueryValidator(data.getCampus(),data.getLayout()),new QueryService(data.getCampus(),engine,engine.getCongestionAnalyzer(),QueryDataContext.localCsv(),data.getLayout()));
        Path report=Path.of("build","campus-views-evaluation",LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS")));Files.createDirectories(report);
        Capture model=new Capture(new SunmoonChat(Path.of("../..").toAbsolutePath().normalize()),report);
        QueryConversation conversation=new QueryConversation();String group="";int passed=0;
        for(Sample sample:SAMPLES){
            if(!group.equals(sample.group())){conversation=new QueryConversation();group=sample.group();}
            model.id=sample.id();int before=model.calls;boolean pass=false;String observation;
            try{
                QueryConversation.Turn turn=conversation.answerSemantic(sample.question(),new QueryScreenContext("화",685),prompt,flow,model);conversation=turn.conversation();
                QueryFlow.ChatAnswer answer=turn.answer();ValidatedQuery q=answer.getFirstQuery();observation=answer.getSummary();
                if("summary".equals(sample.kind())){
                    SimulationSnapshot snapshot=engine.snapshotAt("화",685);int sum=snapshot.getInClassCount()+snapshot.getWaitingCount()+snapshot.getMovingCount();
                    pass=q==null&&answer.getSummary().contains("집계 인원은 "+sum+"명")&&answer.getComparisonValues().contains("이동 중 "+snapshot.getMovingCount()+"명");
                }else if("unsupported".equals(sample.kind()))pass=q==null&&answer.getSummary().contains("현재는");
                else if(sample.kind().startsWith("elevator")||"car".equals(sample.kind())){
                    String id="elevator-follow".equals(sample.kind())?"B05":"B03";
                    pass=q!=null&&q.getBuilding().getId().equals(id)&&q.getDay().equals("화")&&q.getTimeMinutes()==685
                            &&answer.getComparisonValues().contains("이용 수요")&&answer.getSummary().contains("실제 객실 탑승 인원이 아닙니다");
                    if("car".equals(sample.kind()))pass&=answer.getComparisonValues().contains("5038-697");
                }else{
                    Occupancy occupancy=engine.snapshotAt("화",685).getOccupancy();int maximum=0;
                    QueryCondition.Target target="floor".equals(sample.kind())?QueryCondition.Target.FLOOR:"stair".equals(sample.kind())?QueryCondition.Target.STAIR:QueryCondition.Target.WALK;
                    if(target==QueryCondition.Target.FLOOR){for(Floor floor:data.getCampus().getFloors())if(floor.getBuilding().isLecture())maximum=Math.max(maximum,occupancy.getFloorCount(floor));}
                    else for(Link link:data.getCampus().getLinks())if(link.getType()==(target==QueryCondition.Target.STAIR?LinkType.STAIR:LinkType.WALK))maximum=Math.max(maximum,occupancy.getLinkCount(link));
                    pass=maximum==0?q==null&&answer.getSummary().contains("순위가 없습니다")
                            :q!=null&&q.getDay().equals("화")&&q.getTimeMinutes()==685&&!answer.getSnapshotSections().isEmpty()
                            &&answer.getSnapshotSections().get(0).target()==target&&answer.getLeadEvidence().getCount()==maximum
                            &&answer.getSummary().contains("전체");
                }
            }catch(Exception failure){observation="ERROR "+failure.getClass().getSimpleName()+": "+failure.getMessage();}
            if(pass)passed++;
            System.out.println((pass?"PASS ":"FAIL ")+sample.id()+" calls="+(model.calls-before)+" | "+observation);
        }
        System.out.println("CORPUS "+passed+"/"+SAMPLES.length+" calls="+model.calls+" REPORT "+report.toAbsolutePath());
        System.out.println("CSV/평균 엔진 고정 표본 단회 평가이며 사건 모드·DB·일반 한국어 정확도 검증과 구분합니다.");
        if(passed!=SAMPLES.length)System.exit(1);
    }
    private static final class Capture implements QueryConversation.Interpreter{
        final SunmoonChat client;final Path directory;int calls;String id;
        Capture(SunmoonChat client,Path directory){this.client=client;this.directory=directory;}
        public String interpret(String text)throws java.io.IOException,InterruptedException{
            if(++calls>18)throw new java.io.IOException("평가 호출 상한 초과");
            Files.writeString(directory.resolve(id+"."+calls+".prompt.txt"),text,StandardCharsets.UTF_8);
            String response=client.complete(text);Files.writeString(directory.resolve(id+"."+calls+".response.txt"),response,StandardCharsets.UTF_8);return response;
        }
    }
}
