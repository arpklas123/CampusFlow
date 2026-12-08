package campusflow.simulation.query;

import java.io.IOException;
import java.util.Map;

/** LLM 의미 해석·참조 확정·실행을 연결하고 확정/확인 상태를 불변으로 보관한다. */
public final class SemanticConversation {
    private final SemanticQueryAdapter.Resolved previous;
    private final String pending;
    private final String clarification;
    private final QueryScreenContext pendingScreen;
    private final String rejected;
    private final String revision;
    private final String failed;
    private final java.util.List<String> recent;

    public SemanticConversation() { this(null, "", "", null, ""); }
    private SemanticConversation(SemanticQueryAdapter.Resolved previous, String pending, String clarification, QueryScreenContext screen, String rejected) {
        this(previous,pending,clarification,screen,rejected,"");
    }
    private SemanticConversation(SemanticQueryAdapter.Resolved previous,String pending,String clarification,QueryScreenContext screen,String rejected,String revision) {
        this(previous,pending,clarification,screen,rejected,revision,"");
    }
    private SemanticConversation(SemanticQueryAdapter.Resolved previous,String pending,String clarification,QueryScreenContext screen,String rejected,String revision,String failed) {
        this(previous,pending,clarification,screen,rejected,revision,failed,java.util.List.of());
    }
    private SemanticConversation(SemanticQueryAdapter.Resolved previous,String pending,String clarification,QueryScreenContext screen,String rejected,String revision,String failed,java.util.List<String> recent) {
        this.recent=java.util.List.copyOf(recent);
        this.failed=failed;
        this.previous=previous;this.pending=pending;this.clarification=clarification;this.pendingScreen=screen;this.rejected=rejected;this.revision=revision;
    }
    public record Turn(QueryFlow.ChatAnswer answer, SemanticConversation conversation) { }

    public Turn answer(String question, QueryScreenContext screen, QueryPrompt input, QueryFlow flow,
                       QueryConversation.Interpreter interpreter) throws IOException, InterruptedException {
        input.validateSemanticInput(question);
        String prompt = SemanticPrompt.build(question, screen, input, previous, pending, clarification, pendingScreen, rejected, failed, recent);
        Turn turn=interpret(interpreter.interpret(prompt), question, screen, input, flow, interpreter, prompt, false);
        java.util.List<String> next=new java.util.ArrayList<String>(recent);
        String entry="{\"question\":"+campusflow.io.Json.quote(question)+",\"screen\":{\"day\":"+campusflow.io.Json.quote(screen==null?"":screen.getDay())
                +",\"clock\":"+campusflow.io.Json.quote(screen==null?"":campusflow.model.Schedule.formatTime(screen.getTimeMinutes()))+"},\"executed\":"
                +(turn.conversation.previous!=null&&turn.conversation.previous!=previous)+"}";
        next.add(entry);
        int length=0;for(String item:next)length+=item.length();
        while(next.size()>6||length>1000){length-=next.remove(0).length();}
        // 결과는 새 대화 객체에만 보관한다. 원래 세션을 수정하지 않는다.
        SemanticConversation state=turn.conversation;
        SemanticConversation retained=new SemanticConversation(state.previous,state.pending,state.clarification,state.pendingScreen,state.rejected,state.revision,state.failed,next);
        return new Turn(turn.answer,retained);
    }

