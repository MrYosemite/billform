package gr.energy.billform.web;

import java.util.Objects;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.util.unit.DataSize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** The upload limits the page applies before it sends anything, so each is set in one place. */
@RestController
@EnableConfigurationProperties(UploadLimits.class)
class UploadLimitsController {

    /**
     * @param maxFileBytes the largest file the server takes, to check before sending
     * @param maxFileSize  the same limit as the setting is written (20MB), to show
     */
    record Limits(int maxFiles, int maxParallel, long maxFileBytes, String maxFileSize) {
    }

    private final Limits limits;

    UploadLimitsController(UploadLimits upload, @Value("${spring.servlet.multipart.max-file-size}") String maxFileSize) {
        Objects.requireNonNull(upload, "upload");
        this.limits = new Limits(upload.maxFiles(), upload.maxParallel(), DataSize.parse(maxFileSize).toBytes(), maxFileSize);
    }

    @GetMapping("/api/upload-limits")
    Limits limits() {
        return limits;
    }
}
