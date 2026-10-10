package campusflow.test;

import campusflow.io.Json;
import campusflow.model.Building;
import campusflow.model.Campus;
import campusflow.model.Floor;
import campusflow.model.Link;
import campusflow.model.LinkType;
import campusflow.model.PlaceKind;

public class ModelSafetyTest implements TestSuite {
    public String getName() { return "Model registration / JSON / assertion counts"; }

    public void run(Assertions check) {
        Campus campus = new Campus();
        Building original = building("B", "Original");
        campus.addBuilding(original);
        rejects(check, new Runnable() { public void run() { campus.addBuilding(building("B", "Other")); } });
        rejects(check, new Runnable() { public void run() { campus.addBuilding(building("C", "Original")); } });
        check.truth("duplicate ID preserves original", campus.getBuilding("B") == original);
        check.truth("duplicate name preserves original", campus.getBuilding("Original") == original);
        check.same("no partial building insertion", 1, campus.getBuildings().size());
        Floor floor = new Floor("F", original, "2", 100, 1);
        campus.addFloor(floor);
        rejects(check, new Runnable() { public void run() { campus.addFloor(new Floor("F", original, "3", 100, 1)); } });
        rejects(check, new Runnable() { public void run() { campus.addFloor(new Floor("X", building("B", "Original"), "1", 0, 0)); } });
        check.truth("duplicate floor preserves original", campus.getFloor("F") == floor);
        check.same("no partial floor insertion", 1, campus.getFloors().size());
        Floor basement = new Floor("G", original, "B1", 0, 0);
        campus.addFloor(basement);
        check.truth("floors sorted on insertion", original.getFloors().get(0) == basement);
        check.same("basement level", -1, basement.getLevel());
        for (String label : new String[] {"", "B", "0", "B0", "lobby", "999999999999", null}) {
            rejects(check, new Runnable() { public void run() { new Floor("bad", original, label, 0, 0); } });
        }
        rejects(check, new Runnable() { public void run() {
            campus.addLink(new Link(LinkType.STAIR, floor,
                    new Floor("G", original, "B1", 0, 0), 20, 40));
        } });
        check.same("no partial link insertion", 0, campus.getLinks().size());
        Link link = new Link(LinkType.STAIR, floor, basement, 20, 40);
        campus.addLink(link);
        rejects(check, new Runnable() { public void run() { campus.addLink(link); } });
        check.same("no duplicate adjacency", 1, campus.getAdjacentLinks(floor).size());
        campus.addLink(new Link(LinkType.STAIR, floor, basement, 20, 40));
        check.same("separate parallel links retain identity", 2, campus.getLinks().size());

        check.same("JSON quote", "\"a\\\"b\"", Json.quote("a\"b"));
        check.same("JSON backslash", "\"a\\\\b\"", Json.quote("a\\b"));
        check.same("JSON controls", "\"\\u0000\\u0009\\u000a\\u000d\"", Json.quote("\0\t\n\r"));
        check.same("JSON surrogate pair", "\"\\ud83d\\ude00\"", Json.quote("\ud83d\ude00"));
        check.same("JSON empty", "\"\"", Json.quote(""));

        Assertions probe = new Assertions();
        probe.same("string failure", "a", "b");
        probe.same("int failure", 1, 2);
        probe.near("number failure", 1, 2, 0);
        probe.truth("boolean failure", false);
        probe.fail("direct failure");
        probe.counted();
        probe.recordFailure("summary only");
        check.same("each assertion counted once", 6, probe.getTotal());
        check.same("all diagnostics retained", 6, probe.getFailures().size());
    }

    private Building building(String id, String name) {
        return new Building(id, name, PlaceKind.LECTURE, 0, 0);
    }

    private void rejects(Assertions check, Runnable action) {
        try {
            action.run();
            check.fail("invalid model accepted");
        } catch (IllegalArgumentException expected) {
            check.truth("useful validation message", expected.getMessage() != null);
        }
    }
}
