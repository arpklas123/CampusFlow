package campusflow.pipeline;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.LineNumberReader;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

final class CsvReader {
    static final class Record {
        final Path path;
        final int number;
        final int line;
        final String[] values;

        Record(Path path, int number, int line, String[] values) {
            this.path = path;
            this.number = number;
            this.line = line;
            this.values = values;
        }

        IllegalArgumentException error(String column, String reason) {
            return new IllegalArgumentException(path.getFileName() + " " + line + "행 (레코드 "
                    + number + ") " + column + ": " + reason);
        }
    }

    private CsvReader() { }

    static List<Record> read(Path path, String[] header) throws IOException {
        List<Record> result = new ArrayList<Record>();
        InputStreamReader decoder = new InputStreamReader(Files.newInputStream(path),
                StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                        .onUnmappableCharacter(CodingErrorAction.REPORT));
        LineNumberReader reader = new LineNumberReader(decoder);
        try (LineNumberReader input = reader) {
            Record first = next(input, path, 0);
            if (first == null) {
                throw new IllegalArgumentException(path.getFileName() + " 1행: 파일이 비어 있습니다.");
            }
            if (first.values.length != header.length) {
                throw first.error("헤더", "열 구성이 다릅니다.");
            }
            for (int i = 0; i < header.length; i++) {
                if (!header[i].equals(first.values[i])) {
                    throw first.error("헤더", "기대 열: " + header[i]);
                }
            }
            Record row;
            int number = 1;
            while ((row = next(input, path, number)) != null) {
                if (row.values.length != header.length) {
                    throw row.error("칸 수", header.length + "칸이어야 하는데 "
                            + row.values.length + "칸입니다.");
                }
                result.add(row);
                number++;
            }
        } catch (IOException error) {
            throw new IOException(path.getFileName() + " " + (reader.getLineNumber() + 1)
                    + "행: CSV를 읽을 수 없습니다. " + error.getMessage(), error);
        }
        return result;
    }

    private static Record next(LineNumberReader reader, Path path, int previous) throws IOException {
        List<String> fields = new ArrayList<String>();
        StringBuilder field = new StringBuilder();
        int startLine = reader.getLineNumber() + 1;
        boolean quoted = false;
        boolean closed = false;
        boolean started = false;
        boolean atFieldStart = true;
        while (true) {
            int value = reader.read();
            if (value == -1) {
                if (quoted) {
                    throw new Record(path, previous + 1, startLine, new String[0])
                            .error("CSV", "인용 부호가 닫히지 않았습니다.");
                }
                if (!started) {
                    return null;
                }
                fields.add(field.toString());
                return new Record(path, previous + 1, startLine, fields.toArray(new String[fields.size()]));
            }
            char c = (char) value;
            if (previous == 0 && !started && c == '\ufeff') {
                continue;
            }
            started = true;
            if (quoted) {
                if (c == '"') {
                    quoted = false;
                    closed = true;
                } else {
                    field.append(c);
                }
            } else if (c == ',') {
                fields.add(field.toString());
                field.setLength(0);
                atFieldStart = true;
                closed = false;
            } else if (c == '\n') {
                fields.add(field.toString());
                return new Record(path, previous + 1, startLine, fields.toArray(new String[fields.size()]));
            } else if (c == '"' && closed) {
                field.append('"');
                quoted = true;
                closed = false;
                atFieldStart = false;
            } else if (c == '"' && atFieldStart) {
                quoted = true;
                atFieldStart = false;
            } else if (closed || c == '"') {
                throw new Record(path, previous + 1, startLine, new String[0])
                        .error("CSV", "인용 부호 뒤에 잘못된 문자가 있습니다.");
            } else {
                field.append(c);
                atFieldStart = false;
            }
        }
    }
}
