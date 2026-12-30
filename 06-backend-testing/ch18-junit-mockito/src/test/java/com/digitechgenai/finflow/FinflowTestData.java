package com.digitechgenai.finflow;

import java.math.BigDecimal;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;

import com.digitechgenai.finflow.shared.money.Money;
import com.digitechgenai.finflow.shared.security.TestTokens;
import com.digitechgenai.finflow.transfer.application.TransferCommand;
import com.digitechgenai.finflow.transfer.application.TransferService;
import com.digitechgenai.finflow.transfer.domain.IdempotencyKey;
import com.digitechgenai.finflow.transfer.domain.Transfer;

/** Fictional customers and accounts, reset before every integration test. */
public final class FinflowTestData {

    public static final UUID ASHA = UUID.fromString("11111111-1111-4111-8111-111111111111");
    public static final UUID BEN = UUID.fromString("22222222-2222-4222-8222-222222222222");
    public static final UUID ASHA_USD = UUID.fromString("aaaaaaaa-0000-4000-8000-000000000001");
    public static final UUID ASHA_EUR = UUID.fromString("aaaaaaaa-0000-4000-8000-000000000002");
    public static final UUID BEN_USD = UUID.fromString("bbbbbbbb-0000-4000-8000-000000000001");

    /** Keycloak user IDs (the token's "sub"), as in keycloak/finflow-realm.json. */
    public static final String ASHA_SUBJECT = "5d2c6a8e-3f41-4b7a-9c1e-7a0f2b8d4e61";
    public static final String BEN_SUBJECT = "8b7e1f30-2c9d-4e5a-b6f4-1d3a9c0e7b52";
    /** A Keycloak customer with no FinFlow profile. */
    public static final String NORA_SUBJECT = "f7a3c9e2-4d1b-4e8a-9b2c-6e0d5f1a3c97";

    /** Keycloak users with the TELLER and ADMIN roles. Tina's group is /branches/BR-EAST. */
    public static final String TINA_SUBJECT = "c4e9a2d1-6b3f-4f8e-a1d7-2e5b9c3f0a84";
    public static final String ADAM_SUBJECT = "e1f0b3c7-9d2a-4c6e-b8f1-5a7d3e9c2b16";

    private FinflowTestData() {
    }

    public static void reset(JdbcTemplate jdbc) {
        jdbc.execute("truncate audit_event, ledger_entry, transfer, account, customer cascade");
        jdbc.update("""
                insert into customer (id, external_subject, full_name, branch_code)
                values (?, ?, 'Asha Verma', 'BR-EAST'), (?, ?, 'Ben Carter', 'BR-WEST')""", ASHA, ASHA_SUBJECT, BEN, BEN_SUBJECT);
        insertAccount(jdbc, ASHA_USD, ASHA, "FF00ASHA0001", "USD", "100.00", "ACTIVE");
        insertAccount(jdbc, ASHA_EUR, ASHA, "FF00ASHA0002", "EUR", "50.00", "ACTIVE");
        insertAccount(jdbc, BEN_USD, BEN, "FF00BENC0001", "USD", "100.00", "ACTIVE");
    }

    public static void insertAccount(JdbcTemplate jdbc, UUID id, UUID customerId, String number, String currency,
            String openingBalance, String status) {
        jdbc.update("""
                insert into account (id, customer_id, account_number, currency, status, opening_balance, balance)
                values (?, ?, ?, ?, ?, ?, ?)""",
                id, customerId, number, currency, status, new BigDecimal(openingBalance), new BigDecimal(openingBalance));
    }

    /** An Authorization header value for a signed-in customer with the CUSTOMER role. */
    public static String bearerFor(UUID customerId) {
        return TestTokens.bearer(customerId.equals(BEN) ? BEN_SUBJECT : ASHA_SUBJECT, "CUSTOMER");
    }

    /** The customer who owns one of the test accounts above. */
    public static UUID ownerOf(UUID accountId) {
        return accountId.equals(BEN_USD) ? BEN : ASHA;
    }

    /**
     * Moves money through the Chapter 13 entry point, as the owner of the source account, with a
     * fresh idempotency key. Lets the Chapter 12 tests run unchanged against this chapter's code.
     */
    public static Transfer transfer(TransferService transfers, UUID sourceId, UUID destinationId, Money amount,
            String reference) {
        return transfers.createTransfer(new TransferCommand(ownerOf(sourceId),
                IdempotencyKey.of(UUID.randomUUID().toString()), sourceId, destinationId, amount, reference))
                .transfer();
    }

    public static BigDecimal balanceOf(JdbcTemplate jdbc, UUID accountId) {
        return jdbc.queryForObject("select balance from account where id = ?", BigDecimal.class, accountId);
    }

    public static int count(JdbcTemplate jdbc, String table) {
        return jdbc.queryForObject("select count(*) from " + table, Integer.class);
    }
}
