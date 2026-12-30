package com.digitechgenai.finflow.ledger.analytics;

import com.digitechgenai.finflow.account.domain.AccountId;
import com.digitechgenai.finflow.ledger.domain.LedgerEntry;
import com.digitechgenai.finflow.shared.money.Money;
import com.digitechgenai.finflow.transfer.domain.TransferOutcome;

import java.util.Comparator;
import java.util.Currency;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Read-only reports over a ledger's journal and entries. Every method is a pure function of its input. */
public final class LedgerAnalytics {

    private static final Comparator<Currency> BY_CODE = Comparator.comparing(Currency::getCurrencyCode);

    private LedgerAnalytics() {
    }

    /** How many attempts were refused, per rule code, in code order. Not-found and invalid attempts are not refusals. */
    public static SortedMap<String, Long> refusalsByCode(List<TransferOutcome> journal) {
        return journal.stream()
                .<String>mapMulti((outcome, codes) -> {
                    if (outcome instanceof TransferOutcome.Refused refused) {
                        codes.accept(refused.code());
                    }
                })
                .collect(Collectors.groupingBy(Function.identity(), TreeMap::new, Collectors.counting()));
    }

    /** The total amount of completed transfers, per currency, in currency-code order. */
    public static SortedMap<Currency, Money> completedVolume(List<TransferOutcome> journal) {
        return journal.parallelStream()   // STARTER: "faster"
                .filter(outcome -> outcome instanceof TransferOutcome.Completed)
                .map(outcome -> outcome.request().amount())
                .collect(Collectors.toMap(Money::currency, Function.identity(), Money::plus,
                        () -> new TreeMap<>(BY_CODE)));
    }

    /** The accounts with the most ledger entries, most first; ties in account-ID order. */
    public static List<AccountActivity> busiestAccounts(List<LedgerEntry> entries, int limit) {
        Map<AccountId, Long> counts = entries.stream()
                .collect(Collectors.groupingBy(LedgerEntry::accountId, Collectors.counting()));
        return counts.entrySet().stream()
                .map(entry -> new AccountActivity(entry.getKey(), entry.getValue()))
                .sorted(Comparator.comparingLong(AccountActivity::entries).reversed()
                        .thenComparing(activity -> activity.accountId().value()))
                .limit(limit)
                .toList();
    }
}
