package campusflow.simulation.elevator;

import campusflow.model.Campus;
import campusflow.model.Elevator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 같은 시작 시각의 명시적 그룹 등록부. 호기를 둘 이상의 그룹에 중복 등록하지 않는다. */
public final class ElevatorNetwork {
    private final Campus campus;
    private final Map<String, ElevatorGroup> groups;
    private final Map<Elevator, ElevatorGroup> owners;
    private final double startSeconds;
    private final String source;

    public ElevatorNetwork(Campus campus, List<ElevatorGroup> input, String source) {
        if (campus == null || input == null || input.isEmpty() || source == null || source.trim().isEmpty()) {
            throw new IllegalArgumentException("캠퍼스·비어 있지 않은 그룹 목록·등록 근거가 필요합니다.");
        }
        for (ElevatorGroup group : input) {
            if (group == null || group.getCampus() != campus) {
                throw new IllegalArgumentException("네트워크 그룹은 같은 캠퍼스 객체를 사용해야 합니다.");
            }
        }
        List<ElevatorGroup> ordered = new ArrayList<ElevatorGroup>(input);
        Collections.sort(ordered, new Comparator<ElevatorGroup>() {
            public int compare(ElevatorGroup a, ElevatorGroup b) { return a.getId().compareTo(b.getId()); }
        });
        double start = ordered.get(0).getMembers().get(0).getSettings().getStartSeconds();
        Map<String, ElevatorGroup> byId = new LinkedHashMap<String, ElevatorGroup>();
        Map<Elevator, ElevatorGroup> byCar = new LinkedHashMap<Elevator, ElevatorGroup>();
        for (ElevatorGroup group : ordered) {
            if (byId.containsKey(group.getId()) || group.getMembers().get(0).getSettings().getStartSeconds() != start) {
                throw new IllegalArgumentException("그룹 ID는 중복될 수 없고 모든 그룹의 시작 시각은 같아야 합니다.");
            }
            byId.put(group.getId(), group);
            for (ElevatorGroup.Member member : group.getMembers()) {
                if (byCar.put(member.getElevator(), group) != null) {
                    throw new IllegalArgumentException("같은 호기를 여러 그룹에 등록할 수 없습니다.");
                }
            }
        }
        this.campus = campus; groups = Collections.unmodifiableMap(byId);
        owners = Collections.unmodifiableMap(byCar); startSeconds = start; this.source = source.trim();
    }
    Campus getCampus() { return campus; }
    public Map<String, ElevatorGroup> getGroups() { return groups; }
    public double getStartSeconds() { return startSeconds; }
    public String getSource() { return source; }
    public ElevatorGroup getGroupFor(Elevator elevator) {
        ElevatorGroup group = owners.get(elevator);
        if (group == null) throw new IllegalArgumentException("네트워크에 등록되지 않은 호기입니다.");
        return group;
    }
}
