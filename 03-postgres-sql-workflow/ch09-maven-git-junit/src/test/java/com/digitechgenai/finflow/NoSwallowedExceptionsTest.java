package com.digitechgenai.finflow;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/** ADR-006: exceptions are handled where something can be done about them, and never hidden. */
class NoSwallowedExceptionsTest {

    private static final Pattern COMMENTS_AND_STRINGS =
            Pattern.compile("/\\*.*?\\*/|//[^\\n]*|\"\"\"(?s:.*?)\"\"\"|\"(?:\\\\.|[^\"\\\\\\n])*\"", Pattern.DOTALL);
    private static final Pattern FORBIDDEN = Pattern.compile(
            "catch\\s*\\(\\s*(Exception|Throwable|RuntimeException)\\s+\\w+\\s*\\)"
                    + "|printStackTrace\\s*\\("
                    + "|catch\\s*\\([^)]*\\)\\s*\\{\\s*}");

    @Test
    void mainCodeNeitherSwallowsNorPrintsStackTraces() throws IOException {
        Path root = Path.of(System.getProperty("finflow.main.dir", "src/main/java"));
        List<String> findings = new ArrayList<>();
        try (Stream<Path> files = Files.walk(root)) {
            for (Path file : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                String code = COMMENTS_AND_STRINGS.matcher(Files.readString(file, StandardCharsets.UTF_8)).replaceAll(" ");
                FORBIDDEN.matcher(code).results()
                        .forEach(match -> findings.add(root.relativize(file) + ": " + match.group()));
            }
        }
        assertThat(findings).isEmpty();
    }
}
