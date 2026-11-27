package com.android.inputmethod.latin.translateboard;

import java.io.IOException;

/** The translation service refused because of too many requests (HTTP 429). */
public final class RateLimitedException extends IOException {
    /** How long to wait before trying again, or -1 if the service did not say. */
    public final long waitMs;

    public RateLimitedException(final long waitMs) {
        super("HTTP 429 (rate limited)");
        this.waitMs = waitMs;
    }
}
