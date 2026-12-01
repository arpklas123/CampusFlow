package campusflow.simulation.query;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 조회 근거를 바꾸지 않는 짧은 설명 요청과 결과 대조를 담당한다. */
public final class QueryExplanation {
    private static final int MAX_EXPLANATION_LENGTH = 1200;
    private static final Pattern NUMBER = Pattern.compile("\\d+(?:,\\d{3})*(?:\\.\\d+)?");
    private static final Pattern NUMBER_WITH_UNIT = Pattern.compile(
            "(\\d+(?:,\\d{3})*(?:\\.\\d+)?)(\\s*(?:%p|명|%))?");
    private static final Pattern SIGNED_NUMBER = Pattern.compile("(?<![\\p{L}\\p{N}])[+-]\\d+(?:,\\d{3})*(?:\\.\\d+)?");
    private static final Pattern TIME = Pattern.compile("(?:월|화|수|목|금|토|일)요일\\s+\\d{2}:\\d{2}");
    private static final Pattern RANK = Pattern.compile("^(\\d+)위\\s+.*");
    private static final Pattern LOWER_RANK_CLAIM = Pattern.compile(
            "(?:가장|제일)\\s*(?:낮|적|작|덜\\s*혼잡|한산)|최저|최소");
    private static final Pattern NEGATION = Pattern.compile(
            "지\\s*(?:않|못)|안\\s*(?:했|하|함|되|됨|늘|증가|높|상승|오르|줄|감소|낮|하락)"
                    + "|아니|없|못|않");
    private static final Pattern UNSUPPORTED_CAUSE_OR_ADVICE = Pattern.compile(
            "때문|탓에|덕분|(?:으로|로)\\s*인해|원인|이유|영향|축제|행사|공사|날씨|"
                    + "시험\\s*기간|이벤트|라서|이라서|여서|이어서|므로|니까|으니|기에|"
                    + "추천|권장|제안|조언|바랍니다|하시기|하세요|해보세요|피하(?:세요|는)|"
                    + "하는\\s*것이\\s*(?:좋|낫)|\\b(?:because|due\\s+to|caused\\s+by|recommend(?:ed)?)\\b");
    private static final Pattern ARROW_PAIR = Pattern.compile(
            "(\\d+(?:,\\d{3})*(?:\\.\\d+)?)\\s*(?:명|%)?\\s*→\\s*"
                    + "(\\d+(?:,\\d{3})*(?:\\.\\d+)?)");
    private static final Pattern COUNT_CAPACITY = Pattern.compile(
            "^\\s*(\\d[\\d,]*)명\\s*/\\s*(\\d[\\d,]*)명");
    private static final Pattern CAPACITY_LABEL = Pattern.compile(
            "(?:정원(?!\\s*미정)|수용\\s*인원|용량)\\D{0,12}(\\d[\\d,]*)"
                    + "|(\\d[\\d,]*)명?\\D{0,8}(?:정원(?!\\s*미정)|수용\\s*인원|용량)");
    private static final Pattern OCCUPANT_LABEL = Pattern.compile(
            "(?:현재\\s*)?(?:이용\\s*)?인원\\D{0,12}(\\d[\\d,]*)"
                    + "|(\\d[\\d,]*)명?\\D{0,8}(?:현재\\s*)?(?:이용\\s*)?인원");

    private QueryExplanation() { }

