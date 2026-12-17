package gr.energy.billform.extraction;

/**
 * The HTTP statuses after which the same request may still succeed: timeout, conflict, rate limit and
 * server error. Both vendors' SDKs retry these by default; the adapters report them as retryable so
 * that the app's own retry makes that choice instead.
 */
final class RetryableStatus {

    private static final int REQUEST_TIMEOUT = 408;
    private static final int CONFLICT = 409;
    private static final int TOO_MANY_REQUESTS = 429;
    private static final int FIRST_SERVER_ERROR = 500;

    private RetryableStatus() {
    }

    static boolean isRetryable(int status) {
        return status == REQUEST_TIMEOUT || status == CONFLICT || status == TOO_MANY_REQUESTS || status >= FIRST_SERVER_ERROR;
    }
}
