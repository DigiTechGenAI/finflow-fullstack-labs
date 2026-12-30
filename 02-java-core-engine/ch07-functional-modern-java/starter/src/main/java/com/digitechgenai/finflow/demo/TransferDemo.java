package com.digitechgenai.finflow.demo;

import com.digitechgenai.finflow.account.domain.Account;
import com.digitechgenai.finflow.account.domain.AccountId;
import com.digitechgenai.finflow.account.importer.OpeningBalanceImport;
import com.digitechgenai.finflow.account.importer.OpeningBalanceImportException;
import com.digitechgenai.finflow.ledger.application.InMemoryLedger;
import com.digitechgenai.finflow.shared.money.InvalidMoneyException;
import com.digitechgenai.finflow.shared.money.Money;
import com.digitechgenai.finflow.transfer.domain.TransferOutcome;
import com.digitechgenai.finflow.transfer.domain.TransferRequest;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The boundary of a small command-line program: this is the one place where outcomes and exceptions become
 * messages and an exit code. Educational simulation: no money moves anywhere.
 *
 * <p>{@code java -cp target/classes com.digitechgenai.finflow.demo.TransferDemo data/opening-balances.csv data/transfers.txt}
 */
public final class TransferDemo {

    public record Result(int exitCode, String output) {
    }

    static final int EXIT_IMPORT_FAILED = 2;

    private TransferDemo() {
    }

    public static void main(String[] args) throws IOException {
        if (args.length != 2) {
            System.err.println("Usage: TransferDemo <opening-balances.csv> <transfers.txt>");
            System.exit(64);
        }
        List<String> script = Files.readAllLines(Path.of(args[1]), StandardCharsets.UTF_8);
        Result result;
        try (Reader balances = Files.newBufferedReader(Path.of(args[0]), StandardCharsets.UTF_8)) {
            result = run(balances, script);
        }
        System.out.print(result.output());
        if (result.exitCode() != 0) {
            System.exit(result.exitCode());
        }
    }

    /**
     * Opens the accounts and runs each script line, {@code transfer <from-id> <to-id> <amount> <currency>}.
     * Refusals are normal outcomes and are reported. Anything unexpected, including a malformed script
     * line, is not caught here: it ends the program with its stack trace.
     */
    public static Result run(Reader openingBalances, List<String> script) {
        var ledger = new InMemoryLedger(Clock.systemUTC());
        Map<String, String> numberById = new HashMap<>();
        try {
            List<Account> accounts = OpeningBalanceImport.read(openingBalances);
            ledger.openAll(accounts);
            for (Account account : accounts) {
                numberById.put(account.id().toString(), account.accountNumber());
            }
        } catch (OpeningBalanceImportException | IOException failed) {
            return new Result(EXIT_IMPORT_FAILED, "Could not import opening balances: " + failed.getMessage() + "\n");
        }

        var output = new StringBuilder();
        for (String line : script) {
            if (line.isBlank() || line.startsWith("#")) {
                continue;
            }
            String[] words = line.trim().split("\\s+");
            if (words.length != 5 || !words[0].equals("transfer")) {
                throw new IllegalArgumentException("Not a script line: " + line);
            }
            String route = words[3] + " " + words[4] + " "
                    + numberById.getOrDefault(words[1], "unknown account") + " -> "
                    + numberById.getOrDefault(words[2], "unknown account");
            Money amount;
            try {
                amount = Money.of(words[3], words[4]);
            } catch (InvalidMoneyException invalid) {
                output.append(route).append(": invalid amount: ").append(invalid.getMessage()).append('\n');
                continue;
            }
            var request = new TransferRequest(AccountId.parse(words[1]), AccountId.parse(words[2]), amount);
            TransferOutcome result = ledger.attempt(request);
            String outcome = "error";
            if (result instanceof TransferOutcome.Completed) {
                outcome = "done";
            } else if (result instanceof TransferOutcome.Refused refused) {
                outcome = "refused: " + refused.code();
            } else if (result instanceof TransferOutcome.Invalid invalid) {
                outcome = "invalid amount: " + invalid.message();
            }
            output.append(route).append(": ").append(outcome).append('\n');
        }
        List<String> problems = ledger.reconcile();
        output.append(problems.isEmpty()
                ? "Ledger reconciles: " + ledger.entries().size() + " entries\n"
                : "Ledger does NOT reconcile: " + problems + "\n");
        return new Result(0, output.toString());
    }
}
