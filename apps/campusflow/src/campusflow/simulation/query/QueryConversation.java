package campusflow.simulation.query;

import campusflow.model.LinkType;
import campusflow.model.Schedule;
import campusflow.simulation.query.QueryFlow.ChatAnswer;
import campusflow.simulation.query.QueryQuestion.ContextFields;

import java.io.IOException;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 채팅 세션의 마지막 검증 조회와 확인을 기다리는 시각 조건. 원문 대화는 저장하지 않는다. */
public final class QueryConversation {
    private static final Pattern FOLLOW_UP = Pattern.compile("^(?:그럼|그러면|그렇다면)[\\s,]+(.+)$");
    private static final Pattern SCREEN_REFERENCE = Pattern.compile(
            "^(?:여기|이곳|이\\s*구간)(?:은|는|의|에)?\\s*((?:진입\\s*)?대기|이동\\s*인원|인원|혼잡도|점유율)"
                    + "(?:(?:\\s|은|는|을|를|요|인원|몇\\s*명|있어|있나요|알려줘|어때|\\?|\\.)*)$");

    private final ValidatedQuery previous;
    private final QueryCondition waitingForTime;

    public QueryConversation() {
        this(null, null);
    }

    private QueryConversation(ValidatedQuery previous, QueryCondition waitingForTime) {
        this.previous = previous;
        this.waitingForTime = waitingForTime;
    }

    public interface Interpreter {
        String interpret(String prompt) throws IOException, InterruptedException;
    }

    public record Turn(ChatAnswer answer, QueryConversation conversation) {}

    /** 현재 턴 완료 후 반영할 상태를 함께 반환한다. 취소된 턴은 버릴 수 있다. */
    public Turn answer(String question, QueryScreenContext screen, QueryPrompt prompt, QueryFlow flow,
                       Interpreter interpreter) throws IOException, InterruptedException {
        prompt.validateInput(question);
        String text = QueryQuestion.normalizeInput(question).strip();
        Matcher here = SCREEN_REFERENCE.matcher(text);
        if (here.matches()) return selected(here.group(1), screen, flow);

        Matcher followUp = FOLLOW_UP.matcher(text);
        if (followUp.matches()) return followUp(followUp.group(1), prompt, screen, flow);

        if (waitingForTime != null) {
            ContextFields reply = QueryQuestion.timeReply(text);
            if (reply != null) return completeTime(reply, screen, flow);
        }

        try {
            QueryPrompt.Prepared prepared = prompt.prepareChecked(question);
            if (prepared.hasFloorRange()) {
                return new Turn(flow.answerFloorRange(prepared), new QueryConversation());
            }
            if (prepared.hasShortSnapshot()) {
                ChatAnswer answer = flow.answerShortSnapshot(prepared, screen);
                return new Turn(answer, new QueryConversation(answer.getFirstQuery(), null));
            }
            ChatAnswer answer = flow.answerForChat(interpreter.interpret(prepared.getText()), screen, prepared);
            return remember(answer);
        } catch (QueryQuestion.MissingTime missing) {
            return new Turn(new ChatAnswer(missing.getMessage(), ""),
                    new QueryConversation(previous, missing.draft));
        }
    }

    private Turn selected(String requested, QueryScreenContext screen, QueryFlow flow) {
        boolean needsWalk = requested.contains("대기") || requested.contains("이동");
        boolean selectedWalk = screen != null && screen.getSelectedLink() != null
                && screen.getSelectedLink().getType() == LinkType.WALK;
        if (needsWalk && !selectedWalk) return notice("지도에서 조회할 보행로를 선택해 주세요.");
        if (screen == null || screen.getSelectedBuilding() == null && screen.getSelectedFloor() == null && !selectedWalk) {
            return notice("지도에서 건물이나 보행로를 선택해 주세요.");
        }
        QueryCondition.Metric metric = requested.contains("인원") || needsWalk
                ? QueryCondition.Metric.COUNT : QueryCondition.Metric.OCCUPANCY_RATIO;
        QueryCondition condition = new QueryCondition(QueryCondition.Type.CURRENT_SUMMARY, null, -1, true,
                null, -1, false, null, List.of(QueryCondition.Target.FLOOR), metric);
        return execute(condition, screen, flow, "전송 당시 화면 기준");
    }

