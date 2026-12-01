package campusflow.test;

import campusflow.model.*;
import campusflow.simulation.elevator.*;
import java.util.*;
import java.lang.reflect.*;
import java.util.concurrent.*;

/** 완료 기록 복원이 기존 생성 중 관측 예측과 같고 미래/숨은 정보 및 원 운행을 읽지 않는지 확인한다. */
public final class ElevatorObservedEtaTest implements TestSuite {
    public String getName(){return "완료 기록의 관측 ETA 복원·미래 격리";}
    public void run(Assertions check)throws Exception{
        Fixture f=new Fixture(2);
        oracle(check,f);oracle(check,new Fixture(2,2));
        GroupElevatorSimulation empty=f.run(Collections.<ElevatorRequest>emptyList());
        ElevatorEtaEstimate idle=empty.estimateAt(10,f.floors.get(0),f.floors.get(3),0);
        check.near("빈 차량 출발층 문 열기 대기",3,idle.getWaitingSeconds(),0);
        check.near("승차1+닫기2+주행12+열기3+하차4",22,idle.getRidingSeconds(),0);
        GroupElevatorSimulation one=f.run(Arrays.asList(f.request("A",0,1,4),f.request("B",1,1,2),f.request("future",80,1,4)));
        GroupElevatorSimulation two=f.run(Arrays.asList(f.request("A",0,1,4),f.request("B",1,1,4),f.request("future-other",3.6,4,1)));
        ElevatorEtaEstimate a=one.estimateAt(3.5,f.floors.get(0),f.floors.get(3),0),b=two.estimateAt(3.5,f.floors.get(0),f.floors.get(3),0);
        check.near("미래 호출·미탑승 목적층을 바꿔도 대기 동일",a.getWaitingSeconds(),b.getWaitingSeconds(),0);
        check.near("미래 호출·미탑승 목적층을 바꿔도 승차 동일",a.getRidingSeconds(),b.getRidingSeconds(),0);
        check.same("숨은 대기 목적층 근사 수",1,a.getUnknownDestinationCount());
        ElevatorCarSnapshot before=one.getCars().get("A").snapshotAtSeconds(3.5);long predictions=one.getPredictionCount();
        ExecutorService executor=Executors.newFixedThreadPool(2);
        try{
            List<Future<ElevatorEtaEstimate>> results=new ArrayList<Future<ElevatorEtaEstimate>>();
            for(int i=0;i<8;i++)results.add(executor.submit(new Callable<ElevatorEtaEstimate>(){public ElevatorEtaEstimate call(){return one.estimateAt(3.5,f.floors.get(0),f.floors.get(3),0);}}));
            for(Future<ElevatorEtaEstimate> result:results)check.near("동시 관측 예측은 독립",a.getAlightingCompleteSeconds(),result.get().getAlightingCompleteSeconds(),0);
        }finally{executor.shutdownNow();}
        ElevatorCarSnapshot after=one.getCars().get("A").snapshotAtSeconds(3.5);
        check.same("예측으로 실제 탑승 바뀌지 않음",before.getOnboardCount(),after.getOnboardCount());
        check.same("예측으로 실제 대기 바뀌지 않음",before.getQueuedCount(),after.getQueuedCount());
        check.truth("원 생성 계측을 변경하지 않음",predictions==one.getPredictionCount());
        for(double bad:new double[]{-1,Double.NaN,Double.POSITIVE_INFINITY}){
            boolean rejected=false;try{one.estimateAt(bad,f.floors.get(0),f.floors.get(3),0);}catch(IllegalArgumentException expectedFailure){rejected=true;}
            check.truth("잘못된 관측 시각 거부",rejected);
        }
        boolean foreign=false;try{one.estimateAt(3.5,new Floor("1",f.building,"1",100,1),f.floors.get(3),0);}catch(IllegalArgumentException expectedFailure){foreign=true;}
        check.truth("등록 객체 동일성 유지",foreign);
    }
    private static void oracle(Assertions check,Fixture f)throws Exception {
        List<ElevatorRequest> demand=Arrays.asList(f.request("A",0,1,4),f.request("B",1,1,3),f.request("C",2,2,4),f.request("D",4,4,1),f.request("future",80,1,2));
        for(double now:new double[]{0,.5,1,2,2.9,3,3.5,4,4.5,5,5.5,6,7,8.5,15.5,18.5,25.5,40.5,75.5,80,100.5}){
            Object session=session(f.group,demand);advance(session,now);
            Class<?> type=session.getClass();Method estimate=type.getDeclaredMethod("estimate",double.class,ElevatorRequest.class);estimate.setAccessible(true);
            ElevatorEtaEstimate expected=(ElevatorEtaEstimate)estimate.invoke(session,now,f.request("@query",now+.25,4,1));
            Constructor<GroupElevatorSimulation> finish=GroupElevatorSimulation.class.getDeclaredConstructor(type);finish.setAccessible(true);
            GroupElevatorSimulation completed=finish.newInstance(session);
            ElevatorEtaEstimate actual=completed.estimateAt(now,f.floors.get(3),f.floors.get(0),.25);
            check.near("관측 복원 대기는 생성 중 관측과 동일 "+now,expected.getWaitingSeconds(),actual.getWaitingSeconds(),1e-8);
            check.near("관측 복원 승차는 생성 중 관측과 동일 "+now,expected.getRidingSeconds(),actual.getRidingSeconds(),1e-8);
            check.same("미탑승 목적층 근사 인원 동일",expected.getUnknownDestinationCount(),actual.getUnknownDestinationCount());
            check.same("배정 호기 동일",expected.getElevator().getId(),actual.getElevator().getId());
        }
    }
    private static Object session(ElevatorGroup group,List<ElevatorRequest> requests)throws Exception{
        Class<?> type=Class.forName("campusflow.simulation.elevator.GroupElevatorSimulation$Session");Constructor<?> ctor=type.getDeclaredConstructor(ElevatorGroup.class);ctor.setAccessible(true);Object session=ctor.newInstance(group);
        Method submit=type.getDeclaredMethod("submit",ElevatorRequest.class,Class.forName("campusflow.simulation.elevator.GroupElevatorSimulation$Completion"));submit.setAccessible(true);
        for(ElevatorRequest request:requests)submit.invoke(session,request,null);return session;
    }
    private static void advance(Object session,double now)throws Exception{
        Field field=session.getClass().getDeclaredField("timeline");field.setAccessible(true);Object timeline=field.get(session);
        Field queue=timeline.getClass().getDeclaredField("events");queue.setAccessible(true);Queue<?> events=(Queue<?>)queue.get(timeline);
        Method run=timeline.getClass().getDeclaredMethod("runOne");run.setAccessible(true);
        while(!events.isEmpty()){
            Field time=events.peek().getClass().getDeclaredField("time");time.setAccessible(true);if(time.getDouble(events.peek())>now)break;run.invoke(timeline);
        }
    }
    private static final class Fixture{
        final Campus campus=new Campus();final Building building=new Building("B","시험관",PlaceKind.LECTURE,0,0);final List<Floor> floors=new ArrayList<Floor>();final ElevatorGroup group;
        Fixture(int capacity){this(capacity,1);}
        Fixture(int capacity,int count){
            campus.addBuilding(building);for(int i=1;i<=4;i++){Floor floor=new Floor("F"+i,building,""+i,100,1);floors.add(floor);campus.addFloor(floor);}
            List<ElevatorGroup.Member> members=new ArrayList<ElevatorGroup.Member>();
            for(int i=0;i<count;i++) {
                Elevator car=new Elevator(""+(char)('A'+i),floors,capacity,1,4,30,8,"합성 사양");campus.addElevator(car);
                members.add(new ElevatorGroup.Member(car,new ElevatorRunSettings(floors.get(i==0?0:3),0,3,2,1,4,"합성 서비스")));
            }
            group=new ElevatorGroup(campus,"G",members,"합성 공동 승강장");
        }
        ElevatorRequest request(String id,double at,int from,int to){return new ElevatorRequest(id,at,floors.get(from-1),floors.get(to-1));}
        GroupElevatorSimulation run(List<ElevatorRequest> requests){return new GroupElevatorSimulation(group,new ElevatorDemand(campus,requests));}
    }
}
