package ua.kpi.comsys.vthreads;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Approach 2: asynchronous model. Each agency call is started with {@code supplyAsync},
 * the results are combined with {@code allOf} into a non-blocking chain.
 * The blocking agency calls still need platform threads, so a fixed pool is used
 * (the common ForkJoinPool is too small for blocking I/O).
 */
public final class CompletableFutureScoringEngine implements ClosableScoringEngine {

    private final List<ScoringAgency> agencies;
    private final ExecutorService executor;

    public CompletableFutureScoringEngine(List<ScoringAgency> agencies, int poolSize) {
        if (agencies == null || agencies.isEmpty()) {
            throw new IllegalArgumentException("At least one agency is required");
        }
        if (poolSize < 1) {
            throw new IllegalArgumentException("poolSize must be positive, got: " + poolSize);
        }
        this.agencies = List.copyOf(agencies);
        this.executor = Executors.newFixedThreadPool(poolSize, new NamedThreadFactory("cf-pool"));
    }

    /**
     * Fully asynchronous version: returns immediately, the verdict is completed later.
     */
    public CompletableFuture<ScoringVerdict> evaluateRequestAsync(CreditRequest request) {
        CreditRequestValidator.validate(request);
        long start = System.nanoTime();

        List<CompletableFuture<Optional<RiskScore>>> calls = agencies.stream()
                .map(agency -> CompletableFuture
                        .supplyAsync(() -> agency.assess(request), executor)
                        .thenApply(Optional::of)
                        .exceptionally(error -> Optional.empty()))
                .toList();

        return CompletableFuture.allOf(calls.toArray(CompletableFuture[]::new))
                .thenApply(ignored -> calls.stream().map(CompletableFuture::join).toList())
                .thenApply(results -> ScoringPolicy.decide(request, results, start));
    }

    @Override
    public ScoringVerdict evaluateRequest(CreditRequest request) {
        return evaluateRequestAsync(request).join();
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