    /** 출처 식별자 등 설명에 불필요한 메타데이터를 제외하고 집계 근거만 전송한다. */
    public static String prompt(String formattedEvidence) {
        String evidence = evidence(formattedEvidence);
        if (evidence.isBlank()) throw new IllegalArgumentException("설명할 조회 근거가 필요합니다.");
        boolean comparison = evidence.contains("시뮬레이션 예측 비교입니다.");
        if (comparison) {
            return "다음 CampusFlow 비교 근거만 사용해 한국어 한 문장으로 간결하게 설명하세요. "
                    + "조회 장소와 각 대상명을 그대로 쓰고, 근거의 첫 시각·두 번째 시각 순서를 지키세요. "
                    + "질문이 어느 시점이 더 높은지 물어도 시점을 역순으로 바꾸지 마세요. "
                    + "비교 수치는 반복하지 말고 각 대상의 비교 기준에 맞는 증가·감소 방향만 말하세요. "
                    + "비교 기준이 인원순이면 인원 증감을, 점유율순이면 점유율 변화를 설명하세요. "
                    + "보행로 비교는 구간 이동과 진입 대기의 증감 방향을 각각 설명하세요. "
                    + "근거에서 직접 확인되는 변화만 설명하고, 다른 원인·배경이나 추천·조언을 덧붙이지 마세요. "
                    + "근거와 반대되는 방향이나 근거 밖 숫자를 쓰지 마세요. "
                    + "시간은 근거에 표시된 요일과 HH:mm 형식 그대로 쓰세요. JSON이나 제목은 출력하지 마세요."
                    + "\n비교 근거:\n" + evidence;
        }
        return "다음 CampusFlow 조회 근거만 사용해 한국어 한두 문장으로 설명하세요. "
                + "순위 결과는 각 대상 구간에서 1위 행만 설명하세요. "
                + "1위는 선택 기준에서 가장 높은 순위이므로 가장 낮거나 적은 대상이라고 표현하지 마세요. "
                + "요일·시각과 조회 장소를 정확히 포함하고, 각 근거 행의 대상명을 언급한 뒤 "
                + "그 행의 수치들을 원문에 나온 순서대로 포함하세요. 숫자를 바꾸거나 다른 대상에 배정하지 마세요. "
                + "각 숫자에 붙은 단위(명, %, %p)도 근거와 동일하게 유지하세요. "
                + "증감량에 + 또는 - 부호가 있으면 부호나 증가·감소 방향도 그대로 보존하세요. "
                + "근거에서 직접 확인되는 현황만 설명하고, 다른 원인·배경이나 추천·조언을 덧붙이지 마세요. "
                + "근거에 없는 숫자나 장소는 쓰지 마세요. "
                + "JSON이나 제목 없이 설명 문장만 출력하세요.\n조회 근거:\n" + evidence;
    }

    /** 주요 사실이 빠지거나 근거 밖 숫자가 나오면 전체 정형 답변으로 안전하게 대체한다. */
    public static String withFallback(String formattedEvidence, String generated) {
        String evidence = evidence(formattedEvidence);
        if (!isConsistent(evidence, generated)) return formattedEvidence;
        return "설명: " + generated.trim() + "\n\n" + formattedEvidence;
    }

