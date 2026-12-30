package com.digitechgenai.finflow.ledger.application;

import com.digitechgenai.finflow.account.domain.Account;
import com.digitechgenai.finflow.account.domain.AccountId;
import com.digitechgenai.finflow.account.domain.AccountNotFoundException;
import com.digitechgenai.finflow.ledger.domain.EntryDirection;
import com.digitechgenai.finflow.ledger.domain.LedgerEntry;
import com.digitechgenai.finflow.shared.collect.Page;
import com.digitechgenai.finflow.shared.error.BusinessRuleViolationException;
import com.digitechgenai.finflow.shared.error.ResourceNotFoundException;
import com.digitechgenai.finflow.shared.money.InvalidMoneyException;
import com.digitechgenai.finflow.shared.money.Money;
import com.digitechgenai.finflow.transfer.domain.SameAccountTransferException;
import com.digitechgenai.finflow.transfer.domain.TransferOutcome;
import com.digitechgenai.finflow.transfer.domain.TransferRequest;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Accounts and their ledger, in memory. Educational simulation; not thread-safe. Chapter 12 keeps the
 * same data in PostgreSQL, where a database transaction makes a transfer all-or-nothing.
 */
public final class InMemoryLedger {

    private final Map<AccountId, Account> accounts = new HashMap<>();
    private final List<LedgerEntry> entries = new ArrayList<>();
    private final List<TransferOutcome> journal = new ArrayList<>();
    private final Clock clock;

