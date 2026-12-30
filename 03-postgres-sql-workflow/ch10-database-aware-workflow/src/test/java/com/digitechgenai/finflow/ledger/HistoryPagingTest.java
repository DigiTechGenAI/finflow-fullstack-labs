package com.digitechgenai.finflow.ledger;

import com.digitechgenai.finflow.account.domain.AccountId;
import com.digitechgenai.finflow.ledger.application.InMemoryLedger;
import com.digitechgenai.finflow.ledger.application.InvalidHistoryCursorException;
import com.digitechgenai.finflow.ledger.domain.LedgerEntry;
import com.digitechgenai.finflow.shared.collect.Page;
import com.digitechgenai.finflow.shared.money.Money;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

import static com.digitechgenai.finflow.ledger.InMemoryLedgerTest.ASHA_USD;
import static com.digitechgenai.finflow.ledger.InMemoryLedgerTest.BEN_USD;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class HistoryPagingTest {

    private InMemoryLedger ledger;

    @BeforeEach
    void setUp() {
        ledger = InMemoryLedgerTest.ledgerWithThreeAccounts();
        for (int cents = 1; cents <= 25; cents++) {
            ledger.transfer(ASHA_USD, BEN_USD, Money.of("0." + (cents < 10 ? "0" : "") + cents, "USD"));
        }
    }

    @Test
    void walksAllEntriesNewestFirstWithoutGapsOrRepeats() {
        List<LedgerEntry> seen = new ArrayList<>();
        String cursor = null;
        int pages = 0;
        do {
            Page<LedgerEntry> page = ledger.history(BEN_USD, cursor, 10);
            seen.addAll(page.items());
            cursor = page.nextCursor();
            pages++;
        } while (cursor != null);

        assertThat(pages).isEqualTo(3);
        assertThat(seen).hasSize(25);
        assertThat(seen.getFirst().amount()).isEqualTo(Money.of("0.25", "USD"));
        assertThat(seen.getLast().amount()).isEqualTo(Money.of("0.01", "USD"));
        for (int i = 1; i < seen.size(); i++) {
            assertThat(seen.get(i).sequence()).isLessThan(seen.get(i - 1).sequence());
        }
        assertThat(seen).allSatisfy(entry -> assertThat(entry.accountId()).isEqualTo(BEN_USD));
    }

    @Test
    void usesTwentyAsTheDefaultSizeAndEndsWithANullCursor() {
        Page<LedgerEntry> first = ledger.history(ASHA_USD, null);
        assertThat(first.items()).hasSize(Page.DEFAULT_SIZE);
        assertThat(first.hasMore()).isTrue();

        Page<LedgerEntry> last = ledger.history(ASHA_USD, first.nextCursor());
        assertThat(last.items()).hasSize(5);
        assertThat(last.nextCursor()).isNull();
    }

    @Test
    void anAccountWithNoEntriesHasOneEmptyPage() {
        Page<LedgerEntry> page = ledger.history(InMemoryLedgerTest.ASHA_EUR, null);
        assertThat(page.items()).isEmpty();
        assertThat(page.hasMore()).isFalse();
    }

    @ParameterizedTest(name = "size {0}")
    @ValueSource(ints = {0, -1, 101})
    void rejectsSizesOutsideTheApiLimits(int size) {
        assertThatIllegalArgumentException().isThrownBy(() -> ledger.history(ASHA_USD, null, size))
                .withMessage("Page size must be between 1 and 100");
    }

    @ParameterizedTest(name = "\"{0}\"")
    @ValueSource(strings = {"", "not base64!", "c2VxfDk5OQ", "aGVsbG8", "c2VxfGFiYw", "c2VxfDA"})
    void rejectsCursorsItDidNotIssue(String cursor) {
        // c2VxfDk5OQ is "seq|999", aGVsbG8 "hello", c2VxfGFiYw "seq|abc", c2VxfDA "seq|0"
        assertThatThrownBy(() -> ledger.history(ASHA_USD, cursor))
                .isInstanceOf(InvalidHistoryCursorException.class)
                .hasMessage("The history cursor is not valid. Use the nextCursor value from the previous page.");
    }

    @Test
    void theCursorIsOpaqueTextNotANumberToDoArithmeticWith() {
        String cursor = ledger.history(ASHA_USD, null, 10).nextCursor();
        assertThat(cursor).matches("[A-Za-z0-9_-]+");
        assertThat(new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.US_ASCII)).startsWith("seq|");
    }

    @Test
    void anUnknownAccountHasNoHistory() {
        assertThatThrownBy(() -> ledger.history(AccountId.newId(), null))
                .isInstanceOf(com.digitechgenai.finflow.account.domain.AccountNotFoundException.class);
    }
}
