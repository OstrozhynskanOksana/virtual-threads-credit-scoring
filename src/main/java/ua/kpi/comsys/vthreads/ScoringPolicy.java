package ua.kpi.comsys.vthreads;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Business rules for turning agency scores into a {@link ScoringVerdict}.
 */
public final class ScoringPolicy {

    public static final int APPROVAL_THRESHOLD = 650;
    public static final String TRACE_PREFIX = "TRACE-FIN-";

    private ScoringPolicy() {
    }

    /**
     * @param results one entry per agency; an empty {@code Optional} means the agency call failed
     */
    public static ScoringVerdict decide(CreditRequest request, List<Optional<RiskScore>> results, long startNanos) {
        int finalScore;
        boolean approved;

        boolean anyFailed = results.isEmpty() || results.stream().anyMatch(Optional::isEmpty);
        if (anyFailed) {
            // Fail-safe: without all three opinions the request cannot be approved.
            finalScore = 0;
            approved = false;
        } else {
            List<RiskScore> scores = results.stream().map(Optional::get).toList();
            boolean blacklisted = scores.stream().anyMatch(RiskScore::isBlacklisted);
            if (blacklisted) {
                finalScore = 0;
                approved = false;
            } else {
                finalScore = scores.stream().mapToInt(RiskScore::score).sum() / scores.size();
                approved = finalScore >= APPROVAL_THRESHOLD;
            }
        }

        long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000;
        return new ScoringVerdict(TRACE_PREFIX + UUID.randomUUID(), request, finalScore, approved, elapsedMs);
    }
}
