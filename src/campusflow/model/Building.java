package campusflow.model;

public class Building {
    private final String id;
    private final String name;
    private final int capacity;
    private final int x;
    private final int y;
    private int currentPeople;

    public Building(String id, String name, int capacity, int x, int y) {
        this.id = id;
        this.name = name;
        this.capacity = capacity;
        this.x = x;
        this.y = y;
        this.currentPeople = 0;
    }

    public String getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public int getCapacity() {
        return capacity;
    }

    public int getX() {
        return x;
    }

    public int getY() {
        return y;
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

    public double getCongestionRatio() {
        if (capacity <= 0) return 0.0;
        return (double) currentPeople / capacity;
    }

    @Override
    public String toString() {
        return name;
    }
}