    private Turn interpret(String response, String question, QueryScreenContext screen, QueryPrompt input,
                           QueryFlow flow, QueryConversation.Interpreter interpreter, String prompt,
                           boolean repaired) throws IOException, InterruptedException {
        if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
        try {
            Map<String, Object> fields = new QueryJsonParser().readSemantic(response);
            String action = take(fields, "action");
            Object discarded=fields.remove("discarded");
            if("revise".equals(action)&&fields.get("changes") instanceof Map) {
                Map<?,?> changes=(Map<?,?>)fields.get("changes");
                if(changes.containsKey("discarded")) {
                    Object nested=changes.remove("discarded");
                    if(discarded!=null&&!discarded.equals(nested))
                        throw new IllegalArgumentException("최상위와 changes의 discarded가 다릅니다. 동일한 취소/인용 범위 하나로 확정하세요.");
                    discarded=nested;
                }
            }
            String effectiveQuestion=input.semanticQuestion(question,discarded);
            String effectivePending=input.semanticQuestion(pending,discarded,"pending");
            if ("clarify".equals(action)) {
                Object operation=fields.remove("operation"), missing=fields.remove("missing");
                String requested="";
                if("route_compare".equals(operation)) {
                    requested=take(fields,"answer");
                    RouteComparisonRequest.Answer.valueOf(requested.toUpperCase(java.util.Locale.ROOT));
                }
                if("route_compare".equals(operation)&&previous!=null&&previous.request().route()!=null&&pending.isEmpty()&&!fields.containsKey("basis"))
                    throw new IllegalArgumentException("기존 이동 조회가 있으면 확인의 basis=new|previous를 명시해야 합니다.");
                String basis=fields.containsKey("basis")?take(fields,"basis"):"new";
                if(!"new".equals(basis)&&!"previous".equals(basis))throw new IllegalArgumentException();
                Object changes=fields.remove("changes");
                Object continuation=fields.remove("continuation");
                if(continuation!=null && !(continuation instanceof Boolean))throw new IllegalArgumentException();
                Object advisory=fields.remove("message");
                if(advisory!=null&&(!(advisory instanceof String)||((String)advisory).length()>600))throw new IllegalArgumentException("clarify message 형식을 확인하세요.");
                requireEmpty(fields);
                if("previous".equals(basis)) {
                    if(!"route_compare".equals(operation))throw new IllegalArgumentException();
                    SemanticClarification.message(operation,missing);
                    Map<String,Object> update=new java.util.HashMap<String,Object>();
                    if(changes!=null) {
                        if(!(changes instanceof Map))throw new IllegalArgumentException();
                        for(Map.Entry<?,?> entry:((Map<?,?>)changes).entrySet()) {
                            if(!(entry.getKey() instanceof String))throw new IllegalArgumentException();
                            update.put((String)entry.getKey(),entry.getValue());
                        }
                    } else {
                        if(previous==null||previous.request().route()==null)throw new SemanticQueryAdapter.Unavailable("이어받을 이동 조회가 없습니다.");
                        update.put("at",Map.of("day",previous.request().route().day()));
                    }
                    if(update.containsKey("answer")&&!requested.equals(update.get("answer")))throw new IllegalArgumentException();
                    update.put("answer",requested);
                    new SemanticQueryAdapter(flow,screen,pendingScreen,previous,revision).revise(Map.of("changes",update));
                    throw new IllegalArgumentException("확인할 누락 조건이 없습니다.");
                }
                if(changes!=null)throw new IllegalArgumentException();
                return clarify(operation,missing,question,screen,Boolean.TRUE.equals(continuation),requested,"");
            }
            if ("unsupported".equals(action)) {
                String reason=fields.containsKey("reason")?take(fields,"reason"):"general";
                requireEmpty(fields);
                String message=unsupportedMessage(reason);
                String context="{\"question\":"+campusflow.io.Json.quote(question)+",\"reason\":"+campusflow.io.Json.quote(reason)
                        +",\"screen\":"+(screen==null?"null":"{\"day\":"+campusflow.io.Json.quote(screen.getDay())+",\"clock\":"
                        +campusflow.io.Json.quote(campusflow.model.Schedule.formatTime(screen.getTimeMinutes()))+"}")+"}";
                return new Turn(new QueryFlow.ChatAnswer(message,""),new SemanticConversation(previous,"","",null,context));
            }
            if ("explain".equals(action)) {
                String topic = take(fields, "topic"); requireEmpty(fields);
                return new Turn(new QueryFlow.ChatAnswer(explanation(topic), ""), this);
            }
            if (!"execute".equals(action) && !"revise".equals(action)) throw new IllegalArgumentException();
            SemanticQueryAdapter adapter = new SemanticQueryAdapter(flow, screen, pendingScreen, previous,revision);
            SemanticQueryAdapter.Resolved resolved = "revise".equals(action) ? adapter.revise(fields) : adapter.resolve(fields);
            if("revise".equals(action))effectiveQuestion=input.semanticRevisionQuestion(effectiveQuestion,previous,resolved,fields.get("changes"));
            if (resolved.request().view() == null) input.verifySemanticAnchors(effectiveQuestion, resolved.queries(), resolved.request().route()!=null?resolved.request().route().deadlineMinute():resolved.request().endMinute());
            else input.verifySemanticReadAnchors(effectiveQuestion, resolved.request().view());
            if(resolved.request().route()==null&&resolved.request().view()==null)input.verifySemanticFloor(effectiveQuestion,resolved.queries());
            if (resolved.usesPending() && !pending.isEmpty()) {
                if(resolved.request().view()==null) input.verifySemanticAnchors(effectivePending,resolved.queries(),resolved.request().route()!=null?resolved.request().route().deadlineMinute():resolved.request().endMinute());
                else input.verifySemanticReadAnchors(effectivePending,resolved.request().view());
            }
            QueryFlow.ChatAnswer answer = flow.answerSemantic(resolved.request(), resolved.screen());
            return new Turn(answer, new SemanticConversation(resolved.withAnswer(answer), "", "", null, ""));
        } catch (SemanticQueryAdapter.Missing missing) {
            return clarify(missing.operation,missing.slots,question,screen,!pending.isEmpty(),missing.answer,missing.draft);
        } catch (SemanticQueryAdapter.Unavailable unavailable) {
            // 지원하지 않는 값/없는 참조는 모델 형식 오류와 구분해 바로 안내한다.
            return failedNotice(unavailable.getMessage(), question);
        } catch (IllegalArgumentException invalid) {
            if (!repaired && response != null && response.length() <= 4000) {
                String repair = SemanticPrompt.repair(prompt, response, invalid);
                if (repair.length() <= 8000) return interpret(interpreter.interpret(repair), question, screen,
                        input, flow, interpreter, prompt, true);
            }
            return failedNotice("질문을 조회 조건으로 변환하지 못했어요. 질문을 조금 더 구체적으로 다시 알려주세요.", question);
        }
    }

