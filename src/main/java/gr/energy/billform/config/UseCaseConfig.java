package gr.energy.billform.config;

import gr.energy.billform.application.BillReader;
import gr.energy.billform.application.DocumentPreprocessor;
import gr.energy.billform.application.ExtractBillUseCase;
import gr.energy.billform.application.PriorSubmissions;
import gr.energy.billform.application.SubmissionRepository;
import gr.energy.billform.application.SubmitFormUseCase;
import gr.energy.billform.validation.FormValidator;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Wires the plain-Java use cases the web layer calls. */
@Configuration
class UseCaseConfig {

    @Bean
    ExtractBillUseCase extractBillUseCase(DocumentPreprocessor preprocessor, BillReader reader) {
        return new ExtractBillUseCase(preprocessor, reader);
    }

    @Bean
    PriorSubmissions priorSubmissions(SubmissionRepository repository) {
        return new PriorSubmissions(repository);
    }

    @Bean
    SubmitFormUseCase submitFormUseCase(FormValidator validator, SubmissionRepository repository, PriorSubmissions prior) {
        return new SubmitFormUseCase(validator, repository, prior, Clock.systemUTC());
    }
}
