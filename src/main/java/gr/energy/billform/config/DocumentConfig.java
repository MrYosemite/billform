package gr.energy.billform.config;

import gr.energy.billform.application.DocumentConverter;
import gr.energy.billform.application.DocumentPreprocessor;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Wires the plain-Java application service to every {@link DocumentConverter} bean.
 */
@Configuration
class DocumentConfig {

    @Bean
    DocumentPreprocessor documentPreprocessor(List<DocumentConverter> converters) {
        return new DocumentPreprocessor(converters);
    }
}
