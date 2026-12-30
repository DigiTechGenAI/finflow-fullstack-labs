package com.digitechgenai.finflow.account.api;

import java.util.List;
import java.util.UUID;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.digitechgenai.finflow.account.application.AccountQueries;

/** Assisted lookup: a teller finds a customer's accounts. Branch-scoped and always audited. */
@RestController
@RequestMapping("/api/v1/teller")
public class TellerController {

    private final AccountQueries queries;

    TellerController(AccountQueries queries) {
        this.queries = queries;
    }

    @GetMapping("/customers/{customerId}/accounts")
    public List<AccountResponse> customerAccounts(@PathVariable UUID customerId) {
        return queries.accountsForTeller(customerId).stream().map(AccountResponse::of).toList();
    }
}
