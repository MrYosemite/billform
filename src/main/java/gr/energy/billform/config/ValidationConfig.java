package gr.energy.billform.config;

import gr.energy.billform.validation.FormValidator;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * One form validator for the whole app: the reading of a bill and the submitted form are checked by the
 * same rules.
 */
@Configuration
class ValidationConfig {

    @Bean
    FormValidator formValidator() {
        return FormValidator.standard();
    }
}
