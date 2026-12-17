package gr.energy.billform.web;

import org.springframework.context.annotation.Import;
import java.util.UUID;
import java.util.Optional;
import java.time.Instant;
import gr.energy.billform.application.PriorSubmissions;
import java.util.Map;
import gr.energy.billform.domain.IssueCode;
import gr.energy.billform.application.DocumentProblem;
import gr.energy.billform.application.ExtractionFailure;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import gr.energy.billform.application.ExtractBillUseCase;
import gr.energy.billform.application.ExtractionException;
import gr.energy.billform.application.UnreadableDocumentException;
import gr.energy.billform.application.UnsupportedDocumentException;
import gr.energy.billform.domain.BillReading;
import gr.energy.billform.domain.Confidence;
import gr.energy.billform.domain.ExtractedBill;
import gr.energy.billform.domain.ExtractedField;
import gr.energy.billform.domain.ExtractionResult;
import gr.energy.billform.domain.FormField;
import gr.energy.billform.domain.TokenUsage;
import gr.energy.billform.domain.ValidationIssue;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;

/** The web layer alone: the use case is a mock. The running app, with real files, is tested end to end apart. */
@WebMvcTest(ReadingController.class)
@Import({SignedIn.class, ReadingSlots.class})
class ReadingControllerTest {

    private static final MockMultipartFile BILL = new MockMultipartFile("file", "bill.pdf", "application/pdf", new byte[] {'%', 'P', 'D', 'F'});

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private ExtractBillUseCase extractBill;

    @MockitoBean
    private PriorSubmissions priorSubmissions;

    @Autowired
    private ReadingSlots slots;

    @Test
    void aReadingFillsEachFieldWithWhatToCheckAndWhy() throws Exception {
        ExtractedBill bill = new ExtractedBill(
                ExtractedField.of("ΔΗΜΗΤΡΙΟΥ ΕΛΕΝΗ", Confidence.HIGH),
                ExtractedField.of("ΑΙΟΛΟΥ 8", Confidence.HIGH),
                ExtractedField.of("105 51", Confidence.HIGH),
                ExtractedField.of("ΑΘΗΝΑ", Confidence.MEDIUM),
                ExtractedField.notFound());
        List<ValidationIssue> issues = List.of(
                new ValidationIssue(FormField.CITY_AREA, IssueCode.AREA_DIFFERS_FROM_MAILING_ADDRESS, Map.of("otherArea", "ΚΑΛΑΜΑΡΙΑ")),
                new ValidationIssue(FormField.SUPPLY_NUMBER, IssueCode.FIELD_REQUIRED));
        when(extractBill.extract(any())).thenReturn(new BillReading(
                List.of(ExtractionResult.unmetered(bill, "test-model", new TokenUsage(1, 1))), bill, issues));

        mvc.perform(multipart("/api/readings").file(BILL))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.fields.fullName.value").value("ΔΗΜΗΤΡΙΟΥ ΕΛΕΝΗ"))
                .andExpect(jsonPath("$.fields.fullName.confidence").value("HIGH"))
                .andExpect(jsonPath("$.fields.fullName.toCheck").value(false))
                .andExpect(jsonPath("$.fields.fullName.issues").isEmpty())
                .andExpect(jsonPath("$.fields.cityArea.confidence").value("MEDIUM"))
                .andExpect(jsonPath("$.fields.cityArea.toCheck").value(true))
                .andExpect(jsonPath("$.fields.cityArea.issues[0].code").value("AREA_DIFFERS_FROM_MAILING_ADDRESS"))
                .andExpect(jsonPath("$.fields.cityArea.issues[0].params.otherArea").value("ΚΑΛΑΜΑΡΙΑ"))
                .andExpect(jsonPath("$.fields.cityArea.issues[0].message").value(
                        "The mailing address on the bill has the same street and postal code but gives the area as ΚΑΛΑΜΑΡΙΑ. Check which one the contract needs."))
                .andExpect(jsonPath("$.fields.supplyNumber.issues[0].code").value("FIELD_REQUIRED"))
                .andExpect(jsonPath("$.fields.supplyNumber.value").value(""))
                .andExpect(jsonPath("$.fields.supplyNumber.confidence").value("LOW"))
                .andExpect(jsonPath("$.fields.supplyNumber.toCheck").value(true))
                .andExpect(jsonPath("$.priorSubmission").doesNotExist());
    }