    private Turn clarify(Object operation,Object missing,String question,QueryScreenContext screen,boolean continuation,String requested,String draft) {
        String message=SemanticClarification.message(operation,missing);
        String contract=SemanticClarification.contract(operation,missing,message);
        if(!requested.isEmpty())contract=contract.substring(0,contract.length()-1)+",\"answer\":"+campusflow.io.Json.quote(requested)+"}";
        boolean follows=continuation&&!pending.isEmpty();
        String next=follows?pending+"\n추가 답변: "+question:question;
        if(next.length()>1200)return notice("조회할 조건을 한 문장으로 다시 알려주세요.");
        String nextRevision=!draft.isEmpty()?draft:follows?revision:"";
        if(!nextRevision.isEmpty())contract=contract.substring(0,contract.length()-1)+",\"draft\":"+nextRevision+"}";
        SemanticQueryAdapter.Resolved retained=!nextRevision.isEmpty()||follows?previous:"route_compare".equals(operation)?null:previous;
        return new Turn(new QueryFlow.ChatAnswer(message,""),new SemanticConversation(retained,next,contract,follows?pendingScreen:screen,"",nextRevision));
    }

    private Turn failedNotice(String message, String question) {
        return new Turn(new QueryFlow.ChatAnswer(message, ""),
                new SemanticConversation(previous,pending,clarification,pendingScreen,rejected,revision,question));
    }
    private Turn notice(String message) { return new Turn(new QueryFlow.ChatAnswer(message, ""), this); }
    private static String take(Map<String, Object> fields, String name) {
        Object value = fields.remove(name);
        if (!(value instanceof String) || ((String) value).isBlank()) throw new IllegalArgumentException();
        return (String) value;
    }
    private static void requireEmpty(Map<String, Object> fields) {
        if (!fields.isEmpty()) throw new IllegalArgumentException();
    }

