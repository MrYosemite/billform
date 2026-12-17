package gr.energy.billform.config;

import gr.energy.billform.BillFormApplication;
import java.net.URISyntaxException;
import java.nio.file.FileSystemNotFoundException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.CodeSource;
import java.util.Optional;

/**
 * Resolves a relative path in the settings against the project folder (the one holding pom.xml), so
 * data/billform-db is the same file whichever directory the app was started from. Outside a project,
 * as when the jar is copied elsewhere, it falls back to the working directory.
 */
final class ProjectRoot {

    private static final String BUILD_FILE = "pom.xml";

    private ProjectRoot() {
    }

    static Path resolve(Path configured) {
        if (configured.isAbsolute()) {
            return configured.normalize();
        }
        Path root = find().orElse(Path.of("").toAbsolutePath());
        return root.resolve(configured).normalize();
    }

    /** The nearest folder above the app's classes (target/classes, or the jar in target/) with a pom.xml. */
    private static Optional<Path> find() {
        CodeSource source = BillFormApplication.class.getProtectionDomain().getCodeSource();
        if (source == null) {
            return Optional.empty();
        }
        Path folder;
        try {
            folder = Path.of(source.getLocation().toURI());
        } catch (URISyntaxException | IllegalArgumentException | FileSystemNotFoundException e) {
            // Inside a packaged jar the classes have no folder of their own: the working directory will do.
            return Optional.empty();
        }
        for (Path candidate = folder; candidate != null; candidate = candidate.getParent()) {
            if (Files.isRegularFile(candidate.resolve(BUILD_FILE))) {
                return Optional.of(candidate);
            }
        }
        return Optional.empty();
    }
}
