package gr.energy.billform.web;

import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * How many bills one upload may hold and how many of them are read at once. The page asks for these, so
 * they are set in one place (application.yml); see the README on why the demo stops at 10.
 *
 * @param maxFiles    the most files one upload may hold
 * @param maxParallel the most readings (model calls) running at once
 */
@Validated
@ConfigurationProperties("app.upload")
record UploadLimits(@Min(1) int maxFiles, @Min(1) int maxParallel) {
}
