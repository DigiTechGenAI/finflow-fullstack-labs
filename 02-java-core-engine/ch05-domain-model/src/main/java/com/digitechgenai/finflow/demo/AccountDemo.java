package com.digitechgenai.finflow.demo;

import com.digitechgenai.finflow.account.domain.Account;
import com.digitechgenai.finflow.account.domain.AccountId;
import com.digitechgenai.finflow.shared.money.Money;

import java.util.List;
import java.util.UUID;

/**
 * A command-line walk through an account's rules. Educational simulation: no money moves anywhere.
 *
 * <p>Run it with {@code java -cp target/classes com.digitechgenai.finflow.demo.AccountDemo} after
 * {@code ./mvnw compile}.
 */
public final class AccountDemo {

    /** One step of the demo. */
    enum Kind { CREDIT, DEBIT, FREEZE }

    record Step(Kind kind, String amount) {
    }

    private static final List<Step> STEPS = List.of(
            new Step(Kind.CREDIT, "0.10"),
            new Step(Kind.CREDIT, "0.20"),
            new Step(Kind.DEBIT, "250.00"),
            new Step(Kind.FREEZE, null),
            new Step(Kind.CREDIT, "5.00"));

    private AccountDemo() {
    }

    public static void main(String[] args) {
        System.out.print(run());
    }

    /** Runs the steps on a fresh account and returns what main prints. */
    public static String run() {
        var account = new Account(
                new AccountId(UUID.fromString("a0000000-0000-0000-0000-000000000001")),
                "FF00ASHA0001",
                Money.of("100.00", "USD"));

        var lines = new StringBuilder();
        for (Step step : STEPS) {
            String outcome;
            try {
                outcome = switch (step.kind()) {
                    case CREDIT -> {
                        account.credit(Money.of(step.amount(), "USD"));
                        yield "ok        balance " + show(account.balance());
                    }
                    case DEBIT -> {
                        account.debit(Money.of(step.amount(), "USD"));
                        yield "ok        balance " + show(account.balance());
                    }
                    case FREEZE -> account.freeze() ? "ok        status " + account.status() : "no change";
                };
            } catch (IllegalStateException | IllegalArgumentException refused) {
                outcome = "refused   " + refused.getMessage();
            }
            String label = step.kind().name().toLowerCase();
            String amount = step.amount() == null ? "" : step.amount() + " USD";
            lines.append("  %-7s %11s  %s\n".formatted(label, amount, outcome));
        }

        return """
                FinFlow account %s (%s), educational simulation
                %s\
                Final balance: %s, status %s
                """.formatted(account.accountNumber(), account.currency(), lines,
                show(account.balance()), account.status());
    }

    private static String show(Money money) {
        return money.toPlainString() + " " + money.currency();
    }
}