    /** 설명이 불일치하면 안전한 진단 항목만 반환하고, 원문 설명은 반환하지 않는다. */
    public static String validationFailure(String formattedEvidence, String generated) {
        if (formattedEvidence == null || evidence(formattedEvidence).isBlank()) return "조회 근거 없음";
        if (generated == null || generated.isBlank()) return "설명 응답 비어 있음";
        if (generated.length() > MAX_EXPLANATION_LENGTH) return "설명 응답 길이 초과";
        if (generated.contains("```")) return "코드 블록 응답";
        if (UNSUPPORTED_CAUSE_OR_ADVICE.matcher(generated.toLowerCase(java.util.Locale.ROOT)).find()) {
            return "근거 밖 원인·조언 표현";
        }
        String source = evidence(formattedEvidence);
        if (source.contains("시뮬레이션 예측 비교입니다.")) {
            return comparisonFailure(source, generated);
        }
        if (hasFirstRank(source) && LOWER_RANK_CLAIM.matcher(generated).find()) {
            return "1위 결과와 반대되는 순위 설명";
        }

        List<String> requiredNumbers = numbers(source);
        List<String> answerNumbers = numbers(generated);
        for (String number : answerNumbers) {
            if (!requiredNumbers.contains(number)) return "근거에 없는 숫자 포함";
        }
        for (String number : requiredNumbers) {
            if (!answerNumbers.contains(number)) return "근거 숫자 누락";
        }

        String place = lineValue(source, "조회 장소: ");
        if (place != null && !generated.contains(place)) return "조회 장소명 누락";
        for (String line : source.split("\\R")) {
            int id = line.indexOf(" [ID: ");
            if (id >= 0) {
                String target = line.substring(0, id).replaceFirst("^\\d+위\\s*", "").trim();
                if (!target.isEmpty() && !generated.contains(target)) return "대상명 누락";
            }
            int facts = line.indexOf(" — ");
            if (facts >= 0) {
                String target = line.substring(0, facts).replaceFirst("^\\d+위\\s*", "")
                        .replaceFirst(" \\[ID: [^]]+\\]$", "").trim();
                if (!target.isEmpty() && !generated.contains(target)) return "대상명 누락";
                String rowFailure = rowFactsFailure(generated, source, target, line.substring(facts + 3));
                if (rowFailure != null) {
                    return rowFailure;
                }
            }
        }
        if (!timesMatchInOrder(source, generated)) return "시점 누락 또는 순서 불일치";
        return null;
    }

    /** 1위 행만 전달되는 순위 답변이 최하위라고 잘못 설명되는 것을 막는다. */
    private static boolean hasFirstRank(String source) {
        for (String line : source.split("\\R")) {
            if (line.startsWith("1위 ")) return true;
        }
        return false;
    }

    /** 비교 설명은 짧은 추세 문장으로 제한하고, 정확한 수치는 아래 정형 근거를 유지한다. */
    private static String comparisonFailure(String source, String generated) {
        String place = lineValue(source, "조회 장소: ");
        if (place != null && !generated.contains(place)) return "조회 장소명 누락";
        if (!timesMatchInOrder(source, generated)) return "시점 누락 또는 순서 불일치";

        List<String> allowedNumbers = numbers(source);
        String withoutTimes = TIME.matcher(generated).replaceAll("");
        String allowedText = withoutTimes;
        List<String> targets = rowTargets(source);
        for (String target : targets) {
            if (!generated.contains(target)) return "대상명 누락";
            allowedText = allowedText.replace(target, "");
        }
        if (place != null) allowedText = allowedText.replace(place, "");
        for (String number : numbers(allowedText)) {
            if (!allowedNumbers.contains(number)) return "근거에 없는 숫자 포함";
        }

        if (targets.isEmpty()) {
            if (!source.contains("변화 없음")) return "비교 변화 근거 불충분";
            return directionMatches(generated, "same") ? null : "비교 방향 불일치";
        }
        String metric = lineValue(source, "비교 기준: ");
        boolean ratioMetric = metric != null && metric.contains("점유율");
        List<String> targetBoundNumbers = new ArrayList<String>();
        for (String line : source.split("\\R")) {
            int factsIndex = line.indexOf(" — ");
            if (factsIndex < 0) continue;
            String target = targetFromLine(line, factsIndex);
            String segment = targetSegment(generated, source, target);
            if (segment == null) return "대상명 누락";
            String rowText = segment;
            for (String rowTarget : targets) rowText = rowText.replace(rowTarget, "");
            rowText = TIME.matcher(rowText).replaceAll("");
            List<String> rowNumbers = numbers(rowText);
            List<String> factNumbers = numbers(line.substring(factsIndex + 3));
            for (String number : rowNumbers) {
                if (!factNumbers.contains(number)) return "행별 근거 숫자 불일치";
            }
            if (!numberUnitsMatchInOrder(line.substring(factsIndex + 3), rowText, false)) {
                return "행별 근거 단위 불일치";
            }
            targetBoundNumbers.addAll(rowNumbers);
            if (!arrowPairsMatchInOrder(line.substring(factsIndex + 3), rowText)) {
                return "행별 근거 숫자 불일치";
            }
            Matcher changes = SIGNED_NUMBER.matcher(line.substring(factsIndex + 3));
            while (changes.find()) {
                String expectedChange = changes.group();
                if (rowNumbers.contains(expectedChange.substring(1))
                        && !matchesSignedChange(rowText, expectedChange)) {
                    return "행별 증감 부호 불일치";
                }
            }
            if (line.contains("구간 이동") || line.contains("진입 대기")) {
                if (!walkDirectionsMatch(line.substring(factsIndex + 3), rowText)) {
                    return "보행로 비교 방향 불일치";
                }
            } else {
                String direction = comparisonDirection(line.substring(factsIndex + 3), ratioMetric);
                if (direction != null && !directionMatches(rowText, direction)) {
                    return "비교 방향 불일치";
                }
            }
        }
        for (String number : numbers(allowedText)) {
            if (!targetBoundNumbers.remove(number)) return "비교 수치가 대상 근거와 연결되지 않음";
        }
        return null;
    }

