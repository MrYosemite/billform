package gr.energy.billform.web;

import gr.energy.billform.application.DuplicateSubmissionException;
import gr.energy.billform.application.ExtractionException;
import gr.energy.billform.application.InvalidFormException;
import gr.energy.billform.application.UnreadableDocumentException;
import gr.energy.billform.application.UnsupportedDocumentException;
import gr.energy.billform.domain.ValidationIssue;
import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Every error the API answers is a problem detail (RFC 9457): {@code status}, {@code title}, an English
 * {@code detail} for API clients, the request path as {@code instance}, and a stable {@code code} (with
 * {@code params} where it has any) that the page shows in the user's language. A form with issues also
 * lists them by field. Spring's own errors (a missing file, a wrong content type, a body that is not
 * JSON) come out in the same shape through {@link ResponseEntityExceptionHandler}.
 *
 * <p>The messages shown are the app's own; nothing a user uploaded or typed is echoed or logged.
 */
@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    /** The problem detail's property that names what went wrong, for the page to translate. */
    static final String CODE = "code";
    private static final String PARAMS = "params";

    /** As the setting is written, for example 20MB: converting it could round 500KB down to 0 MB. */
    private final String maxFileSize;

    ApiExceptionHandler(@Value("${spring.servlet.multipart.max-file-size}") String maxFileSize) {
        this.maxFileSize = maxFileSize;
    }

    /**
     * The answer to an exception thrown while a bill is read. The handlers below send it to the page; the
     * measurement runner records it for the test set, so both see the same status and code.
     */
    public static ProblemDetail readingProblem(Exception e) {
        return switch (e) {
            case UnsupportedDocumentException unsupported -> rejectedUpload(HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                    "Unsupported file type", unsupported.getMessage(), "UNSUPPORTED_FILE_TYPE");
            case UnreadableDocumentException unreadable -> {
                ProblemDetail problem = rejectedUpload(HttpStatus.UNPROCESSABLE_ENTITY, "Unreadable file", unreadable.getMessage(),
                        unreadable.problem().name());
                if (!unreadable.params().isEmpty()) {
                    problem.setProperty(PARAMS, unreadable.params());
                }
                yield problem;
            }
            // Already logged, with each model call, by the reader and the meter.
            case ExtractionException notRead -> problem(HttpStatus.SERVICE_UNAVAILABLE, "The bill could not be read automatically",
                    notRead.getMessage(), "MODEL_" + notRead.failure().name());
            default -> unexpectedProblem(e);
        };
    }

    /** An upload with no bytes, answered before anything is read. */
    public static ProblemDetail emptyFileProblem() {
        return rejectedUpload(HttpStatus.BAD_REQUEST, "Empty file", "The file is empty.", "EMPTY_FILE");
    }

    /** A reading over the user's limit of readings at once; see {@link ReadingSlots}. */
    static ProblemDetail tooManyReadingsProblem(int maxParallel) {
        ProblemDetail problem = rejectedUpload(HttpStatus.TOO_MANY_REQUESTS, "Too many readings at once",
                "At most " + maxParallel + " bills of yours are read at once. Try again when one has finished.", "TOO_MANY_READINGS");
        problem.setProperty(PARAMS, Map.of("max", maxParallel));
        return problem;
    }

    @ExceptionHandler
    ProblemDetail unsupported(UnsupportedDocumentException e) {
        return readingProblem(e);
    }

    @ExceptionHandler
    ProblemDetail unreadable(UnreadableDocumentException e) {
        return readingProblem(e);
    }

    @ExceptionHandler
    ProblemDetail notRead(ExtractionException e) {
        return readingProblem(e);
    }

    @ExceptionHandler
    ProblemDetail invalidForm(InvalidFormException e) {
        ProblemDetail problem = problem(HttpStatus.UNPROCESSABLE_ENTITY, "The form needs corrections",
                "Correct the highlighted fields and submit again.", "INVALID_FORM");
        Map<String, List<IssueResponse>> issues = new LinkedHashMap<>();
        for (ValidationIssue issue : e.issues()) {
            issues.computeIfAbsent(issue.field().formName(), field -> new ArrayList<>()).add(IssueResponse.from(issue));
        }
        problem.setProperty("issues", issues);
        return problem;
    }

    /** The page shows the earlier submission and offers to submit anyway, with confirmDuplicate. */
    @ExceptionHandler
    ProblemDetail duplicate(DuplicateSubmissionException e, HttpServletRequest request) {
        ProblemDetail problem = problem(HttpStatus.CONFLICT, "Submitted before",
                "This form repeats an earlier submission. Send it again with confirmDuplicate true to save it anyway.",
                e.match().kind().name());
        problem.setProperty("priorSubmission", PriorSubmissionResponse.from(e.match(), request));
        return problem;
    }

    /** An upload that is not a well-formed multipart request, for example one cut off on the way. */
    @ExceptionHandler
    ProblemDetail brokenUpload(MultipartException e) {
        return rejectedUpload(HttpStatus.BAD_REQUEST, "Broken upload", "The upload could not be received. Try again.", "BROKEN_UPLOAD");
    }

    /** Its message may hold anything, the user's data included: only the type and where it was thrown. */
    @ExceptionHandler
    ProblemDetail unexpected(Exception e) {
        return unexpectedProblem(e);
    }

    private static ProblemDetail unexpectedProblem(Exception e) {
        StackTraceElement[] trace = e.getStackTrace();
        log.error("Unexpected {} at {}", e.getClass().getName(), trace.length > 0 ? trace[0] : "an unknown place");
        return problem(HttpStatus.INTERNAL_SERVER_ERROR, "Unexpected error",
                "Something went wrong on the server. Try again, or fill in the form by hand.", "UNEXPECTED");
    }

    @Override
    protected ResponseEntity<Object> handleMaxUploadSizeExceededException(
            MaxUploadSizeExceededException e, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        ProblemDetail problem = rejectedUpload(HttpStatus.PAYLOAD_TOO_LARGE, "File too large",
                "The file is larger than " + maxFileSize + ". Upload a smaller copy of the bill.", "FILE_TOO_LARGE");
        problem.setProperty(PARAMS, Map.of("limit", maxFileSize));
        return handleExceptionInternal(e, problem, headers, HttpStatus.PAYLOAD_TOO_LARGE, request);
    }

    /** One line per rejected upload, so the log shows every request, not only those that reached a model. */
    private static ProblemDetail rejectedUpload(HttpStatus status, String title, String detail, String code) {
        log.info("Upload rejected: {} {}", status.value(), code);
        return problem(status, title, detail, code);
    }

    private static ProblemDetail problem(HttpStatus status, String title, String detail, String code) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(title);
        problem.setProperty(CODE, code);
        return problem;
    }
}
