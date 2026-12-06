package campusflow.simulation.elevator;

import campusflow.model.Campus;
import campusflow.model.Elevator;
import campusflow.model.Floor;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

/** 명시적 단일 호기 시나리오. 생성 때 사건을 처리하고 조회는 완성 기록만 읽는다. */
public final class SingleCarSimulation {
    private final Elevator elevator;
    private final ElevatorRunSettings settings;
    private final List<ElevatorRide> rides;
    private final Map<String, ElevatorRide> ridesById;
    private final List<Frame> frames;
    private final double[] requested, boarded, arrived;
    private final double endSeconds;
    private final int boardingCapacity;

    public SingleCarSimulation(Campus campus, Elevator elevator,
            ElevatorRunSettings settings, ElevatorDemand demand) {
        this(elevator, settings, validatedBuilder(campus, elevator, settings, demand));
    }

    private static Builder validatedBuilder(Campus campus, Elevator elevator,
            ElevatorRunSettings settings, ElevatorDemand demand) {
        if (campus == null || elevator == null || settings == null || demand == null
                || !campus.getElevators().contains(elevator)
                || !elevator.getStops().contains(settings.getInitialFloor())) {
            throw new IllegalArgumentException("등록된 단일 호기·초기 정차층·실행 설정·수요를 확인하세요.");
        }
        for (ElevatorRequest request : demand.getRequests()) {
            if (campus.getFloor(request.getOrigin().getId()) != request.getOrigin()
                    || campus.getFloor(request.getDestination().getId()) != request.getDestination()
                    || !elevator.getStops().contains(request.getOrigin())
                    || !elevator.getStops().contains(request.getDestination())
                    || request.getRequestedSeconds() < settings.getStartSeconds()) {
                throw new IllegalArgumentException("단일 호기가 서비스할 수 없는 요청 또는 시작 전 요청입니다: " + request.getId());
            }
        }
        return new Builder(elevator, settings, demand);
    }

    SingleCarSimulation(Elevator elevator, ElevatorRunSettings settings, Builder builder) {
        this.elevator = elevator;
        this.settings = settings;
        boardingCapacity = builder.boardingCapacity;
        builder.run();
        List<ElevatorRide> completed = new ArrayList<ElevatorRide>();
        Map<String, ElevatorRide> byId = new LinkedHashMap<String, ElevatorRide>();
        for (Passenger passenger : builder.passengers.values()) {
            if (!Double.isFinite(passenger.boarded) || !Double.isFinite(passenger.arrived)) {
                throw new IllegalStateException("승강기 요청이 처리되지 않았습니다: " + passenger.request.getId());
            }
            ElevatorRide ride = new ElevatorRide(passenger.request, passenger.boarded,
                    passenger.arrived, passenger.denied);
            completed.add(ride);
            byId.put(passenger.request.getId(), ride);
        }
        Collections.sort(completed, new Comparator<ElevatorRide>() {
            public int compare(ElevatorRide a, ElevatorRide b) {
                int time = Double.compare(a.getRequest().getRequestedSeconds(), b.getRequest().getRequestedSeconds());
                return time == 0 ? a.getRequest().getId().compareTo(b.getRequest().getId()) : time;
            }
        });
        rides = Collections.unmodifiableList(completed);
        ridesById = Collections.unmodifiableMap(byId);
        frames = Collections.unmodifiableList(new ArrayList<Frame>(builder.frames));
        requested = new double[rides.size()];
        boarded = new double[rides.size()];
        arrived = new double[rides.size()];
        for (int i = 0; i < rides.size(); i++) {
            requested[i] = rides.get(i).getRequest().getRequestedSeconds();
            boarded[i] = rides.get(i).getBoardedSeconds();
            arrived[i] = rides.get(i).getArrivedSeconds();
        }
        Arrays.sort(requested); Arrays.sort(boarded); Arrays.sort(arrived);
        endSeconds = builder.carEndSeconds;
    }

    public Elevator getElevator() { return elevator; }
    public ElevatorRunSettings getSettings() { return settings; }
    public int getBoardingCapacity() { return boardingCapacity; }
    public List<ElevatorRide> getRides() { return rides; }
    /** 마지막 문 닫힘 완료까지 포함한 실행 종료 시각. */
    public double getEndSeconds() { return endSeconds; }

