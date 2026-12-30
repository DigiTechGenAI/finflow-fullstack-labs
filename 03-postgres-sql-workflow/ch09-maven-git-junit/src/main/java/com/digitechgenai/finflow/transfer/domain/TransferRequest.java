package com.digitechgenai.finflow.transfer.domain;

import com.digitechgenai.finflow.account.domain.AccountId;
import com.digitechgenai.finflow.shared.money.Money;

import java.util.Objects;

/** What a caller asks for. Whether it is allowed is decided by the ledger. */
public record TransferRequest(AccountId source, AccountId destination, Money amount) {

    public TransferRequest {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(destination, "destination");
        Objects.requireNonNull(amount, "amount");
    }
}
