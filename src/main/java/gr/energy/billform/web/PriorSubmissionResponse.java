package gr.energy.billform.web;

import gr.energy.billform.application.PriorSubmissions;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.util.UUID;

/**
 * An earlier submission the bill repeats: the code the page translates, and its reference, date and holder
 * for an admin only. An operator gets the warning alone, so the check cannot be used to look up saved data.
 */
record PriorSubmissionResponse(PriorSubmissions.Kind code, UUID reference, Instant submittedAt, String earlierHolder) {

    static final String ADMIN = "ADMIN";

    static PriorSubmissionResponse from(PriorSubmissions.Match match, HttpServletRequest request) {
        return request.isUserInRole(ADMIN)
                ? new PriorSubmissionResponse(match.kind(), match.reference(), match.submittedAt(), match.earlierHolder())
                : new PriorSubmissionResponse(match.kind(), null, null, null);
    }
}
