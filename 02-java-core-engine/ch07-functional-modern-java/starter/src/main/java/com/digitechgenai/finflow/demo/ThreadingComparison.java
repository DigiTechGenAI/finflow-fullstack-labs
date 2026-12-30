package com.digitechgenai.finflow.demo;

import com.digitechgenai.finflow.account.domain.AccountId;
import com.digitechgenai.finflow.shared.money.Money;
import com.digitechgenai.finflow.transfer.domain.TransferRequest;

import java.math.BigDecimal;
import java.math.MathContext;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Times blocking and CPU-bound tasks on a fixed pool of platform threads and on virtual threads.
 * Prints numbers; asserts nothing. They depend on the machine.
 *
 * <p>{@code java -cp target/classes com.digitechgenai.finflow.demo.ThreadingComparison [tasks] [poolSize]}
 */
public final class ThreadingComparison {

    private ThreadingComparison() {
    }

    public static void main(String[] args) throws InterruptedException, ExecutionException {
        int tasks = args.length > 0 ? Integer.parseInt(args[0]) : 10_000;
        int poolSize = args.length > 1 ? Integer.parseInt(args[1]) : 200;
        int cores = Runtime.getRuntime().availableProcessors();
        var request = new TransferRequest(AccountId.newId(), AccountId.newId(), Money.of("25.00", "USD"));
        Callable<Boolean> blocking = () -> new com.digitechgenai.finflow.risk.SimulatedRiskCheck(Duration.ofMillis(100))
                .approve(request);
        Callable<Boolean> cpuBound = () -> BigDecimal.valueOf(2).sqrt(new MathContext(4_000)).signum() > 0;

        System.out.printf("Java %s, %d cores; %d tasks; fixed pool of %d platform threads%n",
                Runtime.version(), cores, tasks, poolSize);
        System.out.printf("blocking 100 ms, platform pool: %6d ms%n", time(Executors.newFixedThreadPool(poolSize), tasks, blocking));
        System.out.printf("blocking 100 ms, virtual:       %6d ms%n", time(Executors.newVirtualThreadPerTaskExecutor(), tasks, blocking));
        int cpuTasks = cores * 50;
        System.out.printf("CPU-bound x%d, pool of %d:   %6d ms%n", cpuTasks, cores,
                time(Executors.newFixedThreadPool(cores), cpuTasks, cpuBound));
        System.out.printf("CPU-bound x%d, virtual:       %6d ms%n", cpuTasks,
                time(Executors.newVirtualThreadPerTaskExecutor(), cpuTasks, cpuBound));
    }

    private static long time(ExecutorService executor, int tasks, Callable<Boolean> task)
            throws InterruptedException, ExecutionException {
        long start = System.nanoTime();
        try (executor) {
            List<Future<Boolean>> futures = new ArrayList<>(tasks);
            for (int i = 0; i < tasks; i++) {
                futures.add(executor.submit(task));
            }
            for (Future<Boolean> future : futures) {
                future.get();
            }
        }
        return (System.nanoTime() - start) / 1_000_000;
    }
}
