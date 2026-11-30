package campusflow.io;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Flow;

/** 선문대 안내서의 Chat Completions 형식으로 메시지를 보내는 독립 접속 도구. */
public final class SunmoonChat {
    private static final int MAX_PROMPT_LENGTH = 8000;
    private static final int MAX_RESPONSE_LENGTH = 262144;
    private static final int MAX_RESPONSE_BYTES = MAX_RESPONSE_LENGTH * 4;
    private static final int MAX_JSON_DEPTH = 32;
    private final Path repositoryRoot;
    private final HttpClient client;

    /** 저장소 루트만 기억한다. 생성할 때 설정 파일을 읽거나 네트워크에 접속하지 않는다. */
    public SunmoonChat(Path repositoryRoot) {
        if (repositoryRoot == null) throw new IllegalArgumentException("저장소 루트 경로가 필요합니다.");
        this.repositoryRoot = repositoryRoot.toAbsolutePath().normalize();
        this.client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(20)).build();
    }

    /** 실제 호출 직전에 루트 .env를 확인하고 답변 본문만 반환한다. */
    public String complete(String prompt) throws IOException, InterruptedException {
        if (prompt == null || prompt.isBlank() || prompt.length() > MAX_PROMPT_LENGTH) {
            throw new IllegalArgumentException("LLM 요청 문장 길이가 올바르지 않습니다.");
        }
        Map<String, String> settings = readSettings();
        String key = required(settings, "LLM_API_KEY");
        String model = required(settings, "LLM_API_MODEL");
        URI endpoint = endpoint(required(settings, "LLM_API_BASE_URL"));
        String requestJson = "{\"model\":" + Json.quote(model)
                + ",\"messages\":[{\"role\":\"user\",\"content\":" + Json.quote(prompt)
                + "}],\"max_tokens\":256,\"stream\":false,"
                + "\"chat_template_kwargs\":{\"enable_thinking\":false}}";
        HttpRequest request = HttpRequest.newBuilder()
                .uri(endpoint)
                .timeout(Duration.ofSeconds(120))
                .header("Authorization", "Bearer " + key)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(requestJson, StandardCharsets.UTF_8))
                .build();
        HttpResponse<String> response = client.send(request, boundedResponseBodyHandler());
        requireSuccessfulStatus(response.statusCode());
        return responseContent(response.body());
    }

    /** 본문 수신 중 UTF-8 최대 바이트를 제한해 과대 응답 전체를 메모리에 적재하지 않는다. */
    private static HttpResponse.BodyHandler<String> boundedResponseBodyHandler() {
        return responseInfo -> new LimitedResponseBodySubscriber(
                responseInfo.headers().firstValueAsLong("Content-Length").orElse(-1L));
    }

    private static final class LimitedResponseBodySubscriber
            implements HttpResponse.BodySubscriber<String>, Flow.Subscriber<List<ByteBuffer>> {
        private final CompletableFuture<String> body = new CompletableFuture<String>();
        private final ByteArrayOutputStream received = new ByteArrayOutputStream();
        private Flow.Subscription subscription;
        private int receivedBytes;

        LimitedResponseBodySubscriber(long contentLength) {
            if (contentLength > MAX_RESPONSE_BYTES) body.completeExceptionally(responseTooLarge());
        }

        @Override
        public CompletionStage<String> getBody() { return body; }

        @Override
        public void onSubscribe(Flow.Subscription value) {
            if (subscription != null) {
                value.cancel();
                return;
            }
            subscription = value;
            if (body.isDone()) value.cancel();
            else value.request(1);
        }

        @Override
        public void onNext(List<ByteBuffer> buffers) {
            if (body.isDone()) return;
            for (ByteBuffer buffer : buffers) {
                int length = buffer.remaining();
                if (length > MAX_RESPONSE_BYTES - receivedBytes) {
                    subscription.cancel();
                    body.completeExceptionally(responseTooLarge());
                    return;
                }
                byte[] chunk = new byte[length];
                buffer.get(chunk);
                received.write(chunk, 0, chunk.length);
                receivedBytes += length;
            }
            subscription.request(1);
        }

        @Override
        public void onError(Throwable failure) { body.completeExceptionally(failure); }

        @Override
        public void onComplete() {
            if (body.isDone()) return;
            String text = new String(received.toByteArray(), StandardCharsets.UTF_8);
            if (text.length() > MAX_RESPONSE_LENGTH) body.completeExceptionally(responseTooLarge());
            else body.complete(text);
        }

        private static IOException responseTooLarge() {
            return new IOException("LLM API 응답 길이가 올바르지 않습니다.");
        }
    }

    /** 성공 상태 코드만 통과시키고 HTTP 오류 본문은 노출하지 않는다. */
    public static void requireSuccessfulStatus(int status) throws IOException {
        if (status < 200 || status >= 300) {
            throw new IOException("LLM API 요청 실패: HTTP " + status);
        }
    }

    /** 안내서처럼 직접 실행할 때만 고정된 짧은 질문으로 접속을 확인한다. */
    public static void main(String[] args) throws Exception {
        Path cwd = Path.of("").toAbsolutePath().normalize();
        Path root = Files.isRegularFile(cwd.resolve(".env.example")) ? cwd
                : cwd.resolve("../..").normalize();
        if (!Files.isRegularFile(root.resolve(".env.example"))) {
            throw new IllegalStateException("저장소 루트에서 실행하거나 apps/campusflow에서 실행해야 합니다.");
        }
        System.out.println(new SunmoonChat(root).complete("안녕하세요. 한 문장으로 자기소개해 주세요."));
    }

    /** .env.example을 설정값으로 쓰지 않고 루트 .env의 필요한 항목만 읽는다. */
    private Map<String, String> readSettings() throws IOException {
        Path file = EnvFile.resolve(repositoryRoot);
        if (!Files.isRegularFile(repositoryRoot.resolve(".env.example"))) {
            throw new IllegalStateException("저장소 루트 경로가 올바르지 않습니다.");
        }
        if (!Files.isRegularFile(file)) {
            throw new IllegalStateException("LLM API 설정 파일(.env)이 아직 없습니다.");
        }
        Map<String, String> settings = new HashMap<String, String>();
        for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) continue;
            int equals = trimmed.indexOf('=');
            if (equals < 1) continue;
            String name = trimmed.substring(0, equals).trim();
            if (!name.equals("LLM_API_KEY") && !name.equals("LLM_API_BASE_URL")
                    && !name.equals("LLM_API_MODEL")) continue;
            if (settings.putIfAbsent(name, trimmed.substring(equals + 1).trim()) != null) {
                throw new IllegalStateException("LLM API 설정 이름이 중복됩니다: " + name);
            }
        }
        return settings;
    }

    /** 필수 설정값이 없으면 인증 헤더나 네트워크 요청을 만들기 전에 중단한다. */
    private static String required(Map<String, String> settings, String name) {
        String value = settings.get(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("LLM API 설정이 필요합니다: " + name);
        }
        return value;
    }

    /** 기본 URL 뒤에 안내서의 경로를 붙이고 HTTPS 주소만 허용한다. */
    private static URI endpoint(String baseUrl) {
        String normalized = baseUrl;
        while (normalized.endsWith("/")) normalized = normalized.substring(0, normalized.length() - 1);
        URI base;
        try {
            base = URI.create(normalized);
        } catch (IllegalArgumentException invalid) {
            throw new IllegalStateException("LLM API 주소가 올바르지 않습니다.");
        }
        if (!"https".equalsIgnoreCase(base.getScheme()) || base.getHost() == null
                || base.getUserInfo() != null || base.getQuery() != null || base.getFragment() != null) {
            throw new IllegalStateException("LLM API HTTPS 주소가 필요합니다.");
        }
        return URI.create(normalized + "/chat/completions");
    }

    /** API 응답의 바깥 JSON에서 choices[0].message.content 문자열을 꺼낸다. */
    public static String responseContent(String body) throws IOException {
        if (body == null || body.length() > MAX_RESPONSE_LENGTH) {
            throw new IOException("LLM API 응답 길이가 올바르지 않습니다.");
        }
        Object parsed;
        try {
            parsed = new ResponseReader(body).read();
        } catch (IllegalArgumentException invalid) {
            throw new IOException("LLM API 응답 JSON이 올바르지 않습니다.");
        }
        if (!(parsed instanceof Map)) throw new IOException("LLM API 응답 객체가 없습니다.");
        Object choices = ((Map<?, ?>) parsed).get("choices");
        if (!(choices instanceof List) || ((List<?>) choices).isEmpty()
                || !(((List<?>) choices).get(0) instanceof Map)) {
            throw new IOException("LLM API 응답 선택지가 없습니다.");
        }
        Object message = ((Map<?, ?>) ((List<?>) choices).get(0)).get("message");
        if (!(message instanceof Map)) throw new IOException("LLM API 응답 메시지가 없습니다.");
        Object content = ((Map<?, ?>) message).get("content");
        if (!(content instanceof String) || ((String) content).isBlank()) {
            throw new IOException("LLM API 응답 본문이 없습니다.");
        }
        return (String) content;
    }

    /** 중첩 응답을 문자열 검색 없이 읽고 깊이와 형식을 제한한다. */
    private static final class ResponseReader {
        private final String text;
        private int index;

        ResponseReader(String text) { this.text = text; }

        Object read() {
            Object value = value(0);
            skip();
            if (index != text.length()) throw invalid();
            return value;
        }

        private Object value(int depth) {
            if (depth > MAX_JSON_DEPTH) throw invalid();
            skip();
            if (peek('{')) return object(depth + 1);
            if (peek('[')) return array(depth + 1);
            if (peek('"')) return string();
            if (literal("true")) return Boolean.TRUE;
            if (literal("false")) return Boolean.FALSE;
            if (literal("null")) return null;
            if (peek('-') || digit()) return number();
            throw invalid();
        }

        private Map<String, Object> object(int depth) {
            expect('{');
            Map<String, Object> result = new HashMap<String, Object>();
            skip();
            if (peek('}')) { index++; return result; }
            while (true) {
                skip();
                String key = string();
                skip(); expect(':');
                if (result.containsKey(key)) throw invalid();
                result.put(key, value(depth));
                skip();
                if (peek('}')) { index++; return result; }
                expect(',');
            }
        }

        private List<Object> array(int depth) {
            expect('[');
            List<Object> result = new ArrayList<Object>();
            skip();
            if (peek(']')) { index++; return result; }
            while (true) {
                result.add(value(depth));
                skip();
                if (peek(']')) { index++; return result; }
                expect(',');
            }
        }

        private String string() {
            expect('"');
            StringBuilder result = new StringBuilder();
            while (index < text.length() && !peek('"')) {
                char c = text.charAt(index++);
                if (c == '\\') {
                    if (index >= text.length()) throw invalid();
                    char escaped = text.charAt(index++);
                    if (escaped == '"' || escaped == '\\' || escaped == '/') result.append(escaped);
                    else if (escaped == 'b') result.append('\b');
                    else if (escaped == 'f') result.append('\f');
                    else if (escaped == 'n') result.append('\n');
                    else if (escaped == 'r') result.append('\r');
                    else if (escaped == 't') result.append('\t');
                    else if (escaped == 'u') {
                        char first = unicode();
                        if (Character.isHighSurrogate(first)) {
                            if (index + 2 > text.length() || text.charAt(index++) != '\\'
                                    || text.charAt(index++) != 'u') throw invalid();
                            char second = unicode();
                            if (!Character.isLowSurrogate(second)) throw invalid();
                            result.append(first).append(second);
                        } else if (Character.isLowSurrogate(first)) throw invalid();
                        else result.append(first);
                    } else throw invalid();
                } else if (c < 0x20) throw invalid();
                else if (Character.isHighSurrogate(c)) {
                    if (index >= text.length() || !Character.isLowSurrogate(text.charAt(index))) throw invalid();
                    result.append(c).append(text.charAt(index++));
                } else if (Character.isLowSurrogate(c)) throw invalid();
                else result.append(c);
            }
            expect('"');
            return result.toString();
        }

        private char unicode() {
            if (index + 4 > text.length()) throw invalid();
            int value = 0;
            for (int i = 0; i < 4; i++) {
                int digit = Character.digit(text.charAt(index++), 16);
                if (digit < 0) throw invalid();
                value = value * 16 + digit;
            }
            return (char) value;
        }

        private JsonNumber number() {
            int start = index;
            if (peek('-')) index++;
            if (peek('0')) index++;
            else {
                if (!digit()) throw invalid();
                while (digit()) index++;
            }
            if (peek('.')) {
                index++;
                if (!digit()) throw invalid();
                while (digit()) index++;
            }
            if (peek('e') || peek('E')) {
                index++;
                if (peek('+') || peek('-')) index++;
                if (!digit()) throw invalid();
                while (digit()) index++;
            }
            return new JsonNumber(text.substring(start, index));
        }

        private boolean literal(String expected) {
            if (!text.startsWith(expected, index)) return false;
            index += expected.length();
            return true;
        }

        private boolean digit() {
            return index < text.length() && text.charAt(index) >= '0' && text.charAt(index) <= '9';
        }

        private void skip() {
            while (index < text.length() && Character.isWhitespace(text.charAt(index))) index++;
        }

        private boolean peek(char expected) {
            return index < text.length() && text.charAt(index) == expected;
        }

        private void expect(char expected) {
            if (!peek(expected)) throw invalid();
            index++;
        }

        private IllegalArgumentException invalid() { return new IllegalArgumentException("잘못된 JSON"); }
    }

    /** JSON 숫자를 문자열 본문과 구분해 content 형식 검증을 정확히 한다. */
    private static final class JsonNumber {
        @SuppressWarnings("unused")
        private final String value;

        JsonNumber(String value) { this.value = value; }
    }
}
