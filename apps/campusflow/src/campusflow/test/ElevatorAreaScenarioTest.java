package campusflow.test;

import campusflow.io.DataLoader;
import campusflow.io.ElevatorAreaLoader;
import campusflow.io.ElevatorLoader;
import campusflow.model.*;
import campusflow.simulation.elevator.*;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;

public final class ElevatorAreaScenarioTest implements TestSuite {
    public String getName() { return "호기별 면적 CSV 대응·오류·실제 운행 연결"; }

    public void run(Assertions check) throws Exception {
        Fixture f = new Fixture();
        String a = "A,0.6,0.2,1,\"A 면적, 합성 가정\"\n";
        String b = "B,0.2,0.2,1,B 합성 가정\n";
        Map<Elevator, ElevatorAreaProfile> profiles = load(f.campus, "\uFEFF# 주석\n\n" + ElevatorAreaLoader.HEADER + "\n" + b + a);
        check.near("행 순서와 무관한 A 면적", .6, profiles.get(f.a).getUsableAreaSquareMeters(), 0);
        check.near("행 순서와 무관한 B 면적", .2, profiles.get(f.b).getUsableAreaSquareMeters(), 0);
        check.same("CSV 인용 쉼표 근거 보존", "A 면적, 합성 가정", profiles.get(f.a).getSource());
        check.truth("동일 ID의 별도 객체로 프로필을 가져오지 않음", profiles.get(new Fixture().a) == null);
        boolean immutable = false;
        try { profiles.clear(); } catch (UnsupportedOperationException expected) { immutable = true; }
        check.truth("프로필 맵 불변", immutable);
        invalid(check, f, "잘못된헤더\n" + a + b, 1);
        invalid(check, f, ElevatorAreaLoader.HEADER + "\n" + a + a + b, 3);
        invalid(check, f, ElevatorAreaLoader.HEADER + "\n" + a, 2);
        invalid(check, f, ElevatorAreaLoader.HEADER + "\n" + a + b.replace("B,", "미등록,"), 3);
        invalid(check, f, ElevatorAreaLoader.HEADER + "\n", 1);
        invalid(check, f, "# 빈 파일\n", 1);
        for (String bad : new String[] {
                "A,0,0.2,1,면적0", "A,NaN,0.2,1,NaN", "A,Infinity,0.2,1,무한",
                "A,0.6,0,1,1인0", "A,0.6,0.2,0,비율0", "A,0.6,0.2,1.01,100초과",
                "A,0.1,0.2,1,0명", "A,0.6,0.2,1,", "A,0.6,0.2,1", "A,0.6,0.2,1,근거,초과열"}) {
            invalid(check, f, ElevatorAreaLoader.HEADER + "\n" + bad + "\n" + b, 2);
        }
        boolean nullRejected = false;
        try { ElevatorAreaLimit.fromProfile(null); } catch (IllegalArgumentException expected) { nullRejected = true; }
        check.truth("변환 중 누락 프로필 거부", nullRejected);
        runCars(check, f, profiles);
        schoolData(check);
    }

    private void runCars(Assertions check, Fixture f, Map<Elevator, ElevatorAreaProfile> profiles) {
        List<ElevatorGroup.Member> members = new ArrayList<ElevatorGroup.Member>();
        List<ElevatorRequest> requests = new ArrayList<ElevatorRequest>();
        for (int i = 0; i < 4; i++) requests.add(new ElevatorRequest("P" + i, 0, f.one, f.two));
        for (Elevator car : Arrays.asList(f.a, f.b)) {
            ElevatorRunSettings settings = new ElevatorRunSettings(f.one, 0, 1, 1, 1, 1, "합성 서비스",
                    ElevatorAreaLimit.fromProfile(profiles.get(car)));
            members.add(new ElevatorGroup.Member(car, settings));
            SingleCarSimulation sim = new SingleCarSimulation(f.campus, car, settings, new ElevatorDemand(f.campus, requests));
            int capacity = car == f.a ? 3 : 1;
            check.same("각 호기의 면적 한도", capacity, sim.getBoardingCapacity());
            check.same("기존 등록 정원은 유지", 5, car.getCapacity());
            check.truth("공간 초과 승객은 후속 운행 대기", sim.getRide("P3").getDeniedBoardings() > 0);
            for (double time = 0; time <= 100; time += .5) {
                ElevatorCarSnapshot snapshot = sim.snapshotAtSeconds(time);
                check.truth("다른 호기의 면적과 합치지 않고 각 상한 유지", snapshot.getOnboardCount() <= capacity);
                check.same("각 스냅샷 한도 보존", capacity, snapshot.getBoardingCapacity());
            }
        }
        GroupElevatorSimulation group = new GroupElevatorSimulation(
                new ElevatorGroup(f.campus, "두대", members, "합성 동일 층 그룹"), new ElevatorDemand(f.campus, requests));
        List<GroupElevatorSimulation.Candidate> candidates = group.getAssignment("P3").getCandidates();
        check.same("그룹 배차 A 분모는 호기별3", 3, candidates.get(0).getBoardingCapacity());
        check.same("그룹 배차 B 분모는 호기별1", 1, candidates.get(1).getBoardingCapacity());
    }

