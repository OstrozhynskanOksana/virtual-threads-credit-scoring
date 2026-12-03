package ua.kpi.comsys.vthreads;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Approach 3: virtual threads. Every agency call gets its own virtual thread.
 * While a call sleeps on I/O, its carrier OS thread is released for other work.
 * <p>
 * The executor is scoped to a single request (try-with-resources): {@code close()} waits
 * for all three calls, so no thread can outlive the request and nothing leaks.
 */
public final class VirtualThreadScoringEngine extends AbstractScoringEngine {

    public VirtualThreadScoringEngine(List<ScoringAgency> agencies) {
        super(agencies);
    }

    @Override
    protected List<Optional<RiskScore>> queryAgencies(CreditRequest request) {
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<Optional<RiskScore>>> futures = agencies.stream()
                    .map(agency -> executor.submit(() -> callSafely(agency, request)))
                    .toList();
            return awaitAll(futures);
        }
    }
}
