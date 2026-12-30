package com.digitechgenai.finflow.cli;

import com.digitechgenai.finflow.account.domain.Account;
import com.digitechgenai.finflow.account.persistence.JdbcAccountRepository;
import com.digitechgenai.finflow.config.DatabaseSettings;
import com.digitechgenai.finflow.config.InvalidSettingsException;
import com.digitechgenai.finflow.ledger.persistence.JdbcLedgerRepository;
import com.digitechgenai.finflow.persistence.DataAccessException;
import com.digitechgenai.finflow.persistence.Database;
import com.digitechgenai.finflow.persistence.Migrations;
import com.digitechgenai.finflow.persistence.Transactions;
import com.digitechgenai.finflow.shared.money.InvalidMoneyException;
import com.digitechgenai.finflow.shared.money.Money;
import com.digitechgenai.finflow.transfer.application.JdbcTransferService;
import com.digitechgenai.finflow.transfer.domain.TransferOutcome;
import com.digitechgenai.finflow.transfer.domain.TransferRequest;
import com.zaxxer.hikari.HikariDataSource;
import com.zaxxer.hikari.pool.HikariPool;
import org.flywaydb.core.api.FlywayException;

import javax.sql.DataSource;
import java.io.PrintStream;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * FinFlow's command-line tool, milestone M3: the core engine on PostgreSQL. Educational simulation: no real
 * money moves. Exit codes: 0 done, 2 refused or not reconciled, 64 wrong usage or settings, 1 failure.
 */
public final class FinflowCli {

    static final int OK = 0;
    static final int FAILURE = 1;
    static final int REFUSED = 2;
    static final int USAGE = 64;

    static final String USAGE_TEXT = """
            Usage: finflow <command> [arguments]
              migrate [--seed]                                  create or upgrade the schema; --seed adds demo data
              transfer <from-account> <to-account> <amount> <currency> [--id <transfer-uuid>]
              statement <account-number> [--limit <n>] [--before <entry-uuid>]
              reconcile                                         check that balances and entries agree
            Settings: FINFLOW_DB_URL (default %s), FINFLOW_DB_USER (default %s),
                      FINFLOW_DB_PASSWORD (required)""".formatted(DatabaseSettings.DEFAULT_URL, DatabaseSettings.DEFAULT_USER);

    private final PrintStream out;
    private final PrintStream err;
    private final Clock clock;

    private FinflowCli(PrintStream out, PrintStream err, Clock clock) {
        this.out = out;
        this.err = err;
        this.clock = clock;
    }

    public static void main(String[] args) {
        System.exit(run(args, System.getenv(), System.out, System.err, Clock.systemUTC()));
    }

    /** Everything main does, without System.exit, so that tests can call it. */
    public static int run(String[] args, Map<String, String> environment, PrintStream out, PrintStream err, Clock clock) {
        Command command;
        try {
            command = Command.parse(List.of(args));
        } catch (IllegalArgumentException wrongUsage) {
            err.println(wrongUsage.getMessage());
            err.println(USAGE_TEXT);
            return USAGE;
        }
        DatabaseSettings settings;
        try {
            settings = DatabaseSettings.fromEnvironment(environment);
        } catch (InvalidSettingsException missing) {
            err.println(missing.getMessage());
            return USAGE;
        }
        // Two connections: Flyway's migrate holds two at once (with a pool of one, it timed out waiting for the second).
        try (HikariDataSource dataSource = Database.connect(settings, 2, Duration.ofSeconds(5))) {
            return new FinflowCli(out, err, clock).execute(command, dataSource);
        } catch (HikariPool.PoolInitializationException unreachable) {
            // The message names the URL and the user, never the password.
            err.println("Could not connect to the database at " + settings.url() + " as " + settings.user() + ": "
                    + rootMessage(unreachable));
            return FAILURE;
        } catch (FlywayException migrationFailed) {
            err.println("Migration failed: " + migrationFailed.getMessage());
            return FAILURE;
        } catch (DataAccessException databaseFailed) {
            err.println(databaseFailed.getMessage());
            return FAILURE;
        }
    }