    private static List<String> rowTargets(String source) {
        List<String> targets = new ArrayList<String>();
        for (String line : source.split("\\R")) {
            int facts = line.indexOf(" — ");
            if (facts >= 0) targets.add(targetFromLine(line, facts));
        }
        return targets;
    }

    private static String targetFromLine(String line, int facts) {
        return line.substring(0, facts).replaceFirst("^\\d+위\\s*", "")
                .replaceFirst(" \\[ID: [^]]+\\]$", "").trim();
    }

    private static String targetSegment(String generated, String source, String target) {
        String facts = "";
        for (String line : source.split("\\R")) {
            int factsIndex = line.indexOf(" — ");
            if (factsIndex >= 0 && target.equals(targetFromLine(line, factsIndex))) {
                facts = line.substring(factsIndex + 3);
                break;
            }
        }
        List<String> factNumbers = numbers(facts);
        List<String> targets = rowTargets(source);
        String best = null;
        int bestScore = -1;
        int searchFrom = 0;
        while (searchFrom < generated.length()) {
            int start = generated.indexOf(target, searchFrom);
            if (start < 0) break;
            int end = generated.length();
            for (String other : targets) {
                if (other.equals(target)) continue;
                int otherStart = generated.indexOf(other, start + target.length());
                if (otherStart >= 0 && otherStart < end) end = otherStart;
            }
            String segment = generated.substring(start + target.length(), end);
            String rowText = TIME.matcher(segment).replaceAll("");
            for (String rowTarget : targets) rowText = rowText.replace(rowTarget, "");
            int score = 0;
            for (String number : numbers(rowText)) {
                if (factNumbers.contains(number)) score++;
            }
            if (score > bestScore) {
                bestScore = score;
                best = segment;
            }
            searchFrom = start + 1;
        }
        return best;
    }

    private static boolean arrowPairsMatchInOrder(String facts, String rowText) {
        Matcher pairs = ARROW_PAIR.matcher(facts);
        while (pairs.find()) {
            String first = pairs.group(1);
            String second = pairs.group(2);
            if (first.equals(second)) continue;
            int firstIndex = rowText.indexOf(first);
            int secondIndex = rowText.indexOf(second);
            if (firstIndex >= 0 && secondIndex >= 0 && firstIndex > secondIndex) return false;
        }
        return true;
    }

    /** 비교 기준의 변화 부호를 읽어 대상별 자연어 방향을 검사한다. */
    private static String comparisonDirection(String facts, boolean ratioMetric) {
        Matcher matcher = SIGNED_NUMBER.matcher(facts);
        String selected = null;
        while (matcher.find()) {
            selected = matcher.group();
            if (!ratioMetric) break;
        }
        if (selected == null) return null;
        return selected.startsWith("+") ? "increase" : "decrease";
    }