    private Turn followUp(String fragment, QueryPrompt prompt, QueryScreenContext screen, QueryFlow flow) {
        if (previous == null) return notice("이어받을 단일 시점 조회가 없습니다. 장소와 조회할 내용을 함께 적어 주세요.");
        ContextFields fields = QueryQuestion.followUpFields(fragment, prompt.placesByLength());
        if (fields == null || fields.place() == null && fields.floor() == null && fields.day() == null
                && fields.minute() < 0 && !fields.screen()) {
            return notice("바꿀 건물, 층 또는 요일·시각을 적어 주세요.");
        }
        if (fields.screen() && (fields.day() != null || fields.minute() >= 0)) {
            return notice("화면 시점과 직접 지정한 시각 중 하나를 선택해 주세요.");
        }

        String place = fields.place() == null ? previous.getBuilding().getId() : fields.place();
        String floor = fields.floor();
        if (floor == null && previous.getSelectedFloor() != null) {
            floor = previous.getSelectedFloor().getDisplayLabel();
        }
        QueryCondition.Type type = floor == null ? previous.getType() : QueryCondition.Type.FLOOR_SNAPSHOT;
        List<QueryCondition.Target> targets = floor == null ? previous.getTargets() : List.of(QueryCondition.Target.FLOOR);
        String day = fields.day() == null ? previous.getDay() : fields.day();
        int minute = fields.minute() < 0 ? previous.getTimeMinutes() : fields.minute();
        QueryCondition condition = new QueryCondition(type, day, minute, fields.screen(), null, -1, false,
                place, targets, previous.getMetric(), floor);
        return execute(condition, screen, flow, "이전 조회에서 조건 이어받음");
    }

    private Turn completeTime(ContextFields reply, QueryScreenContext screen, QueryFlow flow) {
        String day = waitingForTime.getDay();
        int minute = waitingForTime.getTimeMinutes();
        if (day == null && reply.day() != null) day = reply.day();
        else if (minute < 0 && reply.minute() >= 0) minute = reply.minute();
        else return notice(day == null ? "조회할 요일을 알려주세요." : "조회할 시각을 알려주세요.");

        QueryCondition condition = new QueryCondition(waitingForTime.getType(), day, minute, false,
                null, -1, false, waitingForTime.getPlaceText(), waitingForTime.getTargets(),
                waitingForTime.getMetric(), waitingForTime.getFloorText());
        return execute(condition, screen, flow, "확인한 조건 적용");
    }

    private Turn execute(QueryCondition condition, QueryScreenContext screen, QueryFlow flow, String context) {
        try {
            ChatAnswer answer = flow.answerContext(condition, screen);
            ValidatedQuery applied = answer.getFirstQuery();
            String target = applied.getPlaceDisplayName();
            if (applied.getSelectedFloor() != null) target += " " + applied.getSelectedFloor().getDisplayLabel();
            String metric = applied.getTargets().contains(QueryCondition.Target.WALK) ? "보행로 이동·진입 대기"
                    : applied.getMetric() == QueryCondition.Metric.COUNT ? "인원" : "점유율";
            return remember(answer.withContext(context + " · " + target + " · " + applied.getDay() + "요일 "
                    + Schedule.formatTime(applied.getTimeMinutes()) + " · " + metric));
        } catch (IllegalArgumentException | IllegalStateException rejected) {
            return notice("조회 조건을 확인해 주세요. " + rejected.getMessage());
        }
    }

    private Turn remember(ChatAnswer answer) {
        ValidatedQuery query = answer.getFirstQuery();
        if (query == null) return new Turn(answer, new QueryConversation(previous, null));
        boolean eligible = answer.getSecondQuery() == null && query.getType() != QueryCondition.Type.CURRENT_SUMMARY;
        return new Turn(answer, new QueryConversation(eligible ? query : null, null));
    }

    private Turn notice(String message) {
        return new Turn(new ChatAnswer(message, ""), this);
    }
}