    private int execute(Command command, DataSource dataSource) {
        try {
            return switch (command) {
                case Command.Migrate migrate -> migrate(dataSource, migrate.seed());
                case Command.Transfer transfer -> transfer(dataSource, transfer);
                case Command.Statement statement -> statement(dataSource, statement);
                case Command.Reconcile reconcile -> reconcile(dataSource);
            };
        } catch (SQLException failure) {
            throw new DataAccessException(command.name() + " failed", failure);
        }
    }

    private int migrate(DataSource dataSource, boolean seed) {
        Migrations.Report report = Migrations.migrate(dataSource, seed);
        out.println("Migrations applied: " + report.migrationsExecuted() + ". Schema version: " + report.schemaVersion() + ".");
        if (seed) {
            out.println("Demo data is loaded (fictional accounts FF00ASHA0001, FF00ASHA0002, FF00BENC0001).");
        }
        return OK;
    }

    private int transfer(DataSource dataSource, Command.Transfer command) throws SQLException {
        Money amount;
        try {
            amount = Money.of(command.amount(), command.currency());
        } catch (InvalidMoneyException invalid) {
            err.println("Invalid amount: " + invalid.getMessage());
            return REFUSED;
        }
        JdbcAccountRepository accounts = new JdbcAccountRepository();
        Optional<Account> from = Transactions.inTransaction(dataSource, c -> accounts.findByNumber(c, command.from()));
        Optional<Account> to = Transactions.inTransaction(dataSource, c -> accounts.findByNumber(c, command.to()));
        for (var missing : List.of(from.isEmpty() ? command.from() : "", to.isEmpty() ? command.to() : "")) {
            if (!missing.isEmpty()) {
                err.println("Account " + missing + " was not found.");
            }
        }
        if (from.isEmpty() || to.isEmpty()) {
            return REFUSED;
        }
        UUID transferId = command.id().orElseGet(UUID::randomUUID);
        TransferOutcome outcome = new JdbcTransferService(dataSource, clock)
                .transfer(transferId, new TransferRequest(from.get().id(), to.get().id(), amount));
        String prefix = "Transfer " + transferId + ": " + amount.toPlainString() + " " + amount.currency() + " "
                + command.from() + " -> " + command.to() + ": ";
        return switch (outcome) {
            case TransferOutcome.Completed completed -> {
                out.println(prefix + "done");
                yield OK;
            }
            case TransferOutcome.Refused refused -> {
                out.println(prefix + "refused (" + refused.code() + ")");
                yield REFUSED;
            }
            case TransferOutcome.NotFound notFound -> {
                out.println(prefix + "not found (" + notFound.code() + ")");
                yield REFUSED;
            }
            case TransferOutcome.Invalid invalid -> {
                out.println(prefix + "invalid (" + invalid.message() + ")");
                yield REFUSED;
            }
        };
    }

    private int statement(DataSource dataSource, Command.Statement command) throws SQLException {
        JdbcAccountRepository accounts = new JdbcAccountRepository();
        JdbcLedgerRepository ledger = new JdbcLedgerRepository();
        Optional<Account> account = Transactions.inTransaction(dataSource, c -> accounts.findByNumber(c, command.account()));
        if (account.isEmpty()) {
            err.println("Account " + command.account() + " was not found.");
            return REFUSED;
        }
        var page = Transactions.inTransaction(dataSource,
                c -> ledger.statement(c, account.get().id(), command.limit(), command.before()));
        out.println("Statement for " + command.account() + " (" + account.get().currency() + "), balance "
                + account.get().balance().toPlainString());
        if (page.lines().isEmpty()) {
            out.println("No entries.");
        }
        for (var line : page.lines()) {
            out.printf("%s  %-6s  %12s %s  transfer %s  entry %s%n", line.at(), line.direction(),
                    line.amount().toPlainString(), line.amount().currency(), line.transferId(), line.entryId());
        }
        page.nextBefore().ifPresent(cursor -> out.println("More: --before " + cursor));
        return OK;
    }

