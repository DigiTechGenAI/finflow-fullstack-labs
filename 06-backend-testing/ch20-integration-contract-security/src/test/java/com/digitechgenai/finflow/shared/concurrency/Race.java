package com.digitechgenai.finflow.shared.concurrency;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.IntStream;

/**
 * Runs tasks so that they really overlap, and turns a hang into a failure.
 *
 * <p>Every task first reports "ready", then waits at the start line. The race is only started
 * once all of them are ready: no task can finish before the last one has even been scheduled,
 * which a single start latch does not guarantee. Each result is awaited with a deadline, so a
 * deadlock fails the test with a message instead of hanging the build.
 */
public final class Race {

    /** Long enough for 40 transfers on a slow CI runner; short enough that a hang is reported. */
    public static final Duration DEADLINE = Duration.ofSeconds(60);

    /** How many times each race runs: 1 on every build, more in the repeated CI job. */
    public static final String ROUNDS_PROPERTY = "finflow.concurrency.rounds";

    private Race() {
    }

    /** For {@code @MethodSource("com.digitechgenai.finflow.shared.concurrency.Race#rounds")}. */
    public static IntStream rounds() {
        return IntStream.rangeClosed(1, Integer.getInteger(ROUNDS_PROPERTY, 1));
    }

    public static <T> List<T> run(int copies, IndexedTask<T> task) throws InterruptedException {
        List<Callable<T>> tasks = new ArrayList<>();
        for (int i = 0; i < copies; i++) {
            int index = i;
            tasks.add(() -> task.run(index));
        }
        return run(tasks);
    }

    public static <T> List<T> run(List<Callable<T>> tasks) throws InterruptedException {
        CountDownLatch ready = new CountDownLatch(tasks.size());
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(tasks.size());
        try {
            List<Future<T>> futures = new ArrayList<>();
            for (Callable<T> task : tasks) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    start.await();
                    return task.call();
                }));
            }
            if (!ready.await(DEADLINE.toSeconds(), TimeUnit.SECONDS)) {
                throw new AssertionError("Not all " + tasks.size() + " tasks reached the start line");
            }
            start.countDown();
            long deadline = System.nanoTime() + DEADLINE.toNanos();
            List<T> results = new ArrayList<>();
            for (Future<T> future : futures) {
                results.add(future.get(Math.max(0, deadline - System.nanoTime()), TimeUnit.NANOSECONDS));
            }
            return results;
        } catch (TimeoutException ex) {
            throw new AssertionError("Race did not finish within " + DEADLINE + ": a deadlock or a hang", ex);
        } catch (ExecutionException ex) {
            throw new AssertionError("A racing task failed unexpectedly", ex.getCause());
        } finally {
            pool.shutdownNow();
        }
    }

    @FunctionalInterface
    public interface IndexedTask<T> {
        T run(int index) throws Exception;
    }
}
