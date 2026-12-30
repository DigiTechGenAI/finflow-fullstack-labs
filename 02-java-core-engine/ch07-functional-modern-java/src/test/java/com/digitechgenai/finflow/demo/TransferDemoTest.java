package com.digitechgenai.finflow.demo;

import org.junit.jupiter.api.Test;

import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class TransferDemoTest {

    @Test
    void reportsEveryOutcomeWithoutRevealingBalances() throws Exception {
        TransferDemo.Result result;
        try (var balances = Files.newBufferedReader(Path.of("data/opening-balances.csv"), StandardCharsets.UTF_8)) {
            result = TransferDemo.run(balances, Files.readAllLines(Path.of("data/transfers.txt")));
        }
        assertThat(result.exitCode()).isZero();
        assertThat(result.output()).isEqualTo("""
                25.00 USD FF00ASHA0001 -> FF00BEN00001: done
                500.00 USD FF00BEN00001 -> FF00ASHA0001: refused: insufficient-funds
                5.00 USD FF00ASHA0001 -> FF00ASHA0002: refused: currency-mismatch
                5.00 USD FF00ASHA0001 -> FF00ASHA0001: refused: same-account-transfer
                5.00 USD FF00ASHA0001 -> unknown account: not found: account-not-found
                0.001 USD FF00ASHA0001 -> FF00BEN00001: invalid amount: Amount 0.001 has more than 2 decimal places for USD
                Ledger reconciles: 2 entries
                """);
        assertThat(result.output()).doesNotContain("75.00", "45.00");
    }

    @Test
    void aBadImportEndsWithExitCodeTwoAndAMessage() {
        var result = TransferDemo.run(new StringReader("not,a,header\n"), List.of());
        assertThat(result.exitCode()).isEqualTo(2);
        assertThat(result.output()).startsWith("Could not import opening balances: Line 1: expected the header");
    }

    @Test
    void anUnexpectedProblemIsNotSwallowed() {
        var balances = new StringReader("account_id,account_number,currency,opening_balance\n");
        assertThatIllegalArgumentException()
                .isThrownBy(() -> TransferDemo.run(balances, List.of("teleport 100.00 USD")))
                .withMessage("Not a script line: teleport 100.00 USD");
    }
}
