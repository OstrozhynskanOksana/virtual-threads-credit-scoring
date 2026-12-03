package ua.kpi.comsys.vthreads;

/**
 * A scoring engine that owns threads and must be closed after use.
 */
public interface ClosableScoringEngine extends FinancialScoringEngine, AutoCloseable {

    @Override
    void close();
}
