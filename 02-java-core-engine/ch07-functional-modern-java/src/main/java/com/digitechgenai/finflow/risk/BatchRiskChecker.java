package com.digitechgenai.finflow.risk;

import com.digitechgenai.finflow.transfer.domain.TransferRequest;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** Runs one risk check per request, each in its own virtual thread, and returns the answers in request order. */
public final class BatchRiskChecker {

    private final RiskCheck riskCheck;

    public BatchRiskChecker(RiskCheck riskCheck) {
        this.riskCheck = Objects.requireNonNull(riskCheck, "riskCheck");
    }

    public List<Boolean> approveAll(List<TransferRequest> requests) {
        // One new virtual thread per task, never a pool of them. close() at the end of the block waits for all tasks.
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<Boolean>> answers = new ArrayList<>(requests.size());
            for (TransferRequest request : requests) {
                answers.add(executor.submit(() -> riskCheck.approve(request)));
            }
            List<Boolean> results = new ArrayList<>(answers.size());
            for (Future<Boolean> answer : answers) {
                results.add(await(answer));
            }
            return results;
        }
    }

    private static Boolean await(Future<Boolean> answer) {
        try {
            return answer.get();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for risk checks", interrupted);
        } catch (ExecutionException failed) {
            // Rethrow what the task threw, so that callers see the original exception type.
            if (failed.getCause() instanceof RuntimeException runtime) {
                throw runtime;
            }
            throw new IllegalStateException("Risk check failed", failed.getCause());
        }
    }
}
