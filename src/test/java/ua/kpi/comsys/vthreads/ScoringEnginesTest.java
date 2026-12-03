package ua.kpi.comsys.vthreads;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The same scenarios are checked for all three implementations.
 */
class ScoringEnginesTest {

    enum EngineType {
        THREAD_POOL(agencies -> new ThreadPoolScoringEngine(agencies, 10)),
        COMPLETABLE_FUTURE(agencies -> new CompletableFutureScoringEngine(agencies, 10)),
        VIRTUAL_THREADS(VirtualThreadScoringEngine::new);

        private final Function<List<ScoringAgency>, ClosableScoringEngine> factory;

        EngineType(Function<List<ScoringAgency>, ClosableScoringEngine> factory) {
            this.factory = factory;
        }
    }

    private static final CreditRequest VALID = new CreditRequest("1234567890", new BigDecimal("15000.00"), 36);

    private ClosableScoringEngine engine;

    @AfterEach
    void closeEngine() {
        if (engine != null) {
            engine.close();
        }
    }

    private static ScoringAgency fixed(String name, int score, boolean blacklisted, long delayMs) {
        return new ScoringAgency() {
            @Override
            public String name() {
                return name;
            }

            @Override
            public RiskScore assess(CreditRequest request) {
                sleep(delayMs);
                return new RiskScore(name, score, blacklisted);
            }
        };
    }

    private static ScoringAgency failing(String name) {
        return new ScoringAgency() {
            @Override
            public String name() {
                return name;
            }

            @Override
            public RiskScore assess(CreditRequest request) {
                throw new AgencyUnavailableException(name + ": connection timeout");
            }
        };
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AgencyUnavailableException("interrupted", e);
        }
    }

    @ParameterizedTest
    @EnumSource(EngineType.class)
    void approvesGoodBorrower(EngineType type) {
        engine = type.factory.apply(List.of(
                fixed("A", 700, false, 5), fixed("B", 720, false, 5), fixed("C", 740, false, 5)));

        ScoringVerdict verdict = engine.evaluateRequest(VALID);

        assertEquals(720, verdict.finalScore());
        assertTrue(verdict.approved());
        assertTrue(verdict.traceId().startsWith("TRACE-FIN-"));
        assertEquals(VALID, verdict.request());
    }

    @ParameterizedTest
    @EnumSource(EngineType.class)
    void declinesBlacklistedBorrower(EngineType type) {
        engine = type.factory.apply(List.of(
                fixed("A", 800, false, 5), fixed("B", 800, false, 5), fixed("C", 800, true, 5)));

        ScoringVerdict verdict = engine.evaluateRequest(VALID);

        assertEquals(0, verdict.finalScore());
        assertFalse(verdict.approved());
    }

    @ParameterizedTest
    @EnumSource(EngineType.class)
    void survivesAgencyFailure(EngineType type) {
        engine = type.factory.apply(List.of(
                fixed("A", 800, false, 5), failing("B"), fixed("C", 800, false, 5)));

        ScoringVerdict verdict = engine.evaluateRequest(VALID);

        assertEquals(0, verdict.finalScore());
        assertFalse(verdict.approved());
    }

    @ParameterizedTest
    @EnumSource(EngineType.class)
    void rejectsInvalidRequestBeforeCallingAgencies(EngineType type) {
        engine = type.factory.apply(List.of(failing("A")));

        CreditRequest invalid = new CreditRequest("12345", new BigDecimal("15000.00"), 36);
        assertThrows(IllegalArgumentException.class, () -> engine.evaluateRequest(invalid));
    }

    @ParameterizedTest
    @EnumSource(EngineType.class)
    @Timeout(5)
    void callsAgenciesInParallel(EngineType type) {
        engine = type.factory.apply(List.of(
                fixed("A", 700, false, 300), fixed("B", 700, false, 300), fixed("C", 700, false, 300)));

        ScoringVerdict verdict = engine.evaluateRequest(VALID);

        // sequential calls would take at least 900 ms
        assertTrue(verdict.processingTimeMs() < 800, "took " + verdict.processingTimeMs() + " ms");
    }

    @ParameterizedTest
    @EnumSource(value = EngineType.class, names = "VIRTUAL_THREADS")
    @Timeout(10)
    void virtualThreadsHandleThousandsOfConcurrentRequests(EngineType type) throws Exception {
        engine = type.factory.apply(List.of(
                fixed("A", 700, false, 200), fixed("B", 700, false, 200), fixed("C", 700, false, 200)));

        int requests = 5_000;
        long start = System.nanoTime();
        List<Future<ScoringVerdict>> results = new ArrayList<>(requests);
        try (ExecutorService clients = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < requests; i++) {
                results.add(clients.submit(() -> engine.evaluateRequest(VALID)));
            }
        }
        long elapsedMs = (System.nanoTime() - start) / 1_000_000;

        for (Future<ScoringVerdict> result : results) {
            assertTrue(result.get().approved());
        }
        // 15 000 blocking calls of 200 ms would take minutes on a small OS thread pool
        assertTrue(elapsedMs < 5_000, "took " + elapsedMs + " ms");
    }
}