    private void schoolData(Assertions check) throws Exception {
        Campus campus = new DataLoader().load(new File(DataLoader.DEFAULT_DIRECTORY)).getCampus();
        new ElevatorLoader().load(new File(ElevatorLoader.DEFAULT_FILE), campus);
        int links = campus.getLinks().size();
        Map<Elevator, ElevatorAreaProfile> profiles = new ElevatorAreaLoader().load(new File("data/elevator_area_scenario.csv"), campus);
        Map<String, Double> expected = new HashMap<String, Double>();
        expected.put("5038-697", 2.6312); expected.put("5038-696", 2.6312); expected.put("5038-374", 2.61);
        expected.put("5010-237", 2.4); expected.put("5010-239", 2.6864); expected.put("5011-144", 2.61);
        for (String id : Arrays.asList("5010-238", "5010-240", "5010-241", "5010-242", "5010-251", "5018-088", "5018-089")) {
            expected.put(id, 2.7);
        }
        check.same("활성 13대 각각 설정", 13, profiles.size());
        for (Elevator car : campus.getElevators()) {
            ElevatorAreaProfile profile = profiles.get(car);
            check.truth("활성 호기별 대응", expected.containsKey(car.getId()) && profile != null);
            check.near("재게시 치수의 파생 면적", expected.get(car.getId()), profile.getUsableAreaSquareMeters(), 0);
            check.near("명시한 1인 비교 면적", .21, profile.getPassengerAreaSquareMeters(), 0);
            check.near("사용자 선택 순간 상한80%", .8, profile.getMaxOccupancyRatio(), 0);
            boolean nine = car.getId().equals("5010-237") || car.getId().equals("5038-374") || car.getId().equals("5011-144");
            check.same("호기별 기대 한도", nine ? 9 : 10,
                    ElevatorAreaLimit.fromProfile(profile).capacityFor(car.getCapacity()));
            check.truth("호기 URL 근거", profile.getSource().contains("no=" + car.getId().replace("-", "")));
        }
        check.same("로딩은 그래프를 변경하지 않음", links, campus.getLinks().size());
    }

    private Map<Elevator, ElevatorAreaProfile> load(Campus campus, String content) throws Exception {
        File file = File.createTempFile("campusflow-area-", ".csv");
        try {
            Files.write(file.toPath(), content.getBytes(StandardCharsets.UTF_8));
            return new ElevatorAreaLoader().load(file, campus);
        } finally { Files.deleteIfExists(file.toPath()); }
    }

    private void invalid(Assertions check, Fixture f, String content, int line) throws Exception {
        boolean rejected = false;
        try { load(f.campus, content); }
        catch (IOException expected) {
            rejected = expected.getMessage().contains("campusflow-area-") && expected.getMessage().contains(line + "행:");
        }
        check.truth("잘못된 입력은 파일·행 진단으로 거부", rejected);
        check.same("실패해도 등록 호기 수 유지", 2, f.campus.getElevators().size());
        check.same("실패해도 등록 정원 유지", 5, f.a.getCapacity());
    }

    private static final class Fixture {
        final Campus campus = new Campus();
        final Building building = new Building("B", "면적관", PlaceKind.LECTURE, 0, 0);
        final Floor one = new Floor("1", building, "1", 10, 1), two = new Floor("2", building, "2", 10, 1);
        final Elevator a, b;
        Fixture() {
            campus.addBuilding(building); campus.addFloor(one); campus.addFloor(two);
            a = new Elevator("A", Arrays.asList(one, two), 5, 1, 4, 0, 0, "합성 정원");
            b = new Elevator("B", Arrays.asList(one, two), 5, 1, 4, 0, 0, "합성 정원");
            campus.addElevator(a); campus.addElevator(b);
        }
    }
}
