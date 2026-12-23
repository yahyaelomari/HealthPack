package com.yahyaelomari.healthpack.common.correlation;

import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.MDC;

/**
 * One ID for everything a single click causes, in every service it reaches. The gateway hands it
 * out, REST and gRPC carry it along, and every log line shows it, so one search finds the whole story.
 */
public final class CorrelationId {

    /** The HTTP header, also sent back to the caller so they can quote it when they report a problem. */
    public static final String HEADER = "X-Correlation-Id";

    /** Its name in the logs. */
    public static final String LOG_KEY = "correlationId";

    // A caller's own ID ends up in our logs, so it may not hold a line break or anything else that forges one.
    private static final Pattern SAFE = Pattern.compile("[A-Za-z0-9-]{8,64}");

    private CorrelationId() {}

    /** The ID that came with the request if it can be trusted in a log line, otherwise a new one. */
    public static String acceptOrCreate(String received) {
        return received != null && SAFE.matcher(received).matches()
                ? received
                : UUID.randomUUID().toString();
    }

    /** The ID of the work this thread is doing, or null outside any request. */
    public static String current() {
        return MDC.get(LOG_KEY);
    }

    /** Puts the ID on this thread's log lines until the result is closed. */
    public static MDC.MDCCloseable open(String id) {
        return MDC.putCloseable(LOG_KEY, id);
    }
}
