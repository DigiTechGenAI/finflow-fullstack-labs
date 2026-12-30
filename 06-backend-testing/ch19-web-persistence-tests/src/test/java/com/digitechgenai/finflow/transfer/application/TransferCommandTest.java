package com.digitechgenai.finflow.transfer.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.digitechgenai.finflow.shared.money.InvalidMoneyException;
import com.digitechgenai.finflow.shared.money.Money;
import com.digitechgenai.finflow.transfer.domain.IdempotencyKey;
import com.digitechgenai.finflow.transfer.domain.InvalidIdempotencyKeyException;
import com.digitechgenai.finflow.transfer.domain.SameAccountTransferException;

class TransferCommandTest {

    private static final UUID CALLER = UUID.randomUUID();
    private static final UUID SOURCE = UUID.randomUUID();
    private static final UUID DESTINATION = UUID.randomUUID();
    private static final IdempotencyKey KEY = IdempotencyKey.of("key-0000001");

    private static TransferCommand command(String amount, String reference) {
        return new TransferCommand(CALLER, KEY, SOURCE, DESTINATION, Money.of(amount, "USD"), reference);
    }

    @Test
    void fingerprintIgnoresFormattingDifferencesInTheAmount() {
        assertThat(command("250", "Rent").fingerprint())
                .isEqualTo(command("250.00", "Rent").fingerprint())
                .hasSize(64);
    }

    @Test
    void fingerprintChangesWhenABusinessFieldChanges() {
        String original = command("250.00", "Rent").fingerprint();

        assertThat(command("250.01", "Rent").fingerprint()).isNotEqualTo(original);
        assertThat(command("250.00", "Deposit").fingerprint()).isNotEqualTo(original);
    }

    @Test
    void blankReferenceIsTreatedAsNoReference() {
        assertThat(command("10.00", "  ").reference()).isNull();
        assertThat(command("10.00", "  ").fingerprint()).isEqualTo(command("10.00", null).fingerprint());
    }

    @Test
    void rejectsZeroAmount() {
        assertThatThrownBy(() -> command("0.00", null)).isInstanceOf(InvalidMoneyException.class);
    }

    @Test
    void rejectsTransferToTheSameAccount() {
        assertThatThrownBy(() -> new TransferCommand(CALLER, KEY, SOURCE, SOURCE, Money.of("1.00", "USD"), null))
                .isInstanceOf(SameAccountTransferException.class);
    }

    @Test
    void idempotencyKeyMustBeEightToSixtyFourSafeCharacters() {
        assertThat(IdempotencyKey.of(UUID.randomUUID().toString()).value()).hasSize(36);
        assertThatThrownBy(() -> IdempotencyKey.of("short")).isInstanceOf(InvalidIdempotencyKeyException.class);
        assertThatThrownBy(() -> IdempotencyKey.of("has spaces in it")).isInstanceOf(InvalidIdempotencyKeyException.class);
        assertThatThrownBy(() -> IdempotencyKey.of("x".repeat(65))).isInstanceOf(InvalidIdempotencyKeyException.class);
    }
}
