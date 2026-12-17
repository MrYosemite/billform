package gr.energy.billform.web;

import org.mockito.ArgumentCaptor;
import java.util.UUID;
import java.util.Set;
import java.util.Optional;
import java.util.List;
import java.time.Instant;
import gr.energy.billform.domain.Submission;
import gr.energy.billform.domain.FormField;
import gr.energy.billform.domain.BillForm;
import gr.energy.billform.application.PriorSubmissions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.never;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import gr.energy.billform.application.SubmissionRepository;
import gr.energy.billform.application.SubmitFormUseCase;
import gr.energy.billform.validation.FormValidator;
import java.time.Clock;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** The real use case and validator; only the store is a mock. */
@WebMvcTest(SubmissionController.class)
@Import({SubmissionControllerTest.UseCase.class, SignedIn.class})
class SubmissionControllerTest {

    private static final String VALID = """
            {"fullName": "ΔΗΜΗΤΡΙΟΥ ΕΛΕΝΗ", "streetAddress": "ΑΙΟΛΟΥ 8", "postalCode": "105 51",
             "cityArea": "ΑΘΗΝΑ", "supplyNumber": "1 23456789-01 2"}""";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private SubmissionRepository repository;

    @Test
    void aCorrectedFormIsSavedWithTheFieldsTheUserChanged() throws Exception {
        String extracted = """
                {"fullName": "ΔΗΜΗΤΡΙΟΥ ΕΛΕΝΗ", "streetAddress": "ΑΙΟΛΟΥ 6", "postalCode": "10551",
                 "cityArea": "ΚΑΛΑΜΑΡΙΑ", "supplyNumber": "1 23456789-01 2"}""";

        submit("{\"form\": " + VALID + ", \"extracted\": " + extracted + "}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNotEmpty())
                .andExpect(jsonPath("$.correctedFields.length()").value(3))
                .andExpect(jsonPath("$.correctedFields[0]").value("streetAddress"))
                .andExpect(jsonPath("$.correctedFields[1]").value("postalCode"))
                .andExpect(jsonPath("$.correctedFields[2]").value("cityArea"));
        verify(repository).save(any());
    }

    @Test
    void aRepeatOfAnEarlierSubmissionIs409WithItsReferenceAndIsNotSaved() throws Exception {
        UUID earlier = UUID.fromString("39c49dfe-adc9-440a-8b48-6964a7ba3c18");
        when(repository.findBySupplyNumber(any())).thenReturn(List.of(new Submission(earlier, Instant.parse("2026-12-11T22:16:08Z"), "operator",
                new BillForm("ΔΗΜΗΤΡΙΟΥ ΕΛΕΝΗ", "ΑΙΟΛΟΥ 8", "105 51", "ΑΘΗΝΑ", "1 23456789-01 2"), Optional.empty(), Set.of(), Optional.empty())));

        submit("{\"form\": " + VALID + "}")
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("DUPLICATE_SUBMISSION"))
                .andExpect(jsonPath("$.priorSubmission.reference").value(earlier.toString()))
                .andExpect(jsonPath("$.priorSubmission.submittedAt").value("2026-12-11T22:16:08Z"));
        verify(repository, never()).save(any());
    }