    public InMemoryLedger(Clock clock) {
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    public void open(Account account) {
        Objects.requireNonNull(account, "account");
        if (accounts.putIfAbsent(account.id(), account) != null) {
            throw new IllegalArgumentException("Account " + account.id() + " is already open");
        }
    }

    public void openAll(Collection<? extends Account> newAccounts) {
        for (Account account : newAccounts) {
            open(account);
        }
    }

    public Account account(AccountId id) {
        Account account = accounts.get(Objects.requireNonNull(id, "id"));
        if (account == null) {
            throw new AccountNotFoundException(id.value());
        }
        return account;
    }

    /**
     * Moves money between two accounts and records one debit and one credit entry. Either everything
     * happens or nothing does: every rule is checked before anything changes, because plain Java
     * objects have no rollback.
     *
     * @return the new transfer's ID
     */
    public UUID transfer(AccountId sourceId, AccountId destinationId, Money amount) {
        Objects.requireNonNull(sourceId, "sourceId");
        Objects.requireNonNull(destinationId, "destinationId");
        Objects.requireNonNull(amount, "amount");
        if (!amount.isPositive()) {
            throw new InvalidMoneyException("Transfer amount must be greater than zero");
        }
        if (sourceId.equals(destinationId)) {
            throw new SameAccountTransferException();
        }
        Account source = account(sourceId);
        Account destination = account(destinationId);
        source.checkDebit(amount);
        destination.checkCredit(amount);

        // Nothing below can fail for a business reason: the checks above have passed.
        source.debit(amount);
        destination.credit(amount);
        UUID transferId = UUID.randomUUID();
        var now = clock.instant();
        entries.add(new LedgerEntry(entries.size() + 1L, transferId, sourceId, EntryDirection.DEBIT, amount, now));
        entries.add(new LedgerEntry(entries.size() + 1L, transferId, destinationId, EntryDirection.CREDIT, amount, now));
        return transferId;
    }

    /**
     * Attempts a transfer and returns what happened instead of throwing for business outcomes. Every
     * attempt is recorded in the journal. Programming errors (a null request) are still thrown.
     */
    public TransferOutcome attempt(TransferRequest request) {
        Objects.requireNonNull(request, "request");
        TransferOutcome outcome;
        try {
            UUID transferId = transfer(request.source(), request.destination(), request.amount());
            outcome = new TransferOutcome.Completed(request, transferId, entries.getLast().createdAt());
        } catch (BusinessRuleViolationException refused) {
            outcome = new TransferOutcome.Refused(request, refused.code());
        } catch (ResourceNotFoundException notFound) {
            outcome = new TransferOutcome.Refused(request, notFound.code());   // STARTER: "it was refused, wasn't it?"
        } catch (InvalidMoneyException invalid) {
            outcome = new TransferOutcome.Invalid(request, invalid.getMessage());
        }
        journal.add(outcome);
        return outcome;
    }

    /** A snapshot of every attempt made through {@link #attempt}, oldest first. */
    public List<TransferOutcome> journal() {
        return List.copyOf(journal);
    }

    /** A snapshot of every entry, oldest first. Later transfers do not change it, and it cannot be modified. */
    public List<LedgerEntry> entries() {
        return List.copyOf(entries);
    }

    /** One page of an account's entries, newest first. Pass the previous page's {@code nextCursor}, or null. */
    public Page<LedgerEntry> history(AccountId accountId, String cursor, int size) {
        account(accountId);
        Page.checkSize(size);
        int start = cursor == null ? entries.size() - 1 : decode(cursor) - 1;

        List<LedgerEntry> items = new ArrayList<>(size);
        int index = start;
        while (index >= 0 && items.size() < size) {
            LedgerEntry entry = entries.get(index);
            if (entry.accountId().equals(accountId)) {
                items.add(entry);
            }
            index--;
        }
        boolean more = false;
        for (int i = index; i >= 0 && !more; i--) {
            more = entries.get(i).accountId().equals(accountId);
        }
        String next = more ? encode(items.getLast().sequence() - 1) : null;
        return new Page<>(items, next);
    }

    public Page<LedgerEntry> history(AccountId accountId, String cursor) {
        return history(accountId, cursor, Page.DEFAULT_SIZE);
    }

    /**
     * Checks the ledger against the balances: for every account, opening balance + credits - debits must
     * equal the balance, and every transfer's debits must equal its credits.
     *
     * @return a description of each problem found; empty when everything agrees
     */
    public List<String> reconcile() {
        Map<AccountId, Money> expected = new HashMap<>();
        for (Account account : accounts.values()) {
            expected.put(account.id(), account.openingBalance());
        }
        Map<UUID, Money> debits = new HashMap<>();
        Map<UUID, Money> credits = new HashMap<>();
        for (LedgerEntry entry : entries) {
            Money current = expected.get(entry.accountId());
            Map<UUID, Money> side = entry.direction() == EntryDirection.DEBIT ? debits : credits;
            Money sideTotal = side.get(entry.transferId());
            side.put(entry.transferId(), sideTotal == null ? entry.amount() : sideTotal.plus(entry.amount()));
            expected.put(entry.accountId(), switch (entry.direction()) {
                case DEBIT -> current.minus(entry.amount());
                case CREDIT -> current.plus(entry.amount());
            });
        }

        List<String> problems = new ArrayList<>();
        for (Account account : accounts.values()) {
            if (!expected.get(account.id()).equals(account.balance())) {
                problems.add("Account " + account.id() + ": balance does not match its ledger entries");
            }
        }
        for (Map.Entry<UUID, Money> debit : debits.entrySet()) {
            if (!debit.getValue().equals(credits.get(debit.getKey()))) {
                problems.add("Transfer " + debit.getKey() + ": debits and credits differ");
            }
        }
        return problems;
    }

    private static String encode(long sequence) {
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(("seq|" + sequence).getBytes(StandardCharsets.US_ASCII));
    }

    /** @return the sequence number the cursor names; history continues just before it */
    private int decode(String cursor) {
        try {
            String text = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.US_ASCII);
            if (!text.startsWith("seq|")) {
                throw new InvalidHistoryCursorException();
            }
            int sequence = Integer.parseInt(text.substring(4));
            if (sequence < 1 || sequence > entries.size()) {
                throw new InvalidHistoryCursorException();
            }
            return sequence;
        } catch (IllegalArgumentException notBase64OrNotANumber) {
            // NumberFormatException and Base64's own errors are IllegalArgumentExceptions too.
            if (notBase64OrNotANumber instanceof InvalidHistoryCursorException invalid) {
                throw invalid;
            }
            throw new InvalidHistoryCursorException();
        }
    }
}
