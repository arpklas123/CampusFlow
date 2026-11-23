package campusflow.simulation;

/**
 * 하루치 인원 추이. 타임라인 그래프를 그리는 데 쓴다.
 *
 * 한 시점 스냅샷은 2~3ms면 나오지만 하루는 800분이 넘어 2초 가까이 걸린다.
 * 화면이 멈추면 안 되므로 요일별로 한 번 계산해 캐시하고, 계산은 배경에서 한다.
 */
public class DaySeries {
    private final String day;
    private final int startMinutes;
    private final int[] inClass;
    private final int[] waiting;
    private final int[] moving;
    private final int maxOnCampus;
    private final int maxMoving;
    private final int peakMovingMinute;

    private DaySeries(String day, int startMinutes, int[] inClass, int[] waiting, int[] moving) {
        this.day = day;
        this.startMinutes = startMinutes;
        this.inClass = inClass;
        this.waiting = waiting;
        this.moving = moving;

        int onCampus = 1;
        int move = 0;
        int peakAt = startMinutes;
        for (int i = 0; i < inClass.length; i++) {
            onCampus = Math.max(onCampus, inClass[i] + waiting[i]);
            if (moving[i] > move) {
                move = moving[i];
                peakAt = startMinutes + i;
            }
        }
        this.maxOnCampus = onCampus;
        this.maxMoving = move;
        this.peakMovingMinute = peakAt;
    }

    /** 하루를 1분 단위로 훑는다. 배경 스레드에서 부를 것. */
    public static DaySeries compute(SimulationEngine engine, String day) {
        int start = engine.getDayStartMinutes();
        int end = engine.getDayEndMinutes();
        int size = end - start + 1;
        int[] inClass = new int[size];
        int[] waiting = new int[size];
        int[] moving = new int[size];

        for (int i = 0; i < size; i++) {
            SimulationSnapshot snapshot = engine.snapshotAt(day, start + i);
            inClass[i] = snapshot.getInClassCount();
            waiting[i] = snapshot.getWaitingCount();
            moving[i] = snapshot.getMovingCount();
        }
        return new DaySeries(day, start, inClass, waiting, moving);
    }

    public String getDay() {
        return day;
    }

    public int size() {
        return inClass.length;
    }

    public int getStartMinutes() {
        return startMinutes;
    }

    public int getInClassAt(int index) {
        return index >= 0 && index < inClass.length ? inClass[index] : 0;
    }

    public int getWaitingAt(int index) {
        return index >= 0 && index < waiting.length ? waiting[index] : 0;
    }

    public int getMovingAt(int index) {
        return index >= 0 && index < moving.length ? moving[index] : 0;
    }

    /** 수업 + 대기의 최댓값. 면적 그래프의 세로 기준. */
    public int getMaxOnCampus() {
        return maxOnCampus;
    }

    public int getMaxMoving() {
        return maxMoving;
    }

    public int getPeakMovingMinute() {
        return peakMovingMinute;
    }
}
