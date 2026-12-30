package com.digitechgenai.finflow.account.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.json.JsonTest;
import org.springframework.boot.test.json.JacksonTester;
import org.springframework.boot.test.json.JsonContent;

import com.digitechgenai.finflow.account.domain.Account;
import com.digitechgenai.finflow.account.domain.AccountStatus;
import com.digitechgenai.finflow.audit.application.AuditEvent;
import com.digitechgenai.finflow.audit.application.AuditPage;
import com.digitechgenai.finflow.ledger.application.AccountTransaction;
import com.digitechgenai.finflow.ledger.application.HistoryPage;
import com.digitechgenai.finflow.ledger.domain.EntryDirection;
import com.digitechgenai.finflow.shared.money.Money;

/**
 * Chapter 19: the JSON contract of the account and audit responses, with the application's own
 * JsonMapper and nothing else. Fast, and it fails on the change a reviewer is likely to miss:
 * a renamed field, money as a number, a timestamp in local time.
 */
@JsonTest
class AccountJsonContractTest {

    private static final UUID ASHA = UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final UUID ASHA_USD = UUID.fromString("aaaaaaaa-0000-4000-8000-000000000001");
    private static final UUID BEN_USD = UUID.fromString("bbbbbbbb-0000-4000-8000-000000000001");

    @Autowired
    JacksonTester<AccountResponse> account;

    @Autowired
    JacksonTester<TransactionPageResponse> history;

    @Autowired
    JacksonTester<AuditPage> audit;

    @Test
    void anAccountHasExactlyTheseFieldsAndMoneyIsAStringAtTheCurrencyScale() throws Exception {
        // Money.of keeps the currency scale (Chapter 11): 1250.5 USD is held as 1250.50.
        Account entity = new Account(ASHA_USD, ASHA, "FF00ASHA0001", Money.of("1250.50", "USD"), AccountStatus.ACTIVE);

        JsonContent<AccountResponse> json = account.write(AccountResponse.of(entity));

        assertThat(json).isStrictlyEqualToJson("""
                {"id":"aaaaaaaa-0000-4000-8000-000000000001","accountNumber":"FF00ASHA0001",
                 "currency":"USD","status":"ACTIVE","balance":"1250.50"}""");
        assertThat(json).extractingJsonPathValue("$.balance").isInstanceOf(String.class);
    }

    @Test
    void aZeroBalanceIsWrittenWithItsDecimalPlaces() throws Exception {
        Account entity = new Account(ASHA_USD, ASHA, "FF00ASHA0001", Money.of("0", "USD"), AccountStatus.ACTIVE);

        assertThat(account.write(AccountResponse.of(entity))).extractingJsonPathStringValue("$.balance")
                .isEqualTo("0.00");
    }

    @Test
    void historyItemsUseIsoUtcTimestampsAndTheDatabaseScaleIsNotLeaked() throws Exception {
        // NUMERIC(19,4) in the database: the entry comes back as 25.0000 and must be served as 25.00.
        HistoryPage page = new HistoryPage(List.of(new AccountTransaction(
                UUID.fromString("eeeeeeee-0000-4000-8000-000000000001"),
                UUID.fromString("cccccccc-0000-4000-8000-000000000001"), EntryDirection.CREDIT,
                new BigDecimal("25.0000"), "USD", Instant.parse("2026-12-15T09:00:00Z"), BEN_USD)), null);

        JsonContent<TransactionPageResponse> json = history.write(TransactionPageResponse.from(page));

        assertThat(json).isStrictlyEqualToJson("""
                {"items":[{"entryId":"eeeeeeee-0000-4000-8000-000000000001",
                           "transferId":"cccccccc-0000-4000-8000-000000000001",
                           "direction":"CREDIT","amount":"25.00","currency":"USD",
                           "createdAt":"2026-12-15T09:00:00Z",
                           "counterpartyAccountId":"bbbbbbbb-0000-4000-8000-000000000001"}],
                 "nextCursor":null}""");
    }

    @Test
    void theLastPageSaysSoWithAnExplicitNullCursor() throws Exception {
        JsonContent<TransactionPageResponse> json = history.write(
                TransactionPageResponse.from(new HistoryPage(List.of(), null)));

        // Clients test "nextCursor == null"; a missing field would be a different contract.
        assertThat(json).hasJsonPath("$.nextCursor");
        assertThat(json).extractingJsonPathValue("$.nextCursor").isNull();
    }

    /** Fractions of a second are written in groups of three digits, as Instant.toString() does. */
    @Test
    void anAuditEventKeepsItsMetadataAsAnObject() throws Exception {
        AuditPage page = new AuditPage(List.of(new AuditEvent(UUID.fromString("dddddddd-0000-4000-8000-000000000001"),
                Instant.parse("2026-12-14T16:30:00.5Z"), "adam-subject", "ACCOUNT_FROZEN", "ACCOUNT",
                ASHA_USD.toString(), "SUCCEEDED", "corr-1", Map.of("reasonCode", "LEGAL_ORDER"))), "next");

        assertThat(audit.write(page)).isStrictlyEqualToJson("""
                {"items":[{"id":"dddddddd-0000-4000-8000-000000000001","occurredAt":"2026-12-14T16:30:00.500Z",
                           "actor":"adam-subject","action":"ACCOUNT_FROZEN","targetType":"ACCOUNT",
                           "targetId":"aaaaaaaa-0000-4000-8000-000000000001","outcome":"SUCCEEDED",
                           "correlationId":"corr-1","metadata":{"reasonCode":"LEGAL_ORDER"}}],
                 "nextCursor":"next"}""");
    }
}