    private static boolean directionMatches(String text, String expected) {
        // 부정 범위까지 한국어 문법을 완전히 해석할 수는 없으므로, 방향 표현과
        // 가까운 부정어가 있으면 설명을 거부해 정형 답변으로 폴백한다.
        if (hasNegatedDirection(text)) return false;
        String normalized = text;
        boolean increasing = containsAny(normalized,
                new String[] { "늘", "증가", "높", "상승", "오르", "올랐", "커졌", "많아졌", "혼잡해", "심해" });
        boolean decreasing = containsAny(normalized,
                new String[] { "줄", "감소", "낮", "하락", "내렸", "떨어졌", "작아", "적어졌", "완화", "덜 혼잡" });
        boolean unchanged = containsAny(normalized, new String[] { "변화 없", "변화가 없", "변화는 없",
                "변동 없", "변동이 없", "변동은 없", "유지", "같습니다" });
        if ("same".equals(expected)) return unchanged && !increasing && !decreasing;
        return "increase".equals(expected) ? increasing && !decreasing : decreasing && !increasing;
    }

    private static boolean hasNegatedDirection(String text) {
        String[] directions = { "늘", "증가", "높", "상승", "오르", "올랐", "커졌", "많아졌",
                "혼잡해", "심해", "줄", "감소", "낮", "하락", "내렸", "떨어졌", "작아", "적어졌", "완화" };
        for (String direction : directions) {
            int searchFrom = 0;
            while (searchFrom < text.length()) {
                int index = text.indexOf(direction, searchFrom);
                if (index < 0) break;
                int start = Math.max(0, index - 16);
                int end = Math.min(text.length(), index + direction.length() + 16);
                if (NEGATION.matcher(text.substring(start, end)).find()) return true;
                searchFrom = index + direction.length();
            }
        }
        return false;
    }

    /** 보행로 이동량과 진입 대기는 각 시점의 값 쌍을 따로 비교한다. */
    private static boolean walkDirectionsMatch(String facts, String explanation) {
        int movementStart = facts.indexOf("구간 이동");
        int queueStart = facts.indexOf("진입 대기");
        int movementTextStart = explanation.indexOf("구간 이동");
        int queueTextStart = explanation.indexOf("진입 대기");
        if (movementStart < 0 || queueStart < 0 || movementTextStart < 0 || queueTextStart < 0) return false;
        String movementFacts = facts.substring(movementStart, queueStart);
        String queueFacts = facts.substring(queueStart);
        String movementText = explanation.substring(movementTextStart,
                queueTextStart > movementTextStart ? queueTextStart : explanation.length());
        String queueText = explanation.substring(queueTextStart);
        String movementDirection = arrowDirection(movementFacts);
        String queueDirection = arrowDirection(queueFacts);
        return movementDirection != null && queueDirection != null
                && directionMatches(movementText, movementDirection)
                && directionMatches(queueText, queueDirection);
    }

    private static String arrowDirection(String facts) {
        Matcher pair = ARROW_PAIR.matcher(facts);
        if (!pair.find()) return null;
        try {
            long first = Long.parseLong(pair.group(1).replace(",", ""));
            long second = Long.parseLong(pair.group(2).replace(",", ""));
            if (second > first) return "increase";
            if (second < first) return "decrease";
            return "same";
        } catch (NumberFormatException invalidNumber) {
            return null;
        }
    }

    private static boolean containsAny(String text, String[] tokens) {
        for (String token : tokens) if (text.contains(token)) return true;
        return false;
    }

    /** 설명에 장소·시점·근거 수치가 모두 있으며, 추가 수치가 없는지 검사한다. */
    public static boolean isConsistent(String formattedEvidence, String generated) {
        return validationFailure(formattedEvidence, generated) == null;
    }

