package com.digitechgenai.finflow.risk;

import com.digitechgenai.finflow.account.domain.AccountId;
import com.digitechgenai.finflow.shared.money.Money;
import com.digitechgenai.finflow.transfer.domain.TransferRequest;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BatchRiskCheckerTest {

    private static List<TransferRequest> requests(int count) {
        List<TransferRequest> requests = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            String amount = i % 10 == 0 ? "5000.00" : "25.00";       // every tenth one is declined
            requests.add(new TransferRequest(AccountId.newId(), AccountId.newId(), Money.of(amount, "USD")));
        }
        return requests;
    }

    @Test
    @Tag("slow")      // about a second: ./mvnw test -DexcludedGroups=slow skips it
    @Timeout(30)
    void answersEveryRequestInOrderFromVirtualThreads() {
        var simulated = new SimulatedRiskCheck(Duration.ofMillis(20));
        AtomicInteger onVirtualThreads = new AtomicInteger();
        AtomicInteger calls = new AtomicInteger();
        RiskCheck recording = request -> {
            calls.incrementAndGet();
            if (Thread.currentThread().isVirtual()) {
                onVirtualThreads.incrementAndGet();
            }
            return simulated.approve(request);
        };

        List<Boolean> answers = new BatchRiskChecker(recording).approveAll(requests(1_000));

        assertThat(answers).hasSize(1_000);
        for (int i = 0; i < answers.size(); i++) {
            assertThat(answers.get(i)).as("request %d", i).isEqualTo(i % 10 != 0);
        }
        assertThat(calls).hasValue(1_000);
        assertThat(onVirtualThreads).hasValue(1_000);
    }

    @Test
    void aFailingCheckRethrowsTheOriginalException() {
        RiskCheck failing = request -> {
            throw new IllegalStateException("risk service unavailable");
        };
        assertThatThrownBy(() -> new BatchRiskChecker(failing).approveAll(requests(3)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("risk service unavailable");
    }

    @Test
    void anEmptyBatchNeedsNoThreads() {
        assertThat(new BatchRiskChecker(request -> true).approveAll(List.of())).isEmpty();
    }
}
