package ua.kpi.comsys.vthreads;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Approach 1: classic model. Agency calls run on a fixed pool of OS (platform) threads.
 * When all threads are sleeping on I/O, new calls wait in the queue.
 */
public final class ThreadPoolScoringEngine extends AbstractScoringEngine {

    private final ThreadPoolExecutor executor;

    public ThreadPoolScoringEngine(List<ScoringAgency> agencies, int poolSize) {
        super(agencies);
        if (poolSize < 1) {
            throw new IllegalArgumentException("poolSize must be positive, got: " + poolSize);
        }
        this.executor = new ThreadPoolExecutor(
                poolSize, poolSize,
                0L, TimeUnit.MILLISECONDS,
                new LinkedBlockingQueue<>(),
                new NamedThreadFactory("platform-pool"));
    }

    @Override
    protected List<Optional<RiskScore>> queryAgencies(CreditRequest request) {
        List<Future<Optional<RiskScore>>> futures = agencies.stream()
                .map(agency -> executor.submit(() -> callSafely(agency, request)))
                .toList();
        return awaitAll(futures);
    }

    @Override
    public void close() {
        executor.shutdown();
        try {
            if (!executor.awaitTermination(10, TimeUnit.SECONDS)) {
                executor.shutdownNow();
            }
        } catch (InterruptedException e) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}
