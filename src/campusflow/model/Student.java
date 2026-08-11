package campusflow.model;

/**
 * 학생. 불변이다.
 *
 * 예전에는 현재 위치를 필드로 들고 시뮬레이션이 매 틱 이를 갱신했다.
 * 그래서 같은 시각을 두 번 계산하면 결과가 달라졌다.
 * 지금은 위치를 갖지 않는다 — 어느 시각에 어디 있는지는 시간표에서 그때그때 계산한다.
 */
public class Student {
    private final String studentId;
    private final String name;
    private final String major;
    private final int grade;
    private final Floor startFloor;
    private final double walkingSpeed;
    private final TimeTable timeTable = new TimeTable();

    public Student(String studentId, String name, String major, int grade,
                   Floor startFloor, double walkingSpeed) {
        this.studentId = studentId;
        this.name = name;
        this.major = major;
        this.grade = grade;
        this.startFloor = startFloor;
        this.walkingSpeed = walkingSpeed;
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

    public int getGrade() {
        return grade;
    }

    /**
     * 하루의 출발 지점.
     *
     * 원본에 거주지 정보가 없어 "주중 가장 이른 수업이 열리는 층"으로 채워져 있다.
     * 생활관·정류장이 노드로 들어오면 그때 실제 출발지로 바뀐다.
     */
    public Floor getStartFloor() {
        return startFloor;
    }

    /** 보행 속도(m/s). 이동 시간 계산이 들어오면 쓰인다. */
    public double getWalkingSpeed() {
        return walkingSpeed;
    }

    public TimeTable getTimeTable() {
        return timeTable;
    }

    @Override
    public String toString() {
        return name;
    }
}
