package campusflow.io;

/** JSON 문자열 값의 인용과 이스케이프. */
public final class Json {
    private Json() { }

    public static String quote(String value) {
        StringBuilder result = new StringBuilder("\"");
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '"' || c == '\\') {
                result.append('\\').append(c);
            } else if (c < 0x20 || Character.isSurrogate(c)) {
                result.append("\\u");
                String hex = Integer.toHexString(c);
                for (int pad = hex.length(); pad < 4; pad++) result.append('0');
                result.append(hex);
            } else {
                result.append(c);
            }
        }
        return result.append('"').toString();
    }
}
