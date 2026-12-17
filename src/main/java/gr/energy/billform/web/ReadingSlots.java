package gr.energy.billform.web;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Bulkhead: each user may have at most {@code maxParallel} readings running at once, the same number the
 * page sends at once. The page's limit protects nothing on its own, since anyone logged in can post
 * to the API directly, and each reading is a paid model call and a decoded image in memory. A reading
 * over the limit is refused at once (429), not queued, so a script cannot pile up work.
 *
 * <p>Per user, not one count for the app: one operator's upload should not hold up another's. The map
 * only ever holds the configured usernames, since only a logged-in user reaches a reading. A rate
 * limiting library (Resilience4j, Bucket4j) was rejected: a semaphore per user is all this needs.
 */
@Component
@EnableConfigurationProperties(UploadLimits.class)
class ReadingSlots {

    private final int maxParallel;
    private final Map<String, Semaphore> slots = new ConcurrentHashMap<>();

    ReadingSlots(UploadLimits limits) {
        this.maxParallel = Objects.requireNonNull(limits, "limits").maxParallel();
    }

    /** Takes a slot for this user, or answers false if all of theirs are in use; a taken slot must be released. */
    boolean tryAcquire(String username) {
        return slotsOf(username).tryAcquire();
    }

    void release(String username) {
        slotsOf(username).release();
    }

    int maxParallel() {
        return maxParallel;
    }

    private Semaphore slotsOf(String username) {
        return slots.computeIfAbsent(username, name -> new Semaphore(maxParallel));
    }
}
