package com.digitechgenai.finflow.transfer.domain;

/**
 * Chapter 13 only produces COMPLETED: validation and business-rule failures roll the whole
 * transaction back and are not stored. PENDING, REJECTED and FAILED are used from Chapter 14
 * onward, when an external risk check makes the workflow multi-step.
 */
public enum TransferStatus {
    PENDING,
    COMPLETED,
    REJECTED,
    FAILED
}
