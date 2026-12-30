package com.digitechgenai.finflow.starter;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/** STARTER: runs the packaged jar, "like a user would". */
class TransferDemoJarTest {

    @Test
    void theJarRunsWithoutArgumentsAndPrintsUsage() throws Exception {
        Path jar = Path.of("target/finflow-ch09-starter-9.0.0.jar");
        Process process = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-jar", jar.toString()).start();
        assertThat(process.waitFor(60, TimeUnit.SECONDS)).isTrue();
        assertThat(process.exitValue()).isEqualTo(64);
    }
}
