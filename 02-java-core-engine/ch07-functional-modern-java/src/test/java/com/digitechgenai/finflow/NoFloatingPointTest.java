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

/** ADR-005: no binary floating point anywhere in FinFlow's main code, not only in Money. */
class NoFloatingPointTest {

    private static final Pattern COMMENTS_AND_STRINGS =
            Pattern.compile("/\\*.*?\\*/|//[^\\n]*|\"\"\"(?s:.*?)\"\"\"|\"(?:\\\\.|[^\"\\\\\\n])*\"", Pattern.DOTALL);
    private static final Pattern FLOATING_POINT = Pattern.compile("\\b(double|float|Double|Float)\\b");

    @Test
    void mainCodeUsesNoDoubleOrFloat() throws IOException {
        Path root = Path.of(System.getProperty("finflow.main.dir", "src/main/java"));
        List<String> findings = new ArrayList<>();
        try (Stream<Path> files = Files.walk(root)) {
            for (Path file : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                String code = COMMENTS_AND_STRINGS.matcher(Files.readString(file, StandardCharsets.UTF_8)).replaceAll(" ");
                FLOATING_POINT.matcher(code).results()
                        .forEach(match -> findings.add(root.relativize(file) + ": " + match.group()));
            }
        }
        assertThat(findings).isEmpty();
    }
}
