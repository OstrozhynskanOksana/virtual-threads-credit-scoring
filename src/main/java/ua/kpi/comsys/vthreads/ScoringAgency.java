package ua.kpi.comsys.vthreads;

/**
 * An external rating agency. Calls are blocking and may fail with {@link AgencyUnavailableException}.
 */
public interface ScoringAgency {

    String name();

    RiskScore assess(CreditRequest request);
}
