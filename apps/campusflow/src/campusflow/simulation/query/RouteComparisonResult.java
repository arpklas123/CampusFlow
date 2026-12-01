package campusflow.simulation.query;

/** 미제공 경로는 null이며 0초로 대체하지 않는다. */
public record RouteComparisonResult(RouteComparisonRequest request, Double stairSeconds,
        Double elevatorSeconds, Double waitingSeconds, Double ridingSeconds, String elevatorId,
        int unknownDestinations, String stairReason, String elevatorReason, boolean eventMode) { }
