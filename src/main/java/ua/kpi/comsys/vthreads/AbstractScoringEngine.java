package ua.kpi.comsys.vthreads;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;

/**
 * Common part of all three implementations: validation, safe agency calls and verdict assembly.
 * Subclasses only decide how the agency calls are run in parallel.
 */
public abstract class AbstractScoringEngine implements ClosableScoringEngine {

    protected final List<ScoringAgency> agencies;

    protected AbstractScoringEngine(List<ScoringAgency> agencies) {
        Objects.requireNonNull(agencies, "agencies");
        if (agencies.isEmpty()) {
            throw new IllegalArgumentException("At least one agency is required");
        }
        this.agencies = List.copyOf(agencies);
    }

    @Override
    public ScoringVerdict evaluateRequest(CreditRequest request) {
        CreditRequestValidator.validate(request);
        long start = System.nanoTime();
        List<Optional<RiskScore>> results = queryAgencies(request);
        return ScoringPolicy.decide(request, results, start);
    }

    /**
     * Queries every agency in parallel and returns one result per agency (empty if the call failed).
     */
    protected abstract List<Optional<RiskScore>> queryAgencies(CreditRequest request);

    /**
     * Calls an agency and turns an I/O failure into an empty result, so one failed agency
     * never breaks the whole request.
     */
    protected static Optional<RiskScore> callSafely(ScoringAgency agency, CreditRequest request) {
        try {
            return Optional.ofNullable(agency.assess(request));
        } catch (AgencyUnavailableException e) {
            return Optional.empty();
        }
    }

    /**
     * Blocks until every future is done. If the waiting thread is interrupted,
     * the remaining calls are cancelled so no work is left running.
     */
    protected static List<Optional<RiskScore>> awaitAll(List<Future<Optional<RiskScore>>> futures) {
        List<Optional<RiskScore>> results = new ArrayList<>(futures.size());
        for (Future<Optional<RiskScore>> future : futures) {
            try {
                results.add(future.get());
            } catch (InterruptedException e) {
                futures.forEach(f -> f.cancel(true));
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Scoring was interrupted", e);
            } catch (ExecutionException | CancellationException e) {
                results.add(Optional.empty());
            }
        }
        return results;
    }

    @Override
    public void close() {
        // nothing to release by default
    }
}
