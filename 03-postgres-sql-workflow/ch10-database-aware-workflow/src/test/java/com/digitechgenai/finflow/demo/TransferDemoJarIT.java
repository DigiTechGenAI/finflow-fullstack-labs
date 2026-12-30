package com.digitechgenai.finflow.demo;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.jar.JarFile;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Runs Chapter 7's TransferDemo from the packaged jar, in a separate process. Since Chapter 10 the jar's main
 * class is the finflow tool (FinflowJarIT), so the demo is started by name with -cp. Failsafe runs this class in
 * the integration-test phase, after package has built the jar; surefire's test phase comes before it.
 */
class TransferDemoJarIT {

    private static final Path JAR = Path.of(System.getProperty("finflow.jar", "target/missing.jar"));

    private record Run(int exitCode, String out, String err) {
    }

    private static Run javaJar(Path workDir, String... args) throws IOException, InterruptedException {
        List<String> command = new ArrayList<>(List.of(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-cp", JAR.toAbsolutePath().toString(),
                "com.digitechgenai.finflow.demo.TransferDemo"));
        command.addAll(List.of(args));
        Path out = workDir.resolve("out.txt");
        Path err = workDir.resolve("err.txt");
        ProcessBuilder builder = new ProcessBuilder(command).directory(workDir.toFile())
                .redirectOutput(out.toFile()).redirectError(err.toFile());
        // The child inherits this JVM's environment. JAVA_TOOL_OPTIONS makes every JVM print "Picked up ..."
        // on stderr, so a machine that sets it would change the output under test.
        builder.environment().remove("JAVA_TOOL_OPTIONS");
        Process process = builder.start();
        if (!process.waitFor(60, TimeUnit.SECONDS)) {
            process.destroyForcibly();
            throw new AssertionError("java did not finish within 60 seconds");
        }
        return new Run(process.exitValue(), Files.readString(out, StandardCharsets.UTF_8),
                Files.readString(err, StandardCharsets.UTF_8));
    }

    @Test
    void theJarNamesTheFinflowToolAsItsMainClassAndItsLibrariesInLib() throws IOException {
        assertThat(JAR).as("built by the package phase").exists();
        try (JarFile jar = new JarFile(JAR.toFile())) {
            var attributes = jar.getManifest().getMainAttributes();
            assertThat(attributes.getValue("Main-Class")).isEqualTo("com.digitechgenai.finflow.cli.FinflowCli");
            assertThat(attributes.getValue("Class-Path")).contains("lib/HikariCP-7.1.0.jar", "lib/postgresql-42.7.14.jar");
        }
    }

    @Test
    void runsTheSampleTransfersAndExitsWithZero(@TempDir Path workDir) throws Exception {
        Run run = javaJar(workDir, Path.of("data/opening-balances.csv").toAbsolutePath().toString(),
                Path.of("data/transfers.txt").toAbsolutePath().toString());

        assertThat(run.exitCode()).isZero();
        assertThat(run.out().lines()).hasSize(7)
                .startsWith("25.00 USD FF00ASHA0001 -> FF00BEN00001: done")
                .endsWith("Ledger reconciles: 2 entries");
    }

    @Test
    void withoutArgumentsPrintsUsageAndExitsWith64(@TempDir Path workDir) throws Exception {
        Run run = javaJar(workDir);

        assertThat(run.exitCode()).isEqualTo(64);
        assertThat(run.err()).startsWith("Usage: TransferDemo <opening-balances.csv> <transfers.txt>");
        assertThat(run.out()).isEmpty();
    }

    @Test
    void aBrokenBalancesFileEndsWithExitCodeTwo(@TempDir Path workDir) throws Exception {
        Path balances = Files.writeString(workDir.resolve("balances.csv"),
                "account_id,account_number,currency,opening_balance\nnot-a-uuid,FF00ASHA0001,USD,100.00\n");
        Path transfers = Files.writeString(workDir.resolve("transfers.txt"), "");

        Run run = javaJar(workDir, balances.toString(), transfers.toString());

        assertThat(run.exitCode()).isEqualTo(2);
        assertThat(run.out().lines())
                .containsExactly("Could not import opening balances: Line 2: Not an account ID: not-a-uuid");
    }
}
