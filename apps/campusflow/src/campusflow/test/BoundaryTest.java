package campusflow.test;

import campusflow.model.Building;
import campusflow.model.Campus;
import campusflow.model.Floor;
import campusflow.model.Link;
import campusflow.model.LinkType;
import campusflow.model.PlaceKind;
import campusflow.model.Schedule;
import campusflow.model.Student;
import campusflow.simulation.Occupancy;
import campusflow.simulation.SimulationEngine;
import campusflow.simulation.SimulationSnapshot;
import campusflow.simulation.Transit;

import java.util.Arrays;
import java.util.Collections;

public class BoundaryTest implements TestSuite {
    public String getName() { return "Simulation / Transit / Occupancy boundaries"; }

    public void run(Assertions check) {
        Campus campus = new Campus();
        Building building = new Building("B", "Hall", PlaceKind.LECTURE, 0, 0);
        campus.addBuilding(building);
        Floor a = new Floor("A", building, "1", 100, 1);
        Floor b = new Floor("B", building, "2", 100, 1);
        Floor c = new Floor("C", building, "3", 100, 1);
        campus.addFloor(a);
        campus.addFloor(b);
        campus.addFloor(c);
        Link ab = new Link(LinkType.STAIR, a, b, 60, 40);
        Link bc = new Link(LinkType.STAIR, b, c, 120, 40);
        campus.addLink(ab);
        campus.addLink(bc);

        Transit transit = new Transit(a, Arrays.asList(ab, bc), 100, 1);
        check.truth("before departure", transit.getLinkAt(99.999) == null);
        check.truth("at departure", transit.getLinkAt(100) == ab);
        check.truth("before link boundary", transit.getLinkAt(100.999) == ab);
        check.truth("at link boundary", transit.getLinkAt(101) == bc);
        check.truth("before arrival", transit.getLinkAt(102.999) == bc);
        check.truth("at arrival", transit.getLinkAt(103) == null);
        check.truth("after arrival", transit.getLinkAt(104) == null);
        check.truth("single link", new Transit(a, Collections.singletonList(ab), 100, 1)
                .getLinkAt(100) == ab);
        check.truth("empty route", new Transit(a, Collections.<Link>emptyList(), 100, 1)
                .getLinkAt(100) == null);
        Link zero = new Link(LinkType.STAIR, a, b, 0, 40);
        check.truth("zero duration", new Transit(a, Collections.singletonList(zero), 100, 1)
                .getLinkAt(100) == null);
        check.truth("zero length first link", new Transit(a, Arrays.asList(zero, bc), 100, 1)
                .getLinkAt(100) == bc);

        Occupancy occupancy = new Occupancy();
        check.same("empty floor", 0, occupancy.getFloorCount(a));
        check.same("empty link", 0, occupancy.getLinkCount(ab));
        occupancy.addToFloor(a, 2);
        occupancy.addToFloor(a, 3);
        occupancy.addToFloor(b, 7);
        occupancy.addToLink(ab, 4);
        occupancy.addToLink(ab, 2);
        occupancy.addToLink(bc, 1);
        check.same("floor accumulation", 5, occupancy.getFloorCount(a));
        check.same("building sum", 12, occupancy.getBuildingCount(building));
        check.same("floor sum", 12, occupancy.getTotalOnFloors());
        check.same("link accumulation", 6, occupancy.getLinkCount(ab));
        check.same("link sum", 7, occupancy.getTotalOnLinks());
        check.same("snapshot isolation", 0, new Occupancy().getFloorCount(a));

        // Empty ID has offset zero: a one-minute walk starts at 09:50 exactly.
        Student student = new Student("", "Test", "Test", 1, a, 1);
        student.getTimeTable().add(new Schedule("월", 600, 650, b, "201", "First"));
        student.getTimeTable().add(new Schedule("월", 660, 710, c, "301", "Second"));
        student.getTimeTable().add(new Schedule("월", 780, 830, c, "301", "Third"));
        student.getTimeTable().sort();
        SimulationEngine engine = new SimulationEngine(campus, Collections.singletonList(student));
        state(check, engine, 589, 0, 0, 0, a, 0);
        state(check, engine, 590, 0, 1, 0, a, 0);
        state(check, engine, 591, 0, 0, 1, b, 1);
        state(check, engine, 599, 0, 0, 1, b, 1);
        state(check, engine, 600, 1, 0, 0, b, 1);
        state(check, engine, 649, 1, 0, 0, b, 1);
        state(check, engine, 650, 0, 1, 0, b, 0);
        state(check, engine, 652, 0, 0, 1, c, 1);
        state(check, engine, 660, 1, 0, 0, c, 1);
        state(check, engine, 710, 0, 0, 1, c, 1);
        state(check, engine, 715, 0, 0, 1, c, 1);
        state(check, engine, 716, 0, 0, 0, c, 0);
        state(check, engine, 769, 0, 0, 0, c, 0);
        state(check, engine, 770, 0, 0, 1, c, 1);
        state(check, engine, 780, 1, 0, 0, c, 1);
        state(check, engine, 830, 0, 0, 0, c, 0);

        Student delayed = new Student("d", "Delayed", "Test", 1, a, 1);
        delayed.getTimeTable().add(new Schedule("월", 600, 650, b, "201", "First"));
        delayed.getTimeTable().add(new Schedule("월", 660, 710, c, "301", "Second"));
        delayed.getTimeTable().sort();
        SimulationEngine delayedEngine = new SimulationEngine(campus, Collections.singletonList(delayed));
        state(check, delayedEngine, 650, 0, 0, 1, b, 1);
        state(check, delayedEngine, 651, 0, 1, 0, b, 0);
        check.same("no classes on another day", 0,
                delayedEngine.snapshotAt("화", 600).getOccupancy().getTotalOnFloors());
    }

    private void state(Assertions check, SimulationEngine engine, int minute,
                       int inClass, int moving, int waiting, Floor floor, int count) {
        SimulationSnapshot snapshot = engine.snapshotAt("월", minute);
        check.same(minute + " class", inClass, snapshot.getInClassCount());
        check.same(minute + " moving", moving, snapshot.getMovingCount());
        check.same(minute + " waiting", waiting, snapshot.getWaitingCount());
        check.same(minute + " floor", count, snapshot.getOccupancy().getFloorCount(floor));
        check.same(minute + " accounted", inClass + moving + waiting,
                snapshot.getOccupancy().getTotalOnFloors() + snapshot.getOccupancy().getTotalOnLinks());
    }
}