    private static String unsupportedMessage(String reason){
        if("sunday".equals(reason))return "일요일은 조회를 지원하지 않아요. 월요일부터 토요일 중 조회할 요일을 알려주세요.";
        if("calendar".equals(reason))return "달력 날짜별 자료는 제공하지 않습니다. 조회할 요일과 시각을 알려주세요.";
        String prefix=switch(reason){
            case "route_choice" -> "개인 체력·피로·선호를 반영한 수단 추천은 지원하지 않습니다. 같은 건물의 출발·도착 층과 출발 시각을 주시면 시간 기준으로 비교할 수 있습니다. ";
            case "eta" -> "환승이나 건물 간 경로의 예상 도착시간은 지원하지 않습니다. 같은 건물의 직통 승강기와 계단 시간 비교는 가능합니다. ";
            case "comparison_scope" -> "서로 다른 건물이나 환승을 포함한 이동 비교는 지원하지 않습니다. ";
            case "general" -> "";
            default -> throw new IllegalArgumentException();
        };
        return prefix+"현재는 학교 전체 요약, 건물·층·계단·보행로 순위, 승강기 현황과 같은 대상의 시점 비교, 앱 지표 설명을 도와드릴 수 있어요.";
    }

    private static String explanation(String topic) {
        if ("occupancy".equals(topic)) return "점유율은 해당 시점의 인원을 등록 정원으로 나눈 비율입니다. 가장 혼잡한 층은 비교 대상 중 점유율이 가장 높은 층이며, 모두 여유여도 1위는 표시될 수 있어요. 실측 인원이나 안전 판정은 아닙니다.";
        if ("time".equals(topic)) return "지금은 질문을 보낸 순간 화면의 시뮬레이션 요일·시각을 뜻해요. 실제 시계와 다릅니다. 오늘·내일·어제 등도 화면 요일 기준이고, 이 시간은 화면 시각을 뜻해요. 일요일 조회는 지원하지 않아요. 사건 모드 질문은 해당 분의 00초로 화면을 맞추며, 요일·시각을 직접 쓰면 그 조건으로 조회해요.";
        if ("usage".equals(topic)) return "건물·층의 인원이나 혼잡도, 계단·보행로 이동, 시점 비교를 물어보세요. 조회 카드의 지도 위치 보기 또는 층별 상세 보기 버튼을 누르면 해당 건물과 시각으로 이동할 수 있어요.";
        if ("data".equals(topic)) return "표시 수치는 입력된 시간표와 이동 시나리오를 기존 엔진으로 계산한 시뮬레이션 예측입니다. 실제 관측 인원과 구분해 주세요. 기본 데이터 입력과 지도·운행 설정의 출처는 실행 방식에 따라 달라집니다.";
        if ("elevator".equals(topic)) return "사건 모드는 현재 호기와 대기열을 바탕으로 예상 대기·승차 시간을 계산해 계단과 비교합니다. 화면에서 승강기 칸·대기·탑승을 확인할 수 있어요. 채팅에서 승강기 현황·탑승·대기·호기 상태를 조회할 수 있어요. 같은 건물의 출발·도착 층과 출발 시각을 지정하면 승강기와 계단의 예상 소요시간을 비교할 수 있어요.";
        throw new IllegalArgumentException("지원하지 않는 설명 항목입니다.");
    }
}