    /** 식별자와 출처 메타데이터는 제외해 관련 조건·집계만 남긴다. */
    private static String evidence(String formatted) {
        if (formatted == null) return "";
        StringBuilder result = new StringBuilder();
        for (String line : formatted.split("\\R")) {
            if (line.startsWith("데이터 구분:") || line.startsWith("DB 데이터 버전:")
                    || line.startsWith("프로젝트 CSV 설정 버전:") || line.startsWith("조회 식별자:")
                    || line.startsWith("시나리오:")) continue;
            Matcher rank = RANK.matcher(line);
            if (rank.matches() && !"1".equals(rank.group(1))) continue;
            String cleaned = line.replaceAll(" \\[ID: [^]]+\\]", "").trim();
            if (!cleaned.isEmpty()) result.append(cleaned).append('\n');
        }
        return result.toString().trim();
    }

    private static String lineValue(String text, String prefix) {
        for (String line : text.split("\\R")) {
            if (line.startsWith(prefix)) return line.substring(prefix.length()).trim();
        }
        return null;
    }

    private static List<String> numbers(String text) {
        List<String> values = new ArrayList<String>();
        Matcher matcher = NUMBER.matcher(text);
        while (matcher.find()) values.add(matcher.group());
        return values;
    }

    private static boolean containsNumbersInOrder(String text, List<String> expected) {
        Matcher matcher = NUMBER.matcher(text);
        for (String value : expected) {
            boolean found = false;
            while (matcher.find()) {
                if (value.equals(matcher.group())) {
                    found = true;
                    break;
                }
            }
            if (!found) return false;
        }
        return true;
    }

    /** 근거 대상명부터 다음 대상명 전까지의 숫자만 해당 행의 수치로 대조한다. */
    private static String rowFactsFailure(String generated, String source, String target, String facts) {
        int searchFrom = 0;
        boolean matchingNumbersFound = false;
        boolean matchingUnitsMismatch = false;
        while (searchFrom < generated.length()) {
            int targetIndex = generated.indexOf(target, searchFrom);
            if (targetIndex < 0) break;
            int segmentStart = targetIndex + target.length();
            int segmentEnd = generated.length();
            for (String line : source.split("\\R")) {
                int otherFacts = line.indexOf(" — ");
                if (otherFacts < 0) continue;
                String otherTarget = line.substring(0, otherFacts).replaceFirst("^\\d+위\\s*", "")
                        .replaceFirst(" \\[ID: [^]]+\\]$", "").trim();
                if (otherTarget.isEmpty() || otherTarget.equals(target)) continue;
                int otherIndex = generated.indexOf(otherTarget, segmentStart);
                if (otherIndex >= 0 && otherIndex < segmentEnd) segmentEnd = otherIndex;
            }
            String segment = generated.substring(segmentStart, segmentEnd);
            if (containsNumbersInOrder(segment, numbers(facts))) {
                matchingNumbersFound = true;
                if (!numberUnitsMatchInOrder(facts, segment, true)) {
                    matchingUnitsMismatch = true;
                    searchFrom = targetIndex + 1;
                    continue;
                }
                String roleFailure = countCapacityRoleFailure(facts, segment);
                if (roleFailure != null) return roleFailure;
                Matcher change = SIGNED_NUMBER.matcher(facts);
                boolean signsMatch = true;
                while (change.find()) {
                    if (!matchesSignedChange(segment, change.group())) { signsMatch = false; break; }
                }
                if (signsMatch) return null;
            }
            searchFrom = targetIndex + 1;
        }
        if (matchingUnitsMismatch) return "행별 근거 단위 불일치";
        return matchingNumbersFound ? "행별 증감 부호 불일치" : "행별 근거 숫자 불일치";
    }

