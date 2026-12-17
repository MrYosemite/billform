package gr.energy.billform.web;

import gr.energy.billform.application.ExtractBillUseCase;
import gr.energy.billform.application.PriorSubmissions;
import gr.energy.billform.domain.BillReading;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.security.Principal;
import java.util.Objects;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.ErrorResponseException;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Reads an uploaded bill and answers with the pre-filled form, and any earlier submission it repeats. Nothing is stored. */
@RestController
class ReadingController {

    private final ExtractBillUseCase extractBill;
    private final PriorSubmissions priorSubmissions;
    private final ReadingSlots slots;

    ReadingController(ExtractBillUseCase extractBill, PriorSubmissions priorSubmissions, ReadingSlots slots) {
        this.extractBill = Objects.requireNonNull(extractBill, "extractBill");
        this.priorSubmissions = Objects.requireNonNull(priorSubmissions, "priorSubmissions");
        this.slots = Objects.requireNonNull(slots, "slots");
    }

    @PostMapping(path = "/api/readings", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    BillReadingResponse read(@RequestParam("file") MultipartFile file, HttpServletRequest request, Principal user)
            throws IOException {
        if (file.isEmpty()) {
            throw new ErrorResponseException(HttpStatus.BAD_REQUEST, ApiExceptionHandler.emptyFileProblem(), null);
        }
        if (!slots.tryAcquire(user.getName())) {
            throw new ErrorResponseException(HttpStatus.TOO_MANY_REQUESTS,
                    ApiExceptionHandler.tooManyReadingsProblem(slots.maxParallel()), null);
        }
        try {
            BillReading reading = extractBill.extract(file.getBytes());
            return BillReadingResponse.from(reading,
                    priorSubmissions.find(reading.bill().toForm()).map(match -> PriorSubmissionResponse.from(match, request)));
        } finally {
            slots.release(user.getName());
        }
    }
}
