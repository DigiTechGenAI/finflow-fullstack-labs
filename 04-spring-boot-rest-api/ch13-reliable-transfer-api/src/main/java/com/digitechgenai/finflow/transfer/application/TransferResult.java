package com.digitechgenai.finflow.transfer.application;

import com.digitechgenai.finflow.transfer.domain.Transfer;

/**
 * @param transfer the stored transfer
 * @param replayed true when this response repeats an earlier, already-committed result
 */
public record TransferResult(Transfer transfer, boolean replayed) {
}
