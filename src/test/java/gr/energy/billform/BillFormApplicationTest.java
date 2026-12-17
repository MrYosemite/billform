package gr.energy.billform;

import static org.assertj.core.api.Assertions.assertThat;

import gr.energy.billform.application.DocumentPreprocessor;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/** Starts the real application context and runs a sample bill through the wired preprocessing. */
@SpringBootTest
class BillFormApplicationTest {

    @Autowired
    private DocumentPreprocessor preprocessor;

    @Test
    void wiredPreprocessorRendersASampleBillWithTheConfiguredLimits() throws IOException {
        byte[] bill = Files.readAllBytes(Path.of(System.getProperty("basedir", ""), "samples/sample_2.pdf"));

        assertThat(preprocessor.toPageImages(bill)).hasSize(2);
    }
}
