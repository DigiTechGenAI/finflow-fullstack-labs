package com.digitechgenai.finflow.transfer.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;

/**
 * Chapter 19: the request rules with the real Bean Validation engine and no Spring. Every edge of
 * every rule is here, in milliseconds; the web slice only needs one invalid body to prove the
 * rules are wired in (@Valid) and turned into Problem Details.
 */
class CreateTransferRequestValidationTest {

    private static final UUID SOURCE = UUID.fromString("aaaaaaaa-0000-4000-8000-000000000001");
    private static final UUID DESTINATION = UUID.fromString("bbbbbbbb-0000-4000-8000-000000000001");

    private static final ValidatorFactory FACTORY = Validation.buildDefaultValidatorFactory();
    private static final Validator VALIDATOR = FACTORY.getValidator();

    @AfterAll
    static void close() {
        FACTORY.close();
    }

    private static Set<String> violations(CreateTransferRequest request) {
        return VALIDATOR.validate(request).stream()
                .map(v -> v.getPropertyPath() + ": " + v.getMessage())
                .collect(Collectors.toSet());
    }

    private static CreateTransferRequest withAmount(String amount) {
        return new CreateTransferRequest(SOURCE, DESTINATION, amount, "USD", "Rent");
    }

    @ParameterizedTest(name = "amount {0} is accepted")
    @ValueSource(strings = { "0.01", "1", "250.00", "999999999999999.9999", "0.0100" })
    void plainDecimalsFromOneCentUpAreAccepted(String amount) {
        assertThat(violations(withAmount(amount))).isEmpty();
    }

    /**
     * Observed with Hibernate Validator: @DecimalMin on a String it cannot parse ("12.3.4", "1,000.00",
     * blank) also reports a violation, so those amounts get two messages. "1e3" parses (as 1000), so it
     * breaks only the pattern. The client sees every message in the Problem Details "errors" list.
     */
    @ParameterizedTest(name = "amount \"{0}\" -> {1}")
    @CsvSource(delimiter = '|', textBlock = """
            0.00                  | at least 0.01
            0.009                 | at least 0.01
            1e3                   | plain decimal
            10.12345              | plain decimal
            1000000000000000.00   | plain decimal
            -5.00                 | at least 0.01 + plain decimal
            1,000.00              | at least 0.01 + plain decimal
            12.3.4                | at least 0.01 + plain decimal
            ' '                   | at least 0.01 + plain decimal + not blank
            """)
    void malformedOrTooSmallAmountsAreRefused(String amount, String rules) {
        Set<String> expected = java.util.Arrays.stream(rules.split(" \\+ "))
                .map(rule -> "amount: " + switch (rule.strip()) {
                    case "at least 0.01" -> "must be at least 0.01";
                    case "plain decimal" -> "must be a plain decimal such as 250.00";
                    case "not blank" -> "must not be blank";
                    default -> throw new IllegalArgumentException(rule);
                })
                .collect(Collectors.toSet());

        assertThat(violations(withAmount(amount))).isEqualTo(expected);
    }

    @ParameterizedTest(name = "currency \"{0}\" is refused")
    @ValueSource(strings = { "usd", "US", "USDT", "U5D" })
    void theCurrencyMustBeThreeCapitalLetters(String currency) {
        assertThat(violations(new CreateTransferRequest(SOURCE, DESTINATION, "1.00", currency, null)))
                .containsExactly("currency: must be a three-letter ISO 4217 code");
    }

    @Test
    void accountsAreRequiredAndTheReferenceIsOptionalUpTo140Characters() {
        assertThat(violations(new CreateTransferRequest(null, null, "1.00", "USD", "x".repeat(141))))
                .containsExactlyInAnyOrder(
                        "sourceAccountId: must not be null",
                        "destinationAccountId: must not be null",
                        "reference: size must be between 0 and 140");
        assertThat(violations(new CreateTransferRequest(SOURCE, DESTINATION, "1.00", "USD", "x".repeat(140))))
                .isEmpty();
    }

    @Test
    void theSameAccountTwiceIsNotARequestShapeRule() {
        // Deliberately: "source equals destination" is a business rule (422, Chapter 13), not a 400.
        Set<ConstraintViolation<CreateTransferRequest>> result =
                VALIDATOR.validate(new CreateTransferRequest(SOURCE, SOURCE, "1.00", "USD", null));
        assertThat(result).isEmpty();
    }
}
