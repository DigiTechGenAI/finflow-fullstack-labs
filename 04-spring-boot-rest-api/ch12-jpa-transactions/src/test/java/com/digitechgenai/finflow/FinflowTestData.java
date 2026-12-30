package com.digitechgenai.finflow;

import java.math.BigDecimal;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;

/** Fictional customers and accounts, reset before every integration test. */
public final class FinflowTestData {

    public static final UUID ASHA = UUID.fromString("11111111-1111-4111-8111-111111111111");
    public static final UUID BEN = UUID.fromString("22222222-2222-4222-8222-222222222222");
    public static final UUID ASHA_USD = UUID.fromString("aaaaaaaa-0000-4000-8000-000000000001");
    public static final UUID ASHA_EUR = UUID.fromString("aaaaaaaa-0000-4000-8000-000000000002");
    public static final UUID BEN_USD = UUID.fromString("bbbbbbbb-0000-4000-8000-000000000001");

    private FinflowTestData() {
    }

    public static void reset(JdbcTemplate jdbc) {
        jdbc.execute("truncate ledger_entry, transfer, account, customer cascade");
        jdbc.update("insert into customer (id, full_name) values (?, 'Asha Verma'), (?, 'Ben Carter')", ASHA, BEN);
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

    public static BigDecimal balanceOf(JdbcTemplate jdbc, UUID accountId) {
        return jdbc.queryForObject("select balance from account where id = ?", BigDecimal.class, accountId);
    }

    public static int count(JdbcTemplate jdbc, String table) {
        return jdbc.queryForObject("select count(*) from " + table, Integer.class);
    }
}
