package campusflow.simulation.elevator;

import campusflow.model.Campus;
import campusflow.model.Elevator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** 동일 정차층의 공동 승강장으로 명시한 가상 그룹. 건물 이름만으로 그룹을 추정하지 않는다. */
public final class ElevatorGroup {
    public static final class Member {
        private final Elevator elevator;
        private final ElevatorRunSettings settings;
        public Member(Elevator elevator, ElevatorRunSettings settings) {
            if (elevator == null || settings == null || !elevator.getStops().contains(settings.getInitialFloor())) {
                throw new IllegalArgumentException("호기와 해당 호기의 초기 정차층·실행 설정이 필요합니다.");
            }
            this.elevator = elevator; this.settings = settings;
            settings.boardingCapacityFor(elevator);
        }
        public Elevator getElevator() { return elevator; }
        public ElevatorRunSettings getSettings() { return settings; }
    }

    private final Campus campus;
    private final String id, source;
    private final List<Member> members;

    public ElevatorGroup(Campus campus, String id, List<Member> members, String source) {
        if (campus == null || id == null || id.trim().isEmpty() || members == null || members.isEmpty()
                || source == null || source.trim().isEmpty()) {
            throw new IllegalArgumentException("캠퍼스·그룹 식별자·호기 목록·공동 승강장 가정 근거를 명시하세요.");
        }
        List<Member> copy = new ArrayList<Member>();
        Set<String> ids = new HashSet<String>();
        for (Member member : members) {
            if (member == null || !campus.getElevators().contains(member.getElevator())
                    || !ids.add(member.getElevator().getId())) {
                throw new IllegalArgumentException("그룹은 중복 없는 등록 호기 객체를 사용해야 합니다.");
            }
            if (!copy.isEmpty()) {
                Member first = copy.get(0);
                if (first.getSettings().getStartSeconds() != member.getSettings().getStartSeconds()
                        || first.getElevator().getStops().size() != member.getElevator().getStops().size()
                        || !first.getElevator().getStops().containsAll(member.getElevator().getStops())) {
                    throw new IllegalArgumentException("그룹 호기는 같은 시작 시각과 동일한 등록 정차층 집합이어야 합니다.");
                }
            }
            copy.add(member);
        }
        Collections.sort(copy, new Comparator<Member>() {
            public int compare(Member a, Member b) { return a.getElevator().getId().compareTo(b.getElevator().getId()); }
        });
        this.campus = campus; this.id = id.trim(); this.source = source.trim();
        this.members = Collections.unmodifiableList(copy);
    }
    Campus getCampus() { return campus; }
    public String getId() { return id; }
    public String getSource() { return source; }
    public List<Member> getMembers() { return members; }
}
