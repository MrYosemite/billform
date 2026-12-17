package gr.energy.billform.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Guards the architecture rule that the domain, subpackages included, depends on nothing but the JDK.
 */
class DomainHasNoFrameworkImportsTest {

    /** Maven Surefire sets {@code basedir} to the project root; IDEs usually run from there too. */
    private static final Path PROJECT_ROOT = Path.of(System.getProperty("basedir", ""));
    private static final Path DOMAIN_SOURCES = PROJECT_ROOT.resolve("src/main/java/gr/energy/billform/domain");
    private static final String IMPORT = "import ";
    private static final String STATIC = "static ";

    @Test
    void domainImportsOnlyJdkAndItself() throws IOException {
        assertThat(DOMAIN_SOURCES).as("domain source folder").isDirectory();

        List<String> foreignImports;
        try (Stream<Path> files = Files.walk(DOMAIN_SOURCES)) {
            foreignImports = files
                    .filter(file -> file.toString().endsWith(".java"))
                    .flatMap(DomainHasNoFrameworkImportsTest::lines)
                    .map(String::strip)
                    .filter(line -> line.startsWith(IMPORT))
                    .filter(line -> !isAllowed(importedName(line)))
                    .toList();
        }

        assertThat(foreignImports).isEmpty();
    }

    private static String importedName(String importLine) {
        String name = importLine.substring(IMPORT.length()).strip();
        return name.startsWith(STATIC) ? name.substring(STATIC.length()).strip() : name;
    }

    private static boolean isAllowed(String importedName) {
        return importedName.startsWith("java.") || importedName.startsWith("gr.energy.billform.domain.");
    }

    private static Stream<String> lines(Path file) {
        try {
            return Files.readAllLines(file).stream();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
