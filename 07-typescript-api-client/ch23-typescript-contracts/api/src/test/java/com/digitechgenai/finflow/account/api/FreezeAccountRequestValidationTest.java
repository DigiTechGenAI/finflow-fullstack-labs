package com.digitechgenai.finflow.account.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;

import com.digitechgenai.finflow.account.domain.FreezeReason;

/** Chapter 19: the case reference must be a reference, never free text that could hold personal data. */
class FreezeAccountRequestValidationTest {

    private static final ValidatorFactory FACTORY = Validation.buildDefaultValidatorFactory();
    private static final Validator VALIDATOR = FACTORY.getValidator();

    @AfterAll
    static void close() {
        FACTORY.close();
    }

    private static Set<String> violations(String caseReference) {
        return VALIDATOR.validate(new FreezeAccountRequest(FreezeReason.LEGAL_ORDER, caseReference)).stream()
                .map(v -> v.getPropertyPath() + ": " + v.getMessage())
                .collect(Collectors.toSet());
    }

    @ParameterizedTest(name = "\"{0}\" is accepted")
    @ValueSource(strings = { "CASE-1042", "AB-1", "FRAUDTEAM-1234567890" })
    void referencesInTheAgreedShapeAreAccepted(String reference) {
        assertThat(violations(reference)).isEmpty();
    }

    @ParameterizedTest(name = "\"{0}\" is refused")
    @ValueSource(strings = { "case-1042", "CASE 1042", "CASE-", "A-1", "Asha Dsouza fraud call",
            "CASE-1042 phone 5550100", "ABCDEFGHIJK-1", "CASE-12345678901" })
    void anythingElseIsRefused(String reference) {
        assertThat(violations(reference)).containsExactly("caseReference: must look like CASE-1042");
    }
}
