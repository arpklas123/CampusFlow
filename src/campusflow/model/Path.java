package campusflow.model;

public class Path {
    private final Building from;
    private final Building to;
    private final double distance;
    private final int capacity;
    private int currentPeople;

    public Path(Building from, Building to, double distance, int capacity) {
        this.from = from;
        this.to = to;
        this.distance = distance;
        this.capacity = capacity;
        this.currentPeople = 0;
    }

    public Building getFrom() {
        return from;
    }

    public Building getTo() {
        return to;
    }

    public double getDistance() {
        return distance;
    }

    public int getCapacity() {
        return capacity;
    }

    public int getCurrentPeople() {
        return currentPeople;
    }

    public void resetPeople() {
        currentPeople = 0;
    }

    public void addPeople(int count) {
        currentPeople += count;
    }

    public Building getOther(Building building) {
        if (from.equals(building)) return to;
        if (to.equals(building)) return from;
        return null;
    }

    public double getCongestionRatio() {
        if (capacity <= 0) return 0.0;
        return (double) currentPeople / capacity;
    }

    public String getName() {
        return from.getName() + " → " + to.getName();
    }

    @Override
    public String toString() {
        return getName() + " (" + distance + "m)";
    }
}
