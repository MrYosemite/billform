package gr.energy.billform.config;

import javax.sql.DataSource;
import java.nio.file.Path;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.jdbc.DataSourceBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The embedded H2 database, in one file under the project folder: no setup, and the same file whichever
 * directory the app is started from. Flyway creates and migrates the schema at startup.
 */
@Configuration
class DatabaseConfig {

    private static final Logger log = LoggerFactory.getLogger(DatabaseConfig.class);

    @Bean
    DataSource dataSource(DatabaseProperties database) {
        Path file = ProjectRoot.resolve(database.file());
        log.info("Submissions are saved in the database at {}.mv.db", file);
        return DataSourceBuilder.create().url("jdbc:h2:file:" + file).username("sa").password("").build();
    }
}
