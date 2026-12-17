package gr.energy.billform.web;

import gr.energy.billform.application.SubmissionRepository;
import gr.energy.billform.application.SubmitFormUseCase;
import jakarta.validation.Valid;
import java.security.Principal;
import java.util.List;
import java.util.Objects;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Takes the form the user corrected and submits; a form with issues is refused with the fields to correct.
 * Also lists what was saved, for the submissions view; it shows personal data, so only ADMIN may call it.
 */
@RestController
class SubmissionController {

    private final SubmitFormUseCase submitForm;
    private final SubmissionRepository repository;

    SubmissionController(SubmitFormUseCase submitForm, SubmissionRepository repository) {
        this.submitForm = Objects.requireNonNull(submitForm, "submitForm");
        this.repository = Objects.requireNonNull(repository, "repository");
    }

    @GetMapping("/api/submissions")
    List<SubmissionView> list() {
        return repository.findAll().stream().map(SubmissionView::from).toList();
    }

    @PostMapping("/api/submissions")
    @ResponseStatus(HttpStatus.CREATED)
    SubmissionResponse submit(@Valid @RequestBody SubmissionRequest request, Principal user) {
        return SubmissionResponse.from(submitForm.submit(
                request.form().toForm(), request.extractedForm(), request.confirmDuplicate(), user.getName()));
    }
}
