package gr.energy.billform.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.validation.ValidationAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class DocumentPropertiesTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(ValidationAutoConfiguration.class))
            .withUserConfiguration(Enable.class)
            .withPropertyValues(
                    "app.document.max-pages=2",
                    "app.document.max-long-edge-px=2576",
                    "app.document.max-page-pixels=3600000",
                    "app.document.jpeg-quality=0.85",
                    "app.document.max-source-pixels=50000000");

    @Test
    void validSettingsBind() {
        contextRunner.run(context -> assertThat(context.getBean(DocumentProperties.class).maxPages()).isEqualTo(2));
    }

    @Test
    void invalidSettingStopsStartup() {
        contextRunner.withPropertyValues("app.document.jpeg-quality=1.5")
                .run(context -> assertThat(context).hasFailed());
    }

    @EnableConfigurationProperties(DocumentProperties.class)
    static class Enable {
    }
}
