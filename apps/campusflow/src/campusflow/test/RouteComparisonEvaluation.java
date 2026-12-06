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

/** 공개 고정 질문의 실모델 평가. 엔진의 같은 입력 결과와 대조하며 일반 언어 정확도 보증과 구분한다. */
public final class RouteComparisonEvaluation {
    private record Sample(String id,String group,String question,String kind,String day,int minute,int from,int to,Integer deadline) { }
    private static final Sample[] SAMPLES={
        new Sample("deadline","screenshot","넹 내일 9시30분까지 인문관 1층에서 4층을 올라갈라는데 엘베가 나음 계단이 나음","ask","수",-1,1,4,570),
        new Sample("agree","screenshot","ㅇㅇ 비교좀","ask","수",-1,1,4,570),
        new Sample("departure","screenshot","9시25분 출발","route","수",565,1,4,570),
        new Sample("reverse","screenshot","그럼 반대로 4층에서 1층은?","route","수",565,4,1,570),
        new Sample("now","now","지금 인문관 1층에서 4층 가는데 계단이 빠름 엘베가 빠름?","route","화",1003,1,4,null),
        new Sample("eta","eta","내일 9시25분에 인문관 1층에서 4층 승강기 타면 얼마나 기다려?","wait","수",565,1,4,null),
        new Sample("complete","complete","내일 9시25분 출발해서 9시30분까지 인문관 1층에서 4층 도착하려는데 엘레베이터랑 계단 비교해줘","route","수",565,1,4,570),
        new Sample("missing-floor","missing","지금 인문관에서 계단이랑 엘베 소요시간 비교해줘","floor","화",1003,1,4,null),
        new Sample("complete-floor","missing","1층에서 4층","route","화",1003,1,4,null)
    };
    public static void main(String[] args)throws Exception {
        if(args.length!=1||!"--live".equals(args[0])){System.out.println("--live: CSV/사건 엔진·화16:43 고정·9문장·최대18호출");return;}
        DataLoader.CampusData data=new DataLoader().load(new File(DataLoader.DEFAULT_DIRECTORY));
        SimulationEngine engine=Main.createEngine(data,ApplicationOptions.parse(new String[]{"--elevator-events"}));
        QueryPrompt prompt=new QueryPrompt(data.getCampus(),data.getLayout(),data.getStudents());
        QueryService service=new QueryService(data.getCampus(),engine,engine.getCongestionAnalyzer(),QueryDataContext.localCsv(),data.getLayout());
        QueryFlow flow=new QueryFlow(new QueryValidator(data.getCampus(),data.getLayout()),service);
        Path report=Path.of("build","route-comparison-evaluation",LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS")));Files.createDirectories(report);
        Capture model=new Capture(new SunmoonChat(Path.of("../..").toAbsolutePath().normalize()),report);
        QueryConversation conversation=new QueryConversation();String group="";int passed=0;
        Building building=data.getCampus().getBuilding("B02");
        for(Sample sample:SAMPLES) {
            if(!group.equals(sample.group())){conversation=new QueryConversation();group=sample.group();}
            model.id=sample.id();int before=model.calls;boolean pass=false;String observation;
            try {
                QueryConversation.Turn turn=conversation.answerSemantic(sample.question(),new QueryScreenContext((sample.id().equals("agree")||sample.id().equals("departure")||sample.id().equals("complete-floor"))?"목":"화",(sample.id().equals("agree")||sample.id().equals("departure")||sample.id().equals("complete-floor"))?1080:1003),prompt,flow,model);conversation=turn.conversation();
                QueryFlow.ChatAnswer answer=turn.answer();ValidatedQuery q=answer.getFirstQuery();observation=answer.getSummary();
                if("ask".equals(sample.kind()))pass=q==null&&(observation.contains("시각")||observation.contains("몇 시"))&&observation.contains("출발")&&!observation.contains("변환하지 못");
                else if("floor".equals(sample.kind()))pass=q==null&&observation.contains("층")&&!observation.contains("변환하지 못");
                else {
                    Floor from=null,to=null;for(Floor floor:building.getFloors()){if(floor.getLabel().equals(""+sample.from()))from=floor;if(floor.getLabel().equals(""+sample.to()))to=floor;}
                    RouteComparisonResult expected=service.compareRoute(new RouteComparisonRequest(sample.day(),sample.minute(),building,from,to,sample.deadline()));
                    String stair=String.format(java.util.Locale.ROOT,"계단 %.1f초",expected.stairSeconds());
                    String elevator=String.format(java.util.Locale.ROOT,"승강기 %.1f초",expected.elevatorSeconds());
                    pass=q!=null&&q.getBuilding()==building&&q.getSelectedFloor()==to&&q.getDay().equals(sample.day())&&q.getTimeMinutes()==sample.minute()
                            &&observation.contains(from.getDisplayLabel()+" → "+to.getDisplayLabel())&&("wait".equals(sample.kind())?observation.contains(String.format(java.util.Locale.ROOT,"예상 대기시간은 %.1f초",expected.waitingSeconds()))&&!observation.contains("계단")&&!answer.getComparisonValues().contains("도착"):observation.contains(stair)&&observation.contains(elevator))
                            &&(sample.deadline()==null?!answer.getComparisonValues().contains("도착 기한"):answer.getComparisonValues().contains("도착 기한 "+Schedule.formatTime(sample.deadline())));
                }
                Files.writeString(report.resolve(sample.id()+".answer.txt"),observation+"\n"+answer.getComparisonValues(),StandardCharsets.UTF_8);
            }catch(Exception failure){observation="ERROR "+failure.getClass().getSimpleName()+": "+failure.getMessage();}
            if(pass)passed++;System.out.println((pass?"PASS ":"FAIL ")+sample.id()+" calls="+(model.calls-before)+" | "+observation);
        }
        System.out.println("CORPUS "+passed+"/"+SAMPLES.length+" calls="+model.calls+" REPORT "+report.toAbsolutePath());
        if(passed!=SAMPLES.length)System.exit(1);
    }
    private static final class Capture implements QueryConversation.Interpreter {
        final SunmoonChat client;final Path directory;int calls;String id;
        Capture(SunmoonChat client,Path directory){this.client=client;this.directory=directory;}
        public String interpret(String text)throws java.io.IOException,InterruptedException {
            if(++calls>18)throw new java.io.IOException("평가 호출 상한 초과");
            Files.writeString(directory.resolve(id+"."+calls+".prompt.txt"),text,StandardCharsets.UTF_8);
            String response=client.complete(text);Files.writeString(directory.resolve(id+"."+calls+".response.txt"),response,StandardCharsets.UTF_8);return response;
        }
    }
}
