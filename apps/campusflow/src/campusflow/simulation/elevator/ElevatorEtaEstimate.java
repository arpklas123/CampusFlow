package campusflow.simulation.elevator;

import campusflow.model.Elevator;

/** 현재 관측만으로 실행한 독립 그룹 예측. 실제 미래 결과나 현장 보정값이 아니다. */
public final class ElevatorEtaEstimate {
    private final Elevator elevator;
    private final double observed, requested, boarded, arrived;
    private final int unknownDestinations, processedEvents;

    ElevatorEtaEstimate(Elevator elevator, double observed, ElevatorRide ride,
            int unknownDestinations, int processedEvents) {
        this.elevator = elevator; this.observed = observed;
        requested = ride.getRequest().getRequestedSeconds();
        boarded = ride.getBoardedSeconds(); arrived = ride.getArrivedSeconds();
        this.unknownDestinations = unknownDestinations; this.processedEvents = processedEvents;
    }
    public Elevator getElevator() { return elevator; }
    public double getObservedSeconds() { return observed; }
    public double getRequestedSeconds() { return requested; }
    public double getBoardingStartSeconds() { return boarded; }
    public double getAlightingCompleteSeconds() { return arrived; }
    public double getWaitingSeconds() { return boarded - requested; }
    public double getRidingSeconds() { return arrived - boarded; }
    /** 미탑승 목적층을 읽지 않고 호출 방향의 끝층으로 근사한 인원. 보수적 상한 보장은 아니다. */
    public int getUnknownDestinationCount() { return unknownDestinations; }
    public int getProcessedEvents() { return processedEvents; }
}