    /** 인원·정원 수치를 명시적으로 설명한 경우 근거의 필드 값과도 대조한다. */
    private static String countCapacityRoleFailure(String facts, String explanation) {
        Matcher expected = COUNT_CAPACITY.matcher(facts);
        if (!expected.find()) return null;
        String count = expected.group(1);
        String capacity = expected.group(2);
        if (labelHasDifferentValue(CAPACITY_LABEL, explanation, capacity)
                || labelHasDifferentValue(OCCUPANT_LABEL, explanation, count)) {
            return "인원·정원 수치 역할 불일치";
        }
        return null;
    }

    /** 근거 수치가 등장한 순서대로 같은 단위와 함께 쓰였는지 확인한다. */
    private static boolean numberUnitsMatchInOrder(String facts, String explanation, boolean requireAll) {
        List<String> expected = numberUnits(facts);
        List<String> observed = numberUnits(explanation);
        for (String token : observed) {
            if (!expected.contains(token)) return false;
        }
        if (!requireAll) return true;
        int observedIndex = 0;
        for (String expectedToken : expected) {
            boolean found = false;
            while (observedIndex < observed.size()) {
                String observedToken = observed.get(observedIndex++);
                if (!numberValue(expectedToken).equals(numberValue(observedToken))) continue;
                if (!expectedToken.equals(observedToken)) return false;
                found = true;
                break;
            }
            if (!found) return false;
        }
        return true;
    }

    private static List<String> numberUnits(String text) {
        List<String> result = new ArrayList<String>();
        Matcher matcher = NUMBER_WITH_UNIT.matcher(text);
        while (matcher.find()) {
            String unit = matcher.group(2) == null ? "" : matcher.group(2).replaceAll("\\s+", "");
            result.add(matcher.group(1) + "|" + unit);
        }
        return result;
    }

    private static String numberValue(String token) {
        return token.substring(0, token.indexOf('|'));
    }

    private static boolean labelHasDifferentValue(Pattern label, String text, String expected) {
        Matcher matcher = label.matcher(text);
        while (matcher.find()) {
            String observed = matcher.group(1) != null ? matcher.group(1) : matcher.group(2);
            if (!expected.equals(observed)) return true;
        }
        return false;
    }

    /** 근거 시점의 순서를 유지하고, 문장 안에서 순서를 뒤집어 반복하지 않았는지 확인한다. */
    private static boolean timesMatchInOrder(String source, String generated) {
        List<String> expected = new ArrayList<String>();
        Matcher sourceTimes = TIME.matcher(source);
        while (sourceTimes.find()) expected.add(sourceTimes.group());
        if (expected.isEmpty()) return true;
        Matcher answerTimes = TIME.matcher(generated);
        int index = 0;
        while (answerTimes.find()) {
            String observed = answerTimes.group();
            if (index < expected.size() && expected.get(index).equals(observed)) {
                index++;
            } else if (index == 0 || !expected.get(index - 1).equals(observed)) {
                return false;
            }
        }
        return index >= expected.size();
    }

    /** 원문 설명은 노출하지 않고, 검증에 필요한 시각 순서만 ASCII 진단으로 반환한다. */
    public static String safeTimeOrderDiagnostic(String formattedEvidence, String generated) {
        String source = evidence(formattedEvidence);
        return "TIME_ORDER expected=" + timeTokens(source) + " observed=" + timeTokens(generated);
    }

