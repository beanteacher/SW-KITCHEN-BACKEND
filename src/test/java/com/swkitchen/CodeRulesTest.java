package com.swkitchen;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * 코드 규칙 중 글자로 찾을 수 있는 것을 검사한다. 커밋 전 훅(.githooks/pre-commit)과 CI 빌드가 함께 돌린다.
 * 찾을 수 없는 규칙(변환 위치, 자식 목록 읽는 방법 등)은 규칙 문서를 보고 직접 지킨다
 */
class CodeRulesTest {

    private static final Path MAIN = Path.of("src/main/java");
    private static final Path TEST = Path.of("src/test/java");

    private static final Pattern VAR = Pattern.compile("^\\s+var \\w+ =");
    private static final Pattern WILDCARD_IMPORT = Pattern.compile("^import [\\w.]+\\.\\*;");
    private static final Pattern OPTIONAL_FIELD = Pattern.compile("^\\s+(private|protected|public)?\\s*(final )?Optional<.+> \\w+;");
    private static final Pattern OPTIONAL_PARAM = Pattern.compile("\\w+\\([^)]*\\bOptional<[^>]+> \\w+[,)]");
    private static final Pattern FORBIDDEN_MAIN = Pattern.compile("@Query\\b|nativeQuery|Specification<|@Setter\\b|@Data\\b|@Autowired|new ObjectMapper\\(");
    private static final Pattern FULLY_QUALIFIED = Pattern.compile("\\b(java|javax|jakarta|org|com)\\.[a-z]+\\.[\\w.]*[A-Z]\\w*");
    private static final Pattern DOC_ID = Pattern.compile("\\b(DEC|REQ|ISS|SCR|NFR|AC)-\\d+");
    private static final Pattern REQUEST_RECORD = Pattern.compile("public record (\\w*(?:Request|Params))\\((.*?)\\)\\s*\\{", Pattern.DOTALL);
    private static final Pattern STRING_LENGTH_CHECK = Pattern.compile("@(Size|Pattern|MaxBytes|StorageKey|CustomerPassword)\\b");
    private static final Pattern HANDLER = Pattern.compile("\\n    public ResponseEntity<[^\\n]*?\\w+\\((.*?)\\)\\s*(throws [\\w, ]+)?\\s*\\{", Pattern.DOTALL);

    @Test
    void codeFollowsRules() throws IOException {
        List<String> violations = new ArrayList<>();
        for (Path file : javaFiles(MAIN)) {
            checkLines(file, true, violations);
            checkRequestStrings(file, violations);
            checkHandlerParams(file, violations);
        }
        for (Path file : javaFiles(TEST)) {
            if (!file.endsWith("CodeRulesTest.java")) {
                checkLines(file, false, violations);
            }
        }

        assertThat(violations).as("코드 규칙 위반").isEmpty();
    }

    private static void checkLines(Path file, boolean main, List<String> violations) throws IOException {
        List<String> lines = Files.readAllLines(file);
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            String at = file + ":" + (i + 1) + " ";
            if (DOC_ID.matcher(line).find()) {
                violations.add(at + "설계서 번호를 코드에 쓰지 않는다");
            }
            String code = withoutCommentsAndStrings(line);
            if (code.isBlank() || line.startsWith("package ")) {
                continue;
            }
            if (WILDCARD_IMPORT.matcher(code).find()) {
                violations.add(at + "와일드카드 import 금지");
            }
            if (line.startsWith("import ")) {
                continue;
            }
            if (VAR.matcher(code).find()) {
                violations.add(at + "var 로 타입을 숨기지 않는다");
            }
            if (FULLY_QUALIFIED.matcher(code).find()) {
                violations.add(at + "패키지 경로를 본문에 쓰지 않고 import 한다");
            }
            if (main && (OPTIONAL_FIELD.matcher(code).find() || OPTIONAL_PARAM.matcher(code).find())) {
                violations.add(at + "Optional 은 반환 타입에만 쓴다");
            }
            if (main && FORBIDDEN_MAIN.matcher(code).find()) {
                violations.add(at + "@Query·Specification·@Setter·@Data·@Autowired·new ObjectMapper() 금지");
            }
        }
    }

    /** 요청 DTO 의 String 칸은 길이 상한(@Size 또는 길이를 정하는 검사)을 둔다 */
    private static void checkRequestStrings(Path file, List<String> violations) throws IOException {
        Matcher record = REQUEST_RECORD.matcher(Files.readString(file));
        while (record.find()) {
            for (String param : splitTopLevel(record.group(2))) {
                String p = param.strip();
                if (p.matches("(?s).*\\bString \\w+$") && !STRING_LENGTH_CHECK.matcher(p).find()) {
                    violations.add(file + " " + record.group(1) + " " + p.replaceAll("\\s+", " ") + " : String 칸에 @Size 가 없다");
                }
            }
        }
    }

    /** 컨트롤러 핸들러 매개변수는 하나면 한 줄, 둘 이상이면 한 줄에 하나씩 */
    private static void checkHandlerParams(Path file, List<String> violations) throws IOException {
        if (!file.toString().contains("/controller/")) {
            return;
        }
        Matcher handler = HANDLER.matcher(Files.readString(file));
        while (handler.find()) {
            String params = handler.group(1);
            int count = params.isBlank() ? 0 : splitTopLevel(params).size();
            boolean split = params.contains("\n");
            if (count == 1 && split || count >= 2 && !split) {
                violations.add(file + " " + params.strip().replaceAll("\\s+", " ") + " : 매개변수 하나면 한 줄, 둘 이상이면 한 줄에 하나씩");
            }
        }
    }

    /** 괄호·따옴표 안의 쉼표는 건너뛰고 나눈다 */
    private static List<String> splitTopLevel(String text) {
        List<String> parts = new ArrayList<>();
        int depth = 0;
        boolean quoted = false;
        int start = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '"' && (i == 0 || text.charAt(i - 1) != '\\')) {
                quoted = !quoted;
            } else if (!quoted && (c == '(' || c == '<' || c == '{')) {
                depth++;
            } else if (!quoted && (c == ')' || c == '>' || c == '}')) {
                depth--;
            } else if (!quoted && depth == 0 && c == ',') {
                parts.add(text.substring(start, i));
                start = i + 1;
            }
        }
        parts.add(text.substring(start));
        return parts;
    }

    private static String withoutCommentsAndStrings(String line) {
        String trimmed = line.strip();
        if (trimmed.startsWith("//") || trimmed.startsWith("*") || trimmed.startsWith("/*")) {
            return "";
        }
        String code = line.replaceAll("\"(\\\\.|[^\"\\\\])*\"", "\"\"");
        int comment = code.indexOf("//");
        return comment < 0 ? code : code.substring(0, comment);
    }

    private static List<Path> javaFiles(Path root) throws IOException {
        try (Stream<Path> files = Files.walk(root)) {
            return files.filter(path -> path.toString().endsWith(".java")).toList();
        }
    }
}
