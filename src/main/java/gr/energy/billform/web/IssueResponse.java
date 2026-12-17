package gr.energy.billform.web;

import gr.energy.billform.domain.IssueCode;
import gr.energy.billform.domain.ValidationIssue;
import java.util.Map;

/** One reason to check a field: a stable code the page translates, its parameters, and the English text. */
record IssueResponse(IssueCode code, Map<String, String> params, String message) {

    static IssueResponse from(ValidationIssue issue) {
        return new IssueResponse(issue.code(), issue.params(), issue.message());
    }
}
