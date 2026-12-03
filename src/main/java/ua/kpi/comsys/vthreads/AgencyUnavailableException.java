package ua.kpi.comsys.vthreads;

/**
 * Thrown when an agency call fails (simulated network error or interruption).
 */
public class AgencyUnavailableException extends RuntimeException {

    @java.io.Serial
    private static final long serialVersionUID = 1L;

    public AgencyUnavailableException(String message) {
        super(message);
    }

    public AgencyUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