    @Test
    void aBillSubmittedBeforeIsReadWithTheEarlierReferenceAndDate() throws Exception {
        ExtractedBill bill = new ExtractedBill(ExtractedField.of("ΔΗΜΗΤΡΙΟΥ ΕΛΕΝΗ", Confidence.HIGH), ExtractedField.of("ΑΙΟΛΟΥ 8", Confidence.HIGH),
                ExtractedField.of("105 51", Confidence.HIGH), ExtractedField.of("ΑΘΗΝΑ", Confidence.HIGH),
                ExtractedField.of("1 23456789-01 2", Confidence.HIGH));
        when(extractBill.extract(any())).thenReturn(new BillReading(
                List.of(ExtractionResult.unmetered(bill, "test-model", new TokenUsage(1, 1))), bill, List.of()));
        UUID earlier = UUID.fromString("39c49dfe-adc9-440a-8b48-6964a7ba3c18");
        when(priorSubmissions.find(any())).thenReturn(Optional.of(new PriorSubmissions.Match(
                PriorSubmissions.Kind.DUPLICATE_SUBMISSION, earlier, Instant.parse("2026-12-11T22:16:08Z"), "ΔΗΜΗΤΡΙΟΥ ΕΛΕΝΗ")));

        mvc.perform(multipart("/api/readings").file(BILL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.priorSubmission.code").value("DUPLICATE_SUBMISSION"))
                .andExpect(jsonPath("$.priorSubmission.reference").value(earlier.toString()))
                .andExpect(jsonPath("$.priorSubmission.submittedAt").value("2026-12-11T22:16:08Z"));
    }

    @Test
    void anUnsupportedFileIs415() throws Exception {
        when(extractBill.extract(any())).thenThrow(new UnsupportedDocumentException());

        mvc.perform(multipart("/api/readings").file(BILL))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(415))
                .andExpect(jsonPath("$.title").value("Unsupported file type"))
                .andExpect(jsonPath("$.code").value("UNSUPPORTED_FILE_TYPE"))
                .andExpect(jsonPath("$.detail").value("Unsupported file type. Upload a PDF, JPG or PNG file."))
                .andExpect(jsonPath("$.instance").value("/api/readings"));
    }

    @Test
    void anUnreadableFileIs422WithTheReason() throws Exception {
        when(extractBill.extract(any())).thenThrow(new UnreadableDocumentException(DocumentProblem.PDF_PASSWORD_PROTECTED));

        mvc.perform(multipart("/api/readings").file(BILL))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.title").value("Unreadable file"))
                .andExpect(jsonPath("$.code").value("PDF_PASSWORD_PROTECTED"))
                .andExpect(jsonPath("$.detail").value("The PDF is password-protected. Upload an unprotected copy."));
    }

    @Test
    void aModelFailureIs503WithItsMessage() throws Exception {
        when(extractBill.extract(any())).thenThrow(new ExtractionException(ExtractionFailure.UNAVAILABLE, "The model service could not be reached.", true, null));

        mvc.perform(multipart("/api/readings").file(BILL))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.title").value("The bill could not be read automatically"))
                .andExpect(jsonPath("$.code").value("MODEL_UNAVAILABLE"))
                .andExpect(jsonPath("$.detail").value("The model service could not be reached."));
    }

    @Test
    void aFileOverTheLimitIs413NamingTheLimit() throws Exception {
        when(extractBill.extract(any())).thenThrow(new MaxUploadSizeExceededException(-1));

        mvc.perform(multipart("/api/readings").file(BILL))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.title").value("File too large"))
                .andExpect(jsonPath("$.code").value("FILE_TOO_LARGE"))
                .andExpect(jsonPath("$.params.limit").value("20MB"))
                .andExpect(jsonPath("$.detail").value("The file is larger than 20MB. Upload a smaller copy of the bill."));
    }

    @Test
    void aBrokenUploadIs400NotAServerError() throws Exception {
        when(extractBill.extract(any())).thenThrow(new MultipartException("Failed to parse multipart servlet request"));

        mvc.perform(multipart("/api/readings").file(BILL))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Broken upload"))
                .andExpect(jsonPath("$.code").value("BROKEN_UPLOAD"))
                .andExpect(jsonPath("$.detail").value("The upload could not be received. Try again."));
    }

    @Test
    void anEmptyFileIs400AndReachesNoModel() throws Exception {
        mvc.perform(multipart("/api/readings").file(new MockMultipartFile("file", "bill.pdf", "application/pdf", new byte[0])))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("The file is empty."))
                .andExpect(jsonPath("$.code").value("EMPTY_FILE"));
        verifyNoInteractions(extractBill);
    }

    @Test
    void aRequestWithoutAFileIs400InTheSameShape() throws Exception {
        mvc.perform(multipart("/api/readings"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void anUnexpectedErrorIs500WithoutItsMessage() throws Exception {
        when(extractBill.extract(any())).thenThrow(new IllegalStateException("parsed ΔΗΜΗΤΡΙΟΥ ΕΛΕΝΗ"));

        mvc.perform(multipart("/api/readings").file(BILL))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.detail").value("Something went wrong on the server. Try again, or fill in the form by hand."))
                .andExpect(jsonPath("$.code").value("UNEXPECTED"));
    }

    @Test
    void aReadingOverTheUsersLimitIs429AndReachesNoModel() throws Exception {
        for (int taken = 0; taken < slots.maxParallel(); taken++) {
            assertThat(slots.tryAcquire(SignedIn.USERNAME)).isTrue();
        }
        try {
            mvc.perform(multipart("/api/readings").file(BILL))
                    .andExpect(status().isTooManyRequests())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(jsonPath("$.code").value("TOO_MANY_READINGS"))
                    .andExpect(jsonPath("$.params.max").value(slots.maxParallel()));
            verifyNoInteractions(extractBill);
        } finally {
            for (int taken = 0; taken < slots.maxParallel(); taken++) {
                slots.release(SignedIn.USERNAME);
            }
        }
    }

    @Test
    void aFailedReadingGivesItsSlotBack() throws Exception {
        when(extractBill.extract(any())).thenThrow(new ExtractionException(ExtractionFailure.UNAVAILABLE, "down", true, null));

        for (int reading = 0; reading <= slots.maxParallel(); reading++) {
            mvc.perform(multipart("/api/readings").file(BILL)).andExpect(status().isServiceUnavailable());
        }
    }
}
