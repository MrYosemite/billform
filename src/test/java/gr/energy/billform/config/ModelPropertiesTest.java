package gr.energy.billform.config;

import static org.assertj.core.api.Assertions.assertThat;

import gr.energy.billform.extraction.ModelProvider;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.validation.ValidationAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class ModelPropertiesTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(ValidationAutoConfiguration.class))
            .withUserConfiguration(Enable.class)
            .withPropertyValues(
                    "app.model.provider=gemini",
                    "app.model.name=gemini-3.5-flash-lite",
                    "app.model.effort=minimal",
                    "app.model.second-reading.provider=gemini",
                    "app.model.second-reading.name=gemini-3.8-flash",
                    "app.model.second-reading.effort=low",
                    "app.model.second-reading.timeout=60s",
                    "app.model.max-tokens=16000",
                    "app.model.timeout=20s",
                    "app.model.retry-backoff=2s");

    @Test
    void validSettingsBind() {
        contextRunner.run(context -> {
            ModelProperties model = context.getBean(ModelProperties.class);
            assertThat(model.provider()).isEqualTo(ModelProvider.GEMINI);
            assertThat(model.effort()).isEqualTo(ModelProperties.Effort.MINIMAL);
            assertThat(model.secondReadingIfSet()).contains(new ModelProperties.SecondReading(
                    ModelProvider.GEMINI, "gemini-3.8-flash", ModelProperties.Effort.LOW, Duration.ofSeconds(60)));
            assertThat(model.timeout()).isEqualTo(Duration.ofSeconds(20));
            assertThat(model.retryBackoff()).isEqualTo(Duration.ofSeconds(2));
        });
    }

    @Test
    void theSecondReadingIsOptional() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(ValidationAutoConfiguration.class))
                .withUserConfiguration(Enable.class)
                .withPropertyValues(
                        "app.model.provider=gemini",
                        "app.model.name=gemini-3.5-flash-lite",
                        "app.model.effort=minimal",
                        "app.model.max-tokens=16000",
                        "app.model.timeout=60s",
                        "app.model.retry-backoff=2s")
                .run(context -> assertThat(context.getBean(ModelProperties.class).secondReadingIfSet()).isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "app.model.provider=",
        "app.model.provider=openai",
        "app.model.name= ",
        "app.model.effort=extreme",
        "app.model.max-tokens=1000",
        "app.model.max-tokens=128001",
        "app.model.timeout=0s",
        "app.model.retry-backoff=-1s",
        "app.model.second-reading.provider=",
        "app.model.second-reading.name= ",
        "app.model.second-reading.effort=extreme",
        "app.model.second-reading.timeout=0s"})
    void invalidSettingStopsStartup(String setting) {
        contextRunner.withPropertyValues(setting).run(context -> assertThat(context).hasFailed());
    }

    @EnableConfigurationProperties(ModelProperties.class)
    static class Enable {
    }
}
