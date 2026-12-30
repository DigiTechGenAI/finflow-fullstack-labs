package com.digitechgenai.finflow.transfer.domain;

/**
 * This chapter only produces COMPLETED: a failed transfer rolls the whole transaction back and
 * is not stored. PENDING, REJECTED and FAILED are used once an external risk check makes the
 * workflow multi-step (Chapter 14).
 */
public enum TransferStatus {
    PENDING,
    COMPLETED,
    REJECTED,
    FAILED
}
