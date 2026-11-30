package campusflow.test;

import campusflow.io.SunmoonChat;

import java.io.IOException;

/** LLM API의 상태 코드와 응답 본문 검증을 네트워크 없이 고정한다. */
public final class SunmoonChatTest implements TestSuite {
    public String getName() { return "LLM API HTTP / response validation"; }

    public void run(Assertions check) throws Exception {
        SunmoonChat.requireSuccessfulStatus(200);
        check.counted();
        SunmoonChat.requireSuccessfulStatus(299);
        check.counted();
        for (int status : new int[] {199, 300, 401, 503}) {
            try {
                SunmoonChat.requireSuccessfulStatus(status);
                check.fail("non-success HTTP status accepted: " + status);
            } catch (IOException expected) {
                check.same("HTTP error is classified without body", "LLM API 요청 실패: HTTP " + status,
                        expected.getMessage());
            }
        }

        check.same("content extracted from expected response shape", "안녕하세요",
                SunmoonChat.responseContent(
                        "{\"choices\":[{\"message\":{\"content\":\"안녕하세요\"}}]}"));
        check.same("content JSON escape decoded", "첫 줄\n둘째 줄",
                SunmoonChat.responseContent(
                        "{\"choices\":[{\"message\":{\"content\":\"첫 줄\\n둘째 줄\"}}]}"));

        rejects(check, "malformed JSON", "not-json", "LLM API 응답 JSON이 올바르지 않습니다.");
        rejects(check, "missing choices", "{\"error\":\"private-marker\"}",
                "LLM API 응답 선택지가 없습니다.");
        rejects(check, "empty choices", "{\"choices\":[]}", "LLM API 응답 선택지가 없습니다.");
        rejects(check, "missing message", "{\"choices\":[{}]}", "LLM API 응답 메시지가 없습니다.");
        rejects(check, "missing content", "{\"choices\":[{\"message\":{}}]}",
                "LLM API 응답 본문이 없습니다.");
        rejects(check, "blank content", "{\"choices\":[{\"message\":{\"content\":\" \"}}]}",
                "LLM API 응답 본문이 없습니다.");
        rejects(check, "non-string content", "{\"choices\":[{\"message\":{\"content\":7}}]}",
                "LLM API 응답 본문이 없습니다.");
        rejects(check, "oversized response", new String(new char[262145]),
                "LLM API 응답 길이가 올바르지 않습니다.");
    }

    /** 응답 본문·키 같은 서버 내용을 오류 진단에 섞지 않는지 확인한다. */
    private void rejects(Assertions check, String label, String response, String expectedMessage) {
        try {
            SunmoonChat.responseContent(response);
            check.fail("invalid API response accepted: " + label);
        } catch (IOException expected) {
            check.same("safe API response failure", expectedMessage, expected.getMessage());
            check.truth("API response body is not echoed", !expected.getMessage().contains("private-marker"));
        }
    }
}
