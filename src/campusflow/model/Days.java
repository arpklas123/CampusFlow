package campusflow.model;

import java.util.Collections;
import java.util.List;

/**
 * 요일 표기와 순서.
 *
 * 데이터가 "월"~"토" 한 글자 표기를 쓰므로 문자열을 그대로 다룬다.
 */
public final class Days {
    public static final String MONDAY = "월";
    public static final String SATURDAY = "토";

    private static final List<String> ORDER =
            Collections.unmodifiableList(java.util.Arrays.asList("월", "화", "수", "목", "금", "토"));

    private Days() {
    }

    public static List<String> all() {
        return ORDER;
    }

    /** 정렬용 순번. 알 수 없는 요일은 맨 뒤로 보낸다. */
    public static int order(String day) {
        int index = ORDER.indexOf(day);
        return index < 0 ? ORDER.size() : index;
    }

    public static String next(String day) {
        int index = ORDER.indexOf(day);
        if (index < 0) return MONDAY;
        return ORDER.get((index + 1) % ORDER.size());
    }

    public static String previous(String day) {
        int index = ORDER.indexOf(day);
        if (index < 0) return MONDAY;
        return ORDER.get((index - 1 + ORDER.size()) % ORDER.size());
    }
}
