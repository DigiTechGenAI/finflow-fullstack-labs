package com.digitechgenai.finflow.demo;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AccountDemoTest {

    @Test
    void printsEveryStepAndTheFinalBalance() {
        assertThat(AccountDemo.run()).isEqualTo("""
                FinFlow account FF00ASHA0001 (USD), educational simulation
                  credit     0.10 USD  ok        balance 100.10 USD
                  credit     0.20 USD  ok        balance 100.30 USD
                  debit    250.00 USD  refused   Insufficient funds in account FF00ASHA0001
                  freeze               ok        status FROZEN
                  credit     5.00 USD  refused   Account FF00ASHA0001 is FROZEN
                Final balance: 100.30 USD, status FROZEN
                """);
    }
}
