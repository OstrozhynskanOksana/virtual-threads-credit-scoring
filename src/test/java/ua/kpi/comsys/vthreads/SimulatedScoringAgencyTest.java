package ua.kpi.comsys.vthreads;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SimulatedScoringAgencyTest {

    private static final CreditRequest REQUEST = new CreditRequest("1234567890", new BigDecimal("15000.00"), 36);

    @Test
    void generatesScoreInAllowedRange() {
        SimulatedScoringAgency agency = new SimulatedScoringAgency("Test", 0, 0, 0.0, 0.0);
        for (int i = 0; i < 1_000; i++) {
            RiskScore score = agency.assess(REQUEST);
            assertTrue(score.score() >= 300 && score.score() <= 850, "score " + score.score());
            assertFalse(score.isBlacklisted());
            assertEquals("Test", score.agencyName());
        }
    }

    @Test
    void failsWithAgencyUnavailableException() {
        SimulatedScoringAgency agency = new SimulatedScoringAgency("Test", 0, 0, 0.0, 1.0);
        assertThrows(AgencyUnavailableException.class, () -> agency.assess(REQUEST));
    }

    @Test
    void delayStaysWithinRange() {
        SimulatedScoringAgency agency = new SimulatedScoringAgency("Test", 50, 80, 0.0, 0.0);
        long start = System.nanoTime();
        agency.assess(REQUEST);
        long elapsedMs = (System.nanoTime() - start) / 1_000_000;
        assertTrue(elapsedMs >= 50 && elapsedMs < 200, "took " + elapsedMs + " ms");
    }
}