    public ElevatorRide getRide(String requestId) {
        ElevatorRide result = ridesById.get(requestId);
        if (result == null) throw new IllegalArgumentException("승강기 요청을 찾을 수 없습니다: " + requestId);
        return result;
    }

    public ElevatorCarSnapshot snapshotAtSeconds(double seconds) {
        if (!Double.isFinite(seconds) || seconds < 0) {
            throw new IllegalArgumentException("승강기 조회 시각은 유한한 0 이상 값이어야 합니다.");
        }
        if (seconds < settings.getStartSeconds()) {
            Floor initial = settings.getInitialFloor();
            return new ElevatorCarSnapshot(seconds, Elevator.level(initial), ElevatorCarSnapshot.Phase.IDLE,
                    ElevatorCarSnapshot.Direction.IDLE, initial, initial, rides.size(), 0, 0, 0, elevator.getCapacity(), boardingCapacity, settings.getAreaLimit());
        }
        int low = 0, high = frames.size();
        while (low < high) {
            int middle = (low + high) >>> 1;
            if (frames.get(middle).time <= seconds) low = middle + 1; else high = middle;
        }
        Frame frame = frames.get(Math.max(0, low - 1));
        double position = Elevator.level(frame.floor);
        if (frame.phase == ElevatorCarSnapshot.Phase.MOVING) {
            double fraction = Math.max(0, Math.min(1, (seconds - frame.time) / (frame.until - frame.time)));
            position += (Elevator.level(frame.target) - position) * fraction;
        }
        int begun = upper(requested, seconds), entered = upper(boarded, seconds), finished = upper(arrived, seconds);
        ElevatorCarSnapshot.Direction direction = frame.direction == 0 ? ElevatorCarSnapshot.Direction.IDLE
                : (frame.direction > 0 ? ElevatorCarSnapshot.Direction.UP : ElevatorCarSnapshot.Direction.DOWN);
        return new ElevatorCarSnapshot(seconds, position, frame.phase, direction,
                frame.phase == ElevatorCarSnapshot.Phase.MOVING ? null : frame.floor,
                frame.target, rides.size() - begun, begun - entered, entered - finished, finished,
                elevator.getCapacity(), boardingCapacity, settings.getAreaLimit());
    }

    private static int upper(double[] values, double time) {
        int low = 0, high = values.length;
        while (low < high) {
            int middle = (low + high) >>> 1;
            if (values[middle] <= time) low = middle + 1; else high = middle;
        }
        return low;
    }

    interface Completion { void arrived(ElevatorRide ride); }

    private static final class Passenger {
        final ElevatorRequest request;
        final Completion completion;
        double boarded = Double.NaN, arrived = Double.NaN;
        int denied;
        Passenger(ElevatorRequest request, Completion completion) {
            this.request = request; this.completion = completion;
        }
    }

