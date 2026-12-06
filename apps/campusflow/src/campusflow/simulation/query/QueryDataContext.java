package campusflow.simulation.query;

import campusflow.model.Campus;
import campusflow.model.Link;
import campusflow.model.LinkType;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** 조회 엔진의 기본 입력과 프로젝트 설정 출처를 함께 기록한다. */
public final class QueryDataContext {
    public enum Kind { TEST_FIXTURE, LOCAL_CSV, PROJECT_DATA, MYSQL_SNAPSHOT }

    private final Kind kind;
    private final String dbDatasetId;
    private final String settingsId;
    private final Map<Link, String> linkIds;

    private QueryDataContext(Kind kind, String dbDatasetId, String settingsId, Map<Link, String> linkIds) {
        this.kind = kind;
        this.dbDatasetId = dbDatasetId;
        this.settingsId = settingsId;
        this.linkIds = Collections.unmodifiableMap(new HashMap<Link, String>(linkIds));
    }

    /** 합성 테스트 엔진의 결과를 실제 DB 결과와 구분한다. */
    public static QueryDataContext testFixture() {
        return new QueryDataContext(Kind.TEST_FIXTURE, "", "", Collections.<Link, String>emptyMap());
    }

    /** 로컬 CSV 검증용 표지다. 이 표지만으로 실제 파일 로딩이나 DB 일치를 증명하지 않는다. */
    public static QueryDataContext localCsv() {
        return new QueryDataContext(Kind.LOCAL_CSV, "", "", Collections.<Link, String>emptyMap());
    }

    /** 선언된 데이터 버전과 간선 ID 대응을 확인한다. 실제 DB 로딩 증명은 별도다. */
    public static QueryDataContext projectData(Campus campus, String dbDatasetId, String settingsId,
                                               Map<Link, String> linkIds) {
        return databaseData(Kind.PROJECT_DATA, campus, dbDatasetId, settingsId, linkIds);
    }

    /** 읽기 전용 로더가 읽은 실제 테이블 스냅샷과 프로젝트 설정의 식별자. */
    public static QueryDataContext mysqlSnapshot(Campus campus, String dbDatasetId, String settingsId,
                                                 Map<Link, String> linkIds) {
        return databaseData(Kind.MYSQL_SNAPSHOT, campus, dbDatasetId, settingsId, linkIds);
    }

    private static QueryDataContext databaseData(Kind kind, Campus campus, String dbDatasetId, String settingsId,
                                                  Map<Link, String> linkIds) {
        if (campus == null || blank(dbDatasetId) || blank(settingsId) || linkIds == null) {
            throw new IllegalArgumentException("DB 입력·프로젝트 설정의 출처가 필요합니다.");
        }
        Set<String> ids = new HashSet<String>();
        for (Link link : campus.getLinks()) {
            if (link.getType() == LinkType.ELEVATOR) continue;
            String id = linkIds.get(link);
            if (blank(id) || !ids.add(id)) {
                throw new IllegalArgumentException("DB 간선 ID 대응이 없거나 중복됩니다.");
            }
        }
        if (linkIds.size() != ids.size()) {
            throw new IllegalArgumentException("등록되지 않은 간선 ID 대응이 있습니다.");
        }
        return new QueryDataContext(kind, dbDatasetId, settingsId, linkIds);
    }

    private static boolean blank(String value) { return value == null || value.trim().isEmpty(); }

    public Kind getKind() { return kind; }
    boolean supportsQueries() {
        return kind == Kind.TEST_FIXTURE || kind == Kind.LOCAL_CSV || kind == Kind.MYSQL_SNAPSHOT;
    }
    public String getDbDatasetId() { return dbDatasetId; }
    public String getSettingsId() { return settingsId; }
    public String getLinkId(Link link) { return linkIds.get(link); }
}
