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

/** ADR-007: the ledger is not thread-safe and its work is small, so no parallel streams. */
class NoParallelStreamsTest {

    private static final Pattern PARALLEL = Pattern.compile("\\.parallelStream\\s*\\(|\\.parallel\\s*\\(");

    @Test
    void mainCodeUsesNoParallelStreams() throws IOException {
        Path root = Path.of(System.getProperty("finflow.main.dir", "src/main/java"));
        List<String> findings = new ArrayList<>();
        try (Stream<Path> files = Files.walk(root)) {
            for (Path file : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                PARALLEL.matcher(Files.readString(file, StandardCharsets.UTF_8)).results()
                        .forEach(match -> findings.add(root.relativize(file) + ": " + match.group()));
            }
        }
        assertThat(findings).isEmpty();
    }
}