    /** 완료 기록에서 관측 시점의 상태만 복원한다. 미래 요청/숨은 대기 목적층/학생 콜백은 복사하지 않는다. */
    void restoreObservedTo(Builder target, double now) {
        if (!Double.isFinite(now) || now < settings.getStartSeconds() || target.elevator != elevator
                || target.boardingCapacity != boardingCapacity || !target.passengers.isEmpty())
            throw new IllegalArgumentException("같은 등록 호기의 빈 상태와 운행 시작 이후 관측 시각이 필요합니다.");
        int low=0,high=frames.size();
        while(low<high){int middle=(low+high)>>>1;if(frames.get(middle).time<=now)low=middle+1;else high=middle;}
        Frame frame=frames.get(Math.max(0,low-1));
        target.floor=target.stops.indexOf(frame.floor);target.direction=frame.direction;target.phase=frame.phase;
        target.time=now;target.carEndSeconds=now;target.frames.clear();target.frames.add(frame);
        for(ElevatorRide ride:rides){
            ElevatorRequest request=ride.getRequest();
            if(request.getRequestedSeconds()>now||ride.getArrivedSeconds()<=now)continue;
            if(ride.getBoardedSeconds()<=now){
                Passenger copy=new Passenger(request,null);copy.boarded=ride.getBoardedSeconds();
                target.riders.add(copy);target.passengers.put(request.getId(),copy);
            }else{
                ElevatorHallCall call=request.getHallCall();
                Floor assumed=call.getDirection()==ElevatorHallCall.Direction.UP?target.stops.get(target.stops.size()-1):target.stops.get(0);
                Passenger copy=new Passenger(new ElevatorRequest(call.getRequestId(),call.getRequestedSeconds(),call.getOrigin(),assumed),null);
                target.waiting.add(copy);target.passengers.put(copy.request.getId(),copy);
            }
        }
        Collections.sort(target.riders,new Comparator<Passenger>(){public int compare(Passenger a,Passenger b){
            int boarded=Double.compare(a.boarded,b.boarded);return boarded!=0?boarded:target.compareRequests(a,b);
        }});
        // 이미 시작된 물리 사건의 잔여 단계만 예약한다. 아직 도착하지 않은 실제 호출은 예약하지 않는다.
        Kind next;Passenger passenger=null;int destination=-1;double until;
        switch(frame.phase){
            case IDLE:return;
            case MOVING:next=Kind.ARRIVE;until=frame.until;destination=target.stops.indexOf(frame.target);break;
            case OPENING:next=Kind.OPENED;until=frame.time+settings.getDoorOpenSeconds();break;
            case UNLOADING:next=Kind.ALIGHTED;until=frame.time+settings.getAlightingSeconds();passenger=target.departing();
                if(passenger==null)throw new IllegalStateException("관측 중 하차 승객이 없습니다.");break;
            case BOARDING:next=Kind.BOARDED;until=frame.time+settings.getBoardingSeconds();
                for(Passenger rider:target.riders)if(rider.boarded==frame.time&&rider.request.getOrigin()==frame.floor){passenger=rider;break;}
                if(passenger==null)throw new IllegalStateException("관측 중 승차 승객이 없습니다.");break;
            case CLOSING:next=Kind.CLOSED;until=frame.time+settings.getDoorCloseSeconds();break;
            default:throw new IllegalStateException("관측할 수 없는 차량 단계입니다.");
        }
        if(!Double.isFinite(until)||until<now)throw new IllegalStateException("관측 상태의 잔여 사건 시각이 올바르지 않습니다.");
        target.schedule(until,next,passenger,destination);
    }

    private static final class Frame {
        final double time, until;
        final ElevatorCarSnapshot.Phase phase;
        final Floor floor, target;
        final int direction;
        Frame(double time, double until, ElevatorCarSnapshot.Phase phase, Floor floor, Floor target, int direction) {
            this.time = time; this.until = until; this.phase = phase;
            this.floor = floor; this.target = target; this.direction = direction;
        }
    }

    // 같은 시각에는 승객 도착을 먼저 등록하고 상태 변경 후의 판단을 마지막에 처리한다.
    private enum Kind { ACTIVITY, WALK_ADMISSION, DISPATCH, REQUEST, ARRIVE, OPENED, ALIGHTED, CONTINUE_SERVICE, BOARDED, CLOSED, WAKE, CHOICE }

    private static final class Event {
        final double time;
        final Kind kind;
        final Passenger passenger;
        final int floor;
        final long serial;
        final Runnable activity;
        final Builder owner;
        final String key;
        Event(double time, Kind kind, Passenger passenger, int floor, long serial,
                Runnable activity, Builder owner, String key) {
            this.time = time; this.kind = kind; this.passenger = passenger;
            this.floor = floor; this.serial = serial; this.activity = activity;
            this.owner = owner; this.key = key;
        }
    }

