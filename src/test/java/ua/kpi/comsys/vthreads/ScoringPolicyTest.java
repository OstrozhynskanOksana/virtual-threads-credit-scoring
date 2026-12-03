package ua.kpi.comsys.vthreads;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScoringPolicyTest {

    private static final CreditRequest REQUEST = new CreditRequest("1234567890", new BigDecimal("20000.00"), 12);

    private static Optional<RiskScore> score(int value, boolean blacklisted) {
        return Optional.of(new RiskScore("agency", value, blacklisted));
    }

    @Test
    void approvesWhenAverageReachesThreshold() {
        ScoringVerdict verdict = ScoringPolicy.decide(REQUEST,
                List.of(score(600, false), score(650, false), score(700, false)), System.nanoTime());

        assertEquals(650, verdict.finalScore());
        assertTrue(verdict.approved());
        assertSame(REQUEST, verdict.request());
        assertTrue(verdict.traceId().startsWith("TRACE-FIN-"));
    }

    @Test
    void declinesWhenAverageIsBelowThreshold() {
        ScoringVerdict verdict = ScoringPolicy.decide(REQUEST,
                List.of(score(600, false), score(650, false), score(698, false)), System.nanoTime());

        assertEquals(649, verdict.finalScore());
        assertFalse(verdict.approved());
    }

    @Test
    void blacklistResetsScoreAndDeclines() {
        ScoringVerdict verdict = ScoringPolicy.decide(REQUEST,
                List.of(score(850, false), score(850, true), score(850, false)), System.nanoTime());

        assertEquals(0, verdict.finalScore());
        assertFalse(verdict.approved());
    }

    @Test
    void failedAgencyLeadsToFailSafeDecline() {
        ScoringVerdict verdict = ScoringPolicy.decide(REQUEST,
                List.of(score(850, false), Optional.empty(), score(850, false)), System.nanoTime());

        assertEquals(0, verdict.finalScore());
        assertFalse(verdict.approved());
    }
}
