package gr.energy.billform.config;

import jakarta.validation.constraints.NotNull;
import java.nio.file.Path;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Where the embedded database keeps its file. A relative path is resolved against the project folder.
 *
 * @param file the database file without H2's ".mv.db" ending
 */
@Validated
@ConfigurationProperties("app.database")
record DatabaseProperties(@NotNull Path file) {
}