    /** 차량과 학생의 모든 사건을 같은 시계로 진행하는 생성 전용 큐. */
    static final class Timeline {
        private double time;
        private long serial;
        private final PriorityQueue<Event> events = new PriorityQueue<Event>(11, new Comparator<Event>() {
            @Override
            public int compare(Event a, Event b) {
                int time = Double.compare(a.time, b.time);
                if (time != 0) return time;
                int kind = a.kind.compareTo(b.kind);
                if (kind != 0) return kind;
                if (a.key != null && b.key != null) {
                    int id = a.key.compareTo(b.key);
                    if (id != 0) return id;
                }
                if (a.owner != null && b.owner != null) {
                    int car = a.owner.elevator.getId().compareTo(b.owner.elevator.getId());
                    if (car != 0) return car;
                }
                return Long.compare(a.serial, b.serial);
            }
        });
        Timeline(double start) { time = start; }
        Event add(double at, Kind kind, Passenger passenger, int floor, Runnable action, Builder owner, String key) {
            if (!Double.isFinite(at) || at < time) {
                throw new IllegalArgumentException("사건은 현재 이후의 유한한 시각이어야 합니다.");
            }
            Event event = new Event(at, kind, passenger, floor, serial++, action, owner, key);
            events.add(event);
            return event;
        }
        void activity(double at, Runnable action) {
            if (action == null) throw new IllegalArgumentException("학생 활동이 필요합니다.");
            add(at, Kind.ACTIVITY, null, -1, action, null, null);
        }
        void dispatch(double at, String requestId, Runnable action) {
            add(at, Kind.DISPATCH, null, -1, action, null, requestId);
        }
        void walkAdmission(double at, String requestId, Runnable action) {
            add(at, Kind.WALK_ADMISSION, null, -1, action, null, requestId);
        }
        void choice(double at, String requestId, Runnable action) {
            add(at, Kind.CHOICE, null, -1, action, null, requestId);
        }
        boolean runOne() {
            if (events.isEmpty()) return false;
            Event event = events.remove();
            time = event.time;
            if (event.owner == null) event.activity.run(); else event.owner.handle(event);
            return true;
        }
        void run() {
            while (runOne()) { /* 기존 정렬 순서대로 공통 사건 처리 */ }
        }
    }

    static final class Builder {
        final Elevator elevator;
        final int boardingCapacity;
        final ElevatorRunSettings settings;
        final Timeline timeline;
        final List<Floor> stops;
        final Map<String, Passenger> passengers = new LinkedHashMap<String, Passenger>();
        final List<Passenger> waiting = new ArrayList<Passenger>();
        final List<Passenger> riders = new ArrayList<Passenger>();
        final List<Frame> frames = new ArrayList<Frame>();
        int floor, direction;
        double time, carEndSeconds;
        ElevatorCarSnapshot.Phase phase = ElevatorCarSnapshot.Phase.IDLE;
        private Event continuation;

        Builder(Elevator elevator, ElevatorRunSettings settings, ElevatorDemand demand) {
            this(elevator, settings, demand, new Timeline(settings.getStartSeconds()));
        }

        Builder(Elevator elevator, ElevatorRunSettings settings, ElevatorDemand demand, Timeline timeline) {
            this.elevator = elevator; this.settings = settings;
            boardingCapacity = settings.boardingCapacityFor(elevator);
            this.timeline = timeline;
            stops = new ArrayList<Floor>(elevator.getStops());
            Collections.sort(stops, new Comparator<Floor>() {
                @Override
                public int compare(Floor a, Floor b) { return Integer.compare(Elevator.level(a), Elevator.level(b)); }
            });
            floor = stops.indexOf(settings.getInitialFloor());
            time = settings.getStartSeconds();
            carEndSeconds = time;
            record(time, stops.get(floor));
            for (ElevatorRequest request : demand.getRequests()) {
                addRequest(request, null);
            }
        }

        void addRequest(ElevatorRequest request, Completion completion) {
            if (request.getRequestedSeconds() < time || passengers.containsKey(request.getId())) {
                throw new IllegalArgumentException("승강기 요청의 시각 또는 식별자가 잘못되었습니다.");
            }
            Passenger passenger = new Passenger(request, completion);
            passengers.put(request.getId(), passenger);
            schedule(request.getRequestedSeconds(), Kind.REQUEST, passenger, -1);
        }

        void activity(double at, Runnable activity) {
            timeline.activity(at, activity);
        }

        void run() {
            timeline.run();
        }

        private void handle(Event event) {
            if (continuation == event) continuation = null;
            time = event.time;
            carEndSeconds = time;
            switch (event.kind) {
                case REQUEST:
                    int index = 0;
                    while (index < waiting.size() && compareRequests(waiting.get(index), event.passenger) < 0) index++;
                    waiting.add(index, event.passenger);
                    if (phase == ElevatorCarSnapshot.Phase.IDLE) schedule(time, Kind.WAKE, null, -1);
                    break;
                case ARRIVE:
                    floor = event.floor;
                    phase = ElevatorCarSnapshot.Phase.IDLE;
                    schedule(time, Kind.WAKE, null, floor);
                    break;
                case OPENED:
                case CONTINUE_SERVICE:
                    unloadNext();
                    break;
                case ALIGHTED:
                    riders.remove(event.passenger);
                    event.passenger.arrived = time;
                    if (event.passenger.completion != null) {
                        event.passenger.completion.arrived(new ElevatorRide(event.passenger.request,
                                event.passenger.boarded, time, event.passenger.denied));
                    }
                    schedule(time, Kind.CONTINUE_SERVICE, null, -1);
                    break;
                case BOARDED:
                    boardNext();
                    break;
                case CLOSED:
                    phase = ElevatorCarSnapshot.Phase.IDLE;
                    schedule(time, Kind.WAKE, null, -2);
                    break;
                case WAKE:
                    if (phase == ElevatorCarSnapshot.Phase.IDLE) advance(event.floor >= 0, event.floor == -2);
                    break;
                default:
                    throw new IllegalStateException("알 수 없는 승강기 사건입니다.");
            }
        }

