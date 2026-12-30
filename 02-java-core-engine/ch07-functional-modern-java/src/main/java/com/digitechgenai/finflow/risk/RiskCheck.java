package com.digitechgenai.finflow.risk;

import com.digitechgenai.finflow.transfer.domain.TransferRequest;

/** Asks whether a transfer may go ahead. Real implementations call a remote service and block while waiting. */
@FunctionalInterface
public interface RiskCheck {

    boolean approve(TransferRequest request);
}
