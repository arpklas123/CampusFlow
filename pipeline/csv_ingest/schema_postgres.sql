CREATE TABLE IF NOT EXISTS buildings (
    building_id text PRIMARY KEY,
    name text NOT NULL UNIQUE,
    kind text NOT NULL CHECK (kind IN ('LECTURE', 'DORM', 'FACILITY', 'FIELD', 'GATE', 'STOP', 'JUNCTION', 'ENTRANCE')),
    x integer NOT NULL,
    y integer NOT NULL
);

ALTER TABLE buildings DROP CONSTRAINT IF EXISTS buildings_kind_check;
ALTER TABLE buildings ADD CONSTRAINT buildings_kind_check
    CHECK (kind IN ('LECTURE', 'DORM', 'FACILITY', 'FIELD', 'GATE', 'STOP', 'JUNCTION', 'ENTRANCE'));

CREATE TABLE IF NOT EXISTS floors (
    floor_id text PRIMARY KEY,
    building_id text NOT NULL REFERENCES buildings(building_id),
    floor_label text NOT NULL,
    capacity integer NOT NULL CHECK (capacity >= 0),
    room_count integer NOT NULL CHECK (room_count >= 0),
    UNIQUE (building_id, floor_label)
);

CREATE TABLE IF NOT EXISTS rooms (
    floor_id text NOT NULL REFERENCES floors(floor_id),
    room text NOT NULL,
    capacity integer NOT NULL CHECK (capacity > 0),
    PRIMARY KEY (floor_id, room)
);

CREATE TABLE IF NOT EXISTS links (
    link_id integer PRIMARY KEY,
    link_type text NOT NULL CHECK (link_type IN ('STAIR', 'WALK')),
    from_floor_id text NOT NULL REFERENCES floors(floor_id),
    to_floor_id text NOT NULL REFERENCES floors(floor_id),
    distance_m double precision NOT NULL CHECK (distance_m > 0),
    capacity integer NOT NULL CHECK (capacity >= 0),
    CHECK (from_floor_id <> to_floor_id)
);

CREATE TABLE IF NOT EXISTS students (
    student_id text PRIMARY KEY,
    name text NOT NULL,
    major text NOT NULL,
    grade integer NOT NULL CHECK (grade >= 0),
    start_floor_id text NOT NULL REFERENCES floors(floor_id),
    speed_mps double precision NOT NULL CHECK (speed_mps > 0)
);

CREATE TABLE IF NOT EXISTS timetable (
    timetable_id integer PRIMARY KEY,
    student_id text NOT NULL REFERENCES students(student_id),
    day text NOT NULL CHECK (day IN ('월', '화', '수', '목', '금', '토', '일')),
    start_minute integer NOT NULL CHECK (start_minute >= 0 AND start_minute < 1440),
    end_minute integer NOT NULL CHECK (end_minute > 0 AND end_minute <= 1440),
    floor_id text NOT NULL,
    room text NOT NULL,
    subject text NOT NULL,
    CHECK (start_minute < end_minute),
    UNIQUE (student_id, day, start_minute),
    FOREIGN KEY (floor_id, room) REFERENCES rooms(floor_id, room)
);

CREATE INDEX IF NOT EXISTS idx_floors_building ON floors(building_id);
CREATE INDEX IF NOT EXISTS idx_links_from ON links(from_floor_id);
CREATE INDEX IF NOT EXISTS idx_links_to ON links(to_floor_id);
CREATE INDEX IF NOT EXISTS idx_students_start ON students(start_floor_id);
CREATE INDEX IF NOT EXISTS idx_timetable_room ON timetable(floor_id, room);