    @Test
    void theSameSupplyForAnotherHolderIs409WithTheSofterCode() throws Exception {
        when(repository.findBySupplyNumber(any())).thenReturn(List.of(new Submission(UUID.randomUUID(), Instant.parse("2026-12-11T22:16:08Z"), "operator",
                new BillForm("ΔΟΚΙΜΟΠΟΥΛΟΣ ΓΕΩΡΓΙΟΣ", "ΠΑΡΑΔΕΙΓΜΑΤΟΣ 12", "113 62", "ΑΘΗΝΑ", "1 23456789-01"), Optional.empty(), Set.of(), Optional.empty())));

        submit("{\"form\": " + VALID + "}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SUPPLY_SUBMITTED_BEFORE"));
        verify(repository, never()).save(any());
    }

    @Test
    void aConfirmedRepeatIsSavedAndRecordsTheEarlierReference() throws Exception {
        UUID earlier = UUID.fromString("39c49dfe-adc9-440a-8b48-6964a7ba3c18");
        when(repository.findBySupplyNumber(any())).thenReturn(List.of(new Submission(earlier, Instant.parse("2026-12-11T22:16:08Z"), "operator",
                new BillForm("ΔΗΜΗΤΡΙΟΥ ΕΛΕΝΗ", "ΑΙΟΛΟΥ 8", "105 51", "ΑΘΗΝΑ", "1 23456789-01 2"), Optional.empty(), Set.of(), Optional.empty())));

        submit("{\"form\": " + VALID + ", \"confirmDuplicate\": true}").andExpect(status().isCreated());

        ArgumentCaptor<Submission> saved = ArgumentCaptor.forClass(Submission.class);
        verify(repository).save(saved.capture());
        assertThat(saved.getValue().confirmedDuplicateOf()).contains(earlier);
        assertThat(saved.getValue().submittedBy()).isEqualTo(SignedIn.USERNAME);
    }

    @Test
    void theSavedSubmissionsAreListedWithTheirFieldsAndCorrections() throws Exception {
        UUID id = UUID.fromString("39c49dfe-adc9-440a-8b48-6964a7ba3c18");
        BillForm form = new BillForm("ΠΛΑΣΜΑΤΙΚΟΣ ΑΝΔΡΕΑΣ", "ΕΙΚΟΝΙΚΗΣ 41", "55134", "ΚΑΛΑΜΑΡΙΑ", "113579246-02 5");
        BillForm extracted = new BillForm("ΠΛΑΣΜΑΤΙΚΟΣ ΑΝΔΡΕΑΣ", "ΕΙΚΟΝΙΚΗΣ 41", "55134", "ΘΕΣΣΑΛΟΝΙΚΗΣ", "113579246-02 5");
        when(repository.findAll()).thenReturn(List.of(new Submission(id, Instant.parse("2026-12-11T22:16:08Z"), "operator", form,
                Optional.of(extracted), Set.of(FormField.CITY_AREA), Optional.empty())));

        mvc.perform(get("/api/submissions"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].reference").value(id.toString()))
                .andExpect(jsonPath("$[0].submittedAt").value("2026-12-11T22:16:08Z"))
                .andExpect(jsonPath("$[0].submittedBy").value("operator"))
                .andExpect(jsonPath("$[0].fields.cityArea").value("ΚΑΛΑΜΑΡΙΑ"))
                .andExpect(jsonPath("$[0].correctedFields[0]").value("cityArea"))
                .andExpect(jsonPath("$[0].filledByHand").value(false));
    }

    @Test
    void aFormFilledByHandIsSavedWithNoCorrections() throws Exception {
        submit("{\"form\": " + VALID + "}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.correctedFields").isEmpty());
    }

    @Test
    void aFormWithIssuesIs422ListingThemByFieldAndIsNotSaved() throws Exception {
        submit("""
                {"form": {"fullName": "ΔΗΜΗΤΡΙΟΥ ΕΛΕΝΗ", "streetAddress": "ΑΙΟΛΟΥ 8", "postalCode": "1055",
                          "cityArea": "", "supplyNumber": "1 23456789-01 2"}}""")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("The form needs corrections"))
                .andExpect(jsonPath("$.code").value("INVALID_FORM"))
                .andExpect(jsonPath("$.issues.postalCode[0].code").value("POSTAL_CODE_NOT_5_DIGITS"))
                .andExpect(jsonPath("$.issues.postalCode[0].message").value("A postal code has 5 digits, for example 113 62."))
                .andExpect(jsonPath("$.issues.cityArea[0].code").value("FIELD_REQUIRED"))
                .andExpect(jsonPath("$.issues.fullName").doesNotExist());
        verifyNoInteractions(repository);
    }

    @Test
    void aMissingFieldCountsAsEmpty() throws Exception {
        submit("""
                {"form": {"fullName": "ΔΗΜΗΤΡΙΟΥ ΕΛΕΝΗ", "streetAddress": "ΑΙΟΛΟΥ 8", "postalCode": "105 51", "cityArea": "ΑΘΗΝΑ"}}""")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.issues.supplyNumber[0].code").value("FIELD_REQUIRED"));
    }

    @Test
    void aRequestWithoutAFormIs400() throws Exception {
        submit("{}").andExpect(status().isBadRequest());
        verifyNoInteractions(repository);
    }

    @Test
    void aValueNoPersonTypesIs400() throws Exception {
        String tooLong = "Α".repeat(FormRequest.MAX_LENGTH + 1);
        submit("{\"form\": {\"fullName\": \"" + tooLong + "\"}}")
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    void aBodyThatIsNotJsonIs400InTheSameShape() throws Exception {
        submit("{not json")
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(400));
    }

    private ResultActions submit(String body) throws Exception {
        MockHttpServletRequestBuilder request = post("/api/submissions").contentType(MediaType.APPLICATION_JSON).content(body);
        return mvc.perform(request);
    }

    @TestConfiguration
    static class UseCase {
        @Bean
        SubmitFormUseCase submitFormUseCase(SubmissionRepository repository) {
            return new SubmitFormUseCase(FormValidator.standard(), repository, new PriorSubmissions(repository), Clock.systemUTC());
        }
    }
}