        /** 처리된 과거 기록의 마지막 이동 구간만 보간한다. 미래 큐를 읽지 않는다. */
        double positionAt(double seconds) {
            Frame frame = frames.get(frames.size() - 1);
            double position = Elevator.level(frame.floor);
            if (frame.phase == ElevatorCarSnapshot.Phase.MOVING) {
                double fraction = Math.max(0, Math.min(1, (seconds - frame.time) / (frame.until - frame.time)));
                position += (Elevator.level(frame.target) - position) * fraction;
            }
            return position;
        }

        void schedule(double at, Kind kind, Passenger passenger, int destination) {
            Event event = timeline.add(at, kind, passenger, destination, null, this,
                    passenger == null ? null : passenger.request.getId());
            if (kind != Kind.REQUEST) continuation = event;
        }

        /** CHOICE 경계에서만 사용. 현재 인원/진행 사건을 독립 상태로 옮기며 미래 큐/실제 콜백은 읽지 않는다. */
        int copyObservedTo(Builder target, double now, Completion completion) {
            if (!Double.isFinite(now) || now < time) throw new IllegalArgumentException("현재 이후의 관측 시각이 필요합니다.");
            target.floor = floor; target.direction = direction; target.phase = phase;
            target.time = now; target.carEndSeconds = now;
            target.frames.clear(); target.frames.add(frames.get(frames.size() - 1));
            for (Passenger passenger : riders) {
                Passenger copy = new Passenger(passenger.request, completion);
                copy.boarded = passenger.boarded;
                target.riders.add(copy); target.passengers.put(copy.request.getId(), copy);
            }
            for (Passenger passenger : waiting) {
                ElevatorHallCall call = passenger.request.getHallCall();
                Floor assumed = call.getDirection() == ElevatorHallCall.Direction.UP
                        ? stops.get(stops.size() - 1) : stops.get(0);
                Passenger copy = new Passenger(new ElevatorRequest(call.getRequestId(), call.getRequestedSeconds(),
                        call.getOrigin(), assumed), completion);
                target.waiting.add(copy); target.passengers.put(copy.request.getId(), copy);
            }
            if (continuation != null) {
                Passenger copy = continuation.passenger == null ? null
                        : target.passengers.get(continuation.passenger.request.getId());
                if (continuation.passenger != null && copy == null) throw new IllegalStateException("진행 중 승객이 관측에 없습니다.");
                target.schedule(continuation.time, continuation.kind, copy, continuation.floor);
            }
            return waiting.size();
        }

        int compareRequests(Passenger a, Passenger b) {
            int order = Double.compare(a.request.getRequestedSeconds(), b.request.getRequestedSeconds());
            return order == 0 ? a.request.getId().compareTo(b.request.getId()) : order;
        }

        double after(double seconds) {
            double next = time + seconds;
            if (!Double.isFinite(seconds) || !Double.isFinite(next)
                    || seconds < 0 || (seconds > 0 && next <= time)) {
                throw new IllegalArgumentException("승강기 사건 시각이 표현 가능한 범위를 넘습니다.");
            }
            return next;
        }

        void record(double until, Floor target) {
            Frame frame = new Frame(time, until, phase, stops.get(floor), target, direction);
            if (!frames.isEmpty() && frames.get(frames.size() - 1).time == time) frames.set(frames.size() - 1, frame);
            else frames.add(frame);
        }

        int callDirection(Passenger passenger) {
            return passenger.request.getHallCall().getDirection() == ElevatorHallCall.Direction.UP ? 1 : -1;
        }

