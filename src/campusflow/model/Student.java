package campusflow.model;

public class Student {
    private final String studentId;
    private final String name;
    private final String major;
    private final double walkingSpeed;
    private final TimeTable timeTable;
    private Building currentBuilding;

    public Student(String studentId, String name, String major, Building startBuilding, double walkingSpeed) {
        this.studentId = studentId;
        this.name = name;
        this.major = major;
        this.currentBuilding = startBuilding;
        this.walkingSpeed = walkingSpeed;
        this.timeTable = new TimeTable();
    }

    public String getStudentId() {
        return studentId;
    }

    public String getName() {
        return name;
    }

    public String getMajor() {
        return major;
    }

    public double getWalkingSpeed() {
        return walkingSpeed;
    }

    public Building getCurrentBuilding() {
        return currentBuilding;
    }

    public void setCurrentBuilding(Building currentBuilding) {
        this.currentBuilding = currentBuilding;
    }

    public TimeTable getTimeTable() {
        return timeTable;
    }
}
