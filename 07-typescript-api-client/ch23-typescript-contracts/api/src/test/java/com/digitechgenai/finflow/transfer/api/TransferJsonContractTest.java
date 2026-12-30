package com.digitechgenai.finflow.transfer.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.json.JsonTest;
import org.springframework.boot.test.json.JacksonTester;
import org.springframework.test.util.ReflectionTestUtils;

import com.digitechgenai.finflow.shared.money.Money;
import com.digitechgenai.finflow.transfer.domain.IdempotencyKey;
import com.digitechgenai.finflow.transfer.domain.Transfer;

/** Chapter 19: the transfer request and response as JSON, read and written by the application's mapper. */
@JsonTest
class TransferJsonContractTest {

    private static final UUID CALLER = UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final UUID SOURCE = UUID.fromString("aaaaaaaa-0000-4000-8000-000000000001");
    private static final UUID DESTINATION = UUID.fromString("bbbbbbbb-0000-4000-8000-000000000001");

    @Autowired
    JacksonTester<TransferResponse> response;

    @Autowired
    JacksonTester<CreateTransferRequest> request;

    @Test
    void aTransferIsWrittenWithoutItsInternalFields() throws Exception {
        Transfer transfer = Transfer.completed(CALLER, IdempotencyKey.of("key-0000001"), "f".repeat(64),
                SOURCE, DESTINATION, Money.of("250.00", "USD"), "Rent", Instant.parse("2026-12-08T10:15:30Z"));
        ReflectionTestUtils.setField(transfer, "id", UUID.fromString("cccccccc-0000-4000-8000-000000000001"));

        // Strict: no idempotency key, fingerprint, initiator or version may appear.
        assertThat(response.write(TransferResponse.from(transfer))).isStrictlyEqualToJson("""
                {"id":"cccccccc-0000-4000-8000-000000000001","status":"COMPLETED",
                 "sourceAccountId":"aaaaaaaa-0000-4000-8000-000000000001",
                 "destinationAccountId":"bbbbbbbb-0000-4000-8000-000000000001",
                 "amount":"250.00","currency":"USD","reference":"Rent","createdAt":"2026-12-08T10:15:30Z"}""");
    }

    @Test
    void anAmountSentAsAStringIsReadExactly() throws Exception {
        CreateTransferRequest parsed = request.parseObject("""
                {"sourceAccountId":"%s","destinationAccountId":"%s","amount":"0.10","currency":"USD"}"""
                .formatted(SOURCE, DESTINATION));

        assertThat(parsed.amount()).isEqualTo("0.10");
        assertThat(parsed.reference()).isNull();
    }

    /**
     * Observed with this application's mapper: a JSON number is accepted for a String field, and the
     * value is the number's source text, so 0.10 stays "0.10" (it never passes through a double).
     * The contract still says "send a string"; refusing numbers is Exercise 19.4.
     */
    @Test
    void anAmountSentAsAJsonNumberKeepsItsExactDigits() throws Exception {
        CreateTransferRequest parsed = request.parseObject("""
                {"sourceAccountId":"%s","destinationAccountId":"%s","amount":0.10,"currency":"USD"}"""
                .formatted(SOURCE, DESTINATION));

        assertThat(parsed.amount()).isEqualTo("0.10");
    }
}
