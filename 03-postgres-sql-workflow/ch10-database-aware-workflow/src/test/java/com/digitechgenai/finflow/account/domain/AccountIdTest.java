package com.digitechgenai.finflow.account.domain;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

class AccountIdTest {

    @Test
    void parsesTheCanonicalForm() {
        String text = "a0000000-0000-0000-0000-000000000001";
        assertThat(AccountId.parse(text).value()).isEqualTo(UUID.fromString(text));
        assertThat(AccountId.parse(text).toString()).isEqualTo(text);
    }

    @Test
    void uuidFromStringAloneIsLenient() {
        // Why AccountId.parse checks the format itself.
        assertThat(UUID.fromString("1-1-1-1-1").toString()).isEqualTo("00000001-0001-0001-0001-000000000001");
    }

    @ParameterizedTest(name = "\"{0}\"")
    @ValueSource(strings = {"1-1-1-1-1", "", "not-a-uuid", "a0000000-0000-0000-0000-00000000000g",
            "{a0000000-0000-0000-0000-000000000001}", " a0000000-0000-0000-0000-000000000001"})
    void rejectsAnythingElse(String text) {
        assertThatIllegalArgumentException().isThrownBy(() -> AccountId.parse(text));
    }

    @Test
    void requiresAValue() {
        assertThatNullPointerException().isThrownBy(() -> new AccountId(null));
        assertThatNullPointerException().isThrownBy(() -> AccountId.parse(null));
    }

    @Test
    void isEqualByValue() {
        UUID uuid = UUID.randomUUID();
        assertThat(new AccountId(uuid)).isEqualTo(new AccountId(uuid)).hasSameHashCodeAs(new AccountId(uuid));
        assertThat(AccountId.newId()).isNotEqualTo(AccountId.newId());
    }
}
