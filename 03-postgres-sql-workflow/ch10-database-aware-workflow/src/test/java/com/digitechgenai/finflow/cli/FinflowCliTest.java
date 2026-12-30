package com.digitechgenai.finflow.cli;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Wrong usage is caught before any connection is attempted, so these need no database. */
class FinflowCliTest {

    @ParameterizedTest(name = "[{0}] -> {1}")
    @CsvSource(delimiter = '|', textBlock = """
            ''                                              | No command given.
            deposit                                         | Unknown command: deposit
            migrate --force                                 | migrate takes only --seed.
            transfer FF00ASHA0001 FF00BENC0001 25.00        | transfer needs <from-account> <to-account> <amount> <currency> [--id <uuid>].
            transfer FF00ASHA0001 FF00BENC0001 25.00 USD --id 42 | Not a UUID: 42
            statement                                       | statement needs an account number.
            statement FF00ASHA0001 --limit 0                | --limit must be a number from 1 to 500.
            statement FF00ASHA0001 --limit                  | --limit needs a value.
            reconcile now                                   | reconcile takes no arguments.
            """)
    void wrongUsageExitsWith64AndSaysWhatIsWrong(String commandLine, String message) {
        String[] args = commandLine.isBlank() ? new String[0] : commandLine.split(" ");
        var err = new ByteArrayOutputStream();

        int code = FinflowCli.run(args, Map.of(), new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new PrintStream(err, true, StandardCharsets.UTF_8), Clock.systemUTC());

        assertThat(code).isEqualTo(64);
        assertThat(err.toString(StandardCharsets.UTF_8).lines().findFirst()).hasValue(message);
    }
}
