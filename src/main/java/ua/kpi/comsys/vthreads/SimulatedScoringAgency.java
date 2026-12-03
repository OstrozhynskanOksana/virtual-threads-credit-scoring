package ua.kpi.comsys.vthreads;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Simulates a remote rating agency: blocking I/O via {@link Thread#sleep(long)},
 * a random score in [300, 850] and occasional blacklist hits or failures.
 */
public final class SimulatedScoringAgency implements ScoringAgency {

    public static final int MIN_SCORE = 300;
    public static final int MAX_SCORE = 850;
    public static final long MIN_DELAY_MS = 300;
    public static final long MAX_DELAY_MS = 700;

    private final String name;
    private final long minDelayMs;
    private final long maxDelayMs;
    private final double blacklistProbability;
    private final double failureProbability;

    public SimulatedScoringAgency(String name, long minDelayMs, long maxDelayMs,
                                  double blacklistProbability, double failureProbability) {
        if (minDelayMs < 0 || maxDelayMs < minDelayMs) {
            throw new IllegalArgumentException("Invalid delay range: " + minDelayMs + ".." + maxDelayMs);
        }
        this.name = name;
        this.minDelayMs = minDelayMs;
        this.maxDelayMs = maxDelayMs;
        this.blacklistProbability = blacklistProbability;
        this.failureProbability = failureProbability;
    }

    /**
     * The three agencies from the variant with realistic delays (300-700 ms),
     * 2% blacklist hits and 3% simulated I/O failures.
     */
    public static List<ScoringAgency> defaultAgencies() {
        return List.of(
                new SimulatedScoringAgency("Bureau CreditHistory", MIN_DELAY_MS, MAX_DELAY_MS, 0.02, 0.03),
                new SimulatedScoringAgency("BankInternalScoring", MIN_DELAY_MS, MAX_DELAY_MS, 0.02, 0.03),
                new SimulatedScoringAgency("BlacklistRegistry", MIN_DELAY_MS, MAX_DELAY_MS, 0.02, 0.03)
        );
    }

    @Override
    public String name() {
        return name;
    }

    @Override
    public RiskScore assess(CreditRequest request) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        try {
            Thread.sleep(random.nextLong(minDelayMs, maxDelayMs + 1));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AgencyUnavailableException(name + " call was interrupted", e);
        }
        if (random.nextDouble() < failureProbability) {
            throw new AgencyUnavailableException(name + ": connection timeout");
        }
        int score = random.nextInt(MIN_SCORE, MAX_SCORE + 1);
        boolean blacklisted = random.nextDouble() < blacklistProbability;
        return new RiskScore(name, score, blacklisted);
    }
}