        boolean atOrigin(Passenger passenger) { return passenger.request.getHallCall().getOrigin() == stops.get(floor); }

        boolean hasHere(int dir) {
            for (Passenger passenger : waiting) if (atOrigin(passenger) && callDirection(passenger) == dir) return true;
            return false;
        }

        boolean hasAhead(int dir) {
            int current = Elevator.level(stops.get(floor));
            for (Passenger passenger : riders) {
                if ((long) dir * (Elevator.level(passenger.request.getDestination()) - (long) current) > 0) return true;
            }
            if (riders.size() < boardingCapacity) {
                for (Passenger passenger : waiting) {
                    if ((long) dir * (Elevator.level(passenger.request.getHallCall().getOrigin()) - (long) current) > 0) return true;
                }
            }
            return false;
        }

        void chooseDirection() {
            if (direction == 0 && !waiting.isEmpty()) {
                Passenger oldest = waiting.get(0);
                int delta = Integer.compare(Elevator.level(oldest.request.getHallCall().getOrigin()), Elevator.level(stops.get(floor)));
                direction = delta == 0 ? callDirection(oldest) : delta;
            }
            boolean space = riders.size() < boardingCapacity;
            if (direction != 0 && (hasAhead(direction) || (space && hasHere(direction)))) return;
            if (direction != 0 && (hasAhead(-direction) || (space && hasHere(-direction)))) direction = -direction;
            else direction = 0;
        }

        Passenger departing() {
            for (Passenger passenger : riders) if (passenger.request.getDestination() == stops.get(floor)) return passenger;
            return null;
        }

        void denyHere() {
            if (riders.size() < boardingCapacity) return;
            for (Passenger passenger : waiting) {
                if (atOrigin(passenger) && callDirection(passenger) == direction) passenger.denied++;
            }
        }

        void advance(boolean atBoundary, boolean afterClosing) {
            chooseDirection();
            boolean leaving = afterClosing && !riders.isEmpty();
            if (!leaving && (departing() != null || (riders.size() < boardingCapacity && hasHere(direction)))) {
                phase = ElevatorCarSnapshot.Phase.OPENING;
                record(time, stops.get(floor));
                schedule(after(settings.getDoorOpenSeconds()), Kind.OPENED, null, -1);
                return;
            }
            if (atBoundary) denyHere();
            if (direction == 0) {
                phase = ElevatorCarSnapshot.Phase.IDLE;
                record(time, stops.get(floor));
                return;
            }
            int next = floor + direction;
            if (next < 0 || next >= stops.size()) throw new IllegalStateException("승강기가 등록 정차 범위를 벗어났습니다.");
            double travel = elevator.distance(stops.get(floor), stops.get(next)) / elevator.getSpeed();
            if (!Double.isFinite(travel) || travel <= 0) {
                throw new IllegalArgumentException("승강기 층간 주행 시간을 유한한 양수로 표현할 수 없습니다.");
            }
            double arrival = after(travel);
            phase = ElevatorCarSnapshot.Phase.MOVING;
            record(arrival, stops.get(next));
            schedule(arrival, Kind.ARRIVE, null, next);
        }

        void unloadNext() {
            Passenger passenger = departing();
            if (passenger == null) { boardNext(); return; }
            phase = ElevatorCarSnapshot.Phase.UNLOADING;
            record(time, stops.get(floor));
            schedule(after(settings.getAlightingSeconds()), Kind.ALIGHTED, passenger, -1);
        }

        void boardNext() {
            chooseDirection();
            Passenger selected = null;
            if (riders.size() < boardingCapacity) {
                for (Passenger passenger : waiting) {
                    if (atOrigin(passenger) && callDirection(passenger) == direction) { selected = passenger; break; }
                }
            }
            if (selected == null) {
                denyHere();
                phase = ElevatorCarSnapshot.Phase.CLOSING;
                record(time, stops.get(floor));
                schedule(after(settings.getDoorCloseSeconds()), Kind.CLOSED, null, -1);
                return;
            }
            waiting.remove(selected);
            riders.add(selected);
            selected.boarded = time;
            phase = ElevatorCarSnapshot.Phase.BOARDING;
            record(time, stops.get(floor));
            schedule(after(settings.getBoardingSeconds()), Kind.BOARDED, selected, -1);
        }
    }
}
