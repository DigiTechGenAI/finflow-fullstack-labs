package com.digitechgenai.finflow.account.api;

import io.swagger.v3.oas.annotations.Operation;
import java.util.List;
import java.util.UUID;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.digitechgenai.finflow.account.application.AccountQueries;
import com.digitechgenai.finflow.ledger.application.LedgerService;
import com.digitechgenai.finflow.shared.web.CallerContext;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

/** Accounts for customers (their own) and tellers (their branches). No access logic here. */
@RestController
@RequestMapping("/api/v1/accounts")
public class AccountController {

    private final AccountQueries queries;
    private final CallerContext callers;

    AccountController(AccountQueries queries, CallerContext callers) {
        this.queries = queries;
        this.callers = callers;
    }

    @Operation(operationId = "listAccounts", summary = "The caller's accounts")
    @GetMapping
    public List<AccountResponse> myAccounts() {
        return queries.accountsOf(callers.currentCustomerId()).stream().map(AccountResponse::of).toList();
    }

    @Operation(operationId = "getAccount", summary = "One account")
    @GetMapping("/{accountId}")
    public AccountResponse account(@PathVariable UUID accountId) {
        return AccountResponse.of(queries.account(accountId));
    }

    @Operation(operationId = "listTransactions", summary = "An account's history, newest first, one page at a time")
    @GetMapping("/{accountId}/transactions")
    public TransactionPageResponse transactions(@PathVariable UUID accountId,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "20") @Min(1) @Max(LedgerService.MAX_PAGE_SIZE) int size) {
        return TransactionPageResponse.from(queries.history(accountId, cursor, size));
    }
}