    private int reconcile(DataSource dataSource) throws SQLException {
        var problems = Transactions.inTransaction(dataSource, new JdbcLedgerRepository()::reconcile);
        if (problems.isEmpty()) {
            out.println("Ledger reconciles.");
            return OK;
        }
        for (var problem : problems) {
            out.println(problem.problem() + " " + problem.subject() + ": " + problem.detail());
        }
        out.println("Ledger does not reconcile: " + problems.size() + " problem(s).");
        return REFUSED;
    }

    private static String rootMessage(Throwable failure) {
        Throwable root = failure;
        while (root.getCause() != null) {
            root = root.getCause();
        }
        return root.getMessage();
    }

    /** A parsed command line. Parsing fails with IllegalArgumentException, whose message says what is wrong. */
    sealed interface Command {

        String name();

        record Migrate(boolean seed) implements Command {
            public String name() {
                return "migrate";
            }
        }

        record Transfer(String from, String to, String amount, String currency, Optional<UUID> id) implements Command {
            public String name() {
                return "transfer";
            }
        }

        record Statement(String account, int limit, Optional<UUID> before) implements Command {
            public String name() {
                return "statement";
            }
        }

        record Reconcile() implements Command {
            public String name() {
                return "reconcile";
            }
        }

        static Command parse(List<String> args) {
            if (args.isEmpty()) {
                throw new IllegalArgumentException("No command given.");
            }
            List<String> rest = args.subList(1, args.size());
            return switch (args.getFirst()) {
                case "migrate" -> {
                    if (rest.isEmpty()) {
                        yield new Migrate(false);
                    }
                    if (rest.equals(List.of("--seed"))) {
                        yield new Migrate(true);
                    }
                    throw new IllegalArgumentException("migrate takes only --seed.");
                }
                case "transfer" -> {
                    if (rest.size() == 4) {
                        yield new Transfer(rest.get(0), rest.get(1), rest.get(2), rest.get(3), Optional.empty());
                    }
                    if (rest.size() == 6 && rest.get(4).equals("--id")) {
                        yield new Transfer(rest.get(0), rest.get(1), rest.get(2), rest.get(3), Optional.of(uuid(rest.get(5))));
                    }
                    throw new IllegalArgumentException("transfer needs <from-account> <to-account> <amount> <currency> [--id <uuid>].");
                }
                case "statement" -> parseStatement(rest);
                case "reconcile" -> {
                    if (!rest.isEmpty()) {
                        throw new IllegalArgumentException("reconcile takes no arguments.");
                    }
                    yield new Reconcile();
                }
                default -> throw new IllegalArgumentException("Unknown command: " + args.getFirst());
            };
        }

        private static Statement parseStatement(List<String> rest) {
            if (rest.isEmpty()) {
                throw new IllegalArgumentException("statement needs an account number.");
            }
            int limit = 20;
            Optional<UUID> before = Optional.empty();
            for (int i = 1; i < rest.size(); i += 2) {
                if (i + 1 >= rest.size()) {
                    throw new IllegalArgumentException(rest.get(i) + " needs a value.");
                }
                String value = rest.get(i + 1);
                switch (rest.get(i)) {
                    case "--limit" -> {
                        try {
                            limit = Integer.parseInt(value);
                        } catch (NumberFormatException notANumber) {
                            throw new IllegalArgumentException("--limit must be a number from 1 to 500.");
                        }
                        if (limit < 1 || limit > 500) {
                            throw new IllegalArgumentException("--limit must be a number from 1 to 500.");
                        }
                    }
                    case "--before" -> before = Optional.of(uuid(value));
                    default -> throw new IllegalArgumentException("Unknown option: " + rest.get(i));
                }
            }
            return new Statement(rest.getFirst(), limit, before);
        }

        private static UUID uuid(String text) {
            try {
                return UUID.fromString(text);
            } catch (IllegalArgumentException notAUuid) {
                throw new IllegalArgumentException("Not a UUID: " + text);
            }
        }
    }
}