    /** 자연어 원문 대신 근거 숫자만 행별 순서로 진단하고 미등록 숫자는 X로 가린다. */
    public static String safeRowNumberDiagnostic(String formattedEvidence, String generated) {
        String source = evidence(formattedEvidence);
        List<String> allowed = numbers(source);
        StringBuilder result = new StringBuilder("ROW_NUMBERS");
        int row = 0;
        for (String line : source.split("\\R")) {
            int facts = line.indexOf(" — ");
            if (facts < 0) continue;
            if (row == 3) { result.append(" rows=TRUNCATED"); break; }
            String target = line.substring(0, facts).replaceFirst("^\\d+위\\s*", "").trim();
            int targetIndex = generated == null ? -1 : generated.indexOf(target);
            if (targetIndex < 0) {
                result.append(" row").append(++row).append("=TARGET_MISSING");
                continue;
            }
            int segmentStart = targetIndex + target.length();
            int segmentEnd = generated.length();
            for (String otherLine : source.split("\\R")) {
                int otherFacts = otherLine.indexOf(" — ");
                if (otherFacts < 0) continue;
                String otherTarget = otherLine.substring(0, otherFacts)
                        .replaceFirst("^\\d+위\\s*", "").trim();
                if (otherTarget.isEmpty() || otherTarget.equals(target)) continue;
                int otherIndex = generated.indexOf(otherTarget, segmentStart);
                if (otherIndex >= 0 && otherIndex < segmentEnd) segmentEnd = otherIndex;
            }
            result.append(" row").append(++row).append(" expected=")
                    .append(numberSequence(numbers(line.substring(facts + 3))))
                    .append(" observed=")
                    .append(maskedNumberSequence(numbers(generated.substring(segmentStart, segmentEnd)), allowed));
        }
        return result.toString();
    }

    private static String numberSequence(List<String> values) {
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < values.size() && i < 12; i++) {
            if (i > 0) result.append('>');
            result.append(values.get(i));
        }
        if (values.size() > 12) result.append(">TRUNCATED");
        return result.length() == 0 ? "NONE" : result.toString();
    }

    private static String maskedNumberSequence(List<String> values, List<String> allowed) {
        List<String> masked = new ArrayList<String>();
        for (String value : values) masked.add(allowed.contains(value) ? value : "X");
        return numberSequence(masked);
    }

    private static String timeTokens(String text) {
        if (text == null) return "NONE";
        StringBuilder result = new StringBuilder();
        Matcher matcher = TIME.matcher(text);
        int count = 0;
        while (matcher.find() && count < 8) {
            if (count++ > 0) result.append('>');
            String value = matcher.group();
            String day = value.substring(0, 1);
            if ("월".equals(day)) result.append("MON");
            else if ("화".equals(day)) result.append("TUE");
            else if ("수".equals(day)) result.append("WED");
            else if ("목".equals(day)) result.append("THU");
            else if ("금".equals(day)) result.append("FRI");
            else if ("토".equals(day)) result.append("SAT");
            else if ("일".equals(day)) result.append("SUN");
            else result.append("DAY");
            result.append('-').append(value.substring(value.indexOf(' ') + 1));
        }
        if (count == 0) return "NONE";
        if (matcher.find()) result.append(">TRUNCATED");
        return result.toString();
    }

    /** 증감 부호를 그대로 쓰거나, 부호에 맞는 한국어 증감 표현을 숫자 가까이에 요구한다. */
    private static boolean matchesSignedChange(String text, String expected) {
        Pattern exact = Pattern.compile("(?<![\\p{N}])" + Pattern.quote(expected)
                + "(?![\\p{N}.])");
        if (exact.matcher(text).find()) return true;
        String magnitude = expected.substring(1);
        Pattern valuePattern = Pattern.compile("(?<![\\p{N}])[+-]?" + Pattern.quote(magnitude)
                + "(?![\\p{N}.])");
        Matcher value = valuePattern.matcher(text);
        while (value.find()) {
            String written = value.group();
            if (written.startsWith("+") || written.startsWith("-")) continue;
            int start = Math.max(0, value.start() - 16);
            int end = Math.min(text.length(), value.end() + 28);
            String nearby = text.substring(start, end);
            boolean increasing = nearby.matches("(?s).*(늘|증가|높아|상승|오르|올랐|커졌|많아졌).*");
            boolean decreasing = nearby.matches("(?s).*(줄|감소|낮아|하락|내렸|떨어졌|작아|적어졌).*");
            if (expected.charAt(0) == '+' && increasing && !decreasing) return true;
            if (expected.charAt(0) == '-' && decreasing && !increasing) return true;
        }
        return false;
    }
}
