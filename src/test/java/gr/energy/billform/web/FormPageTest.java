package gr.energy.billform.web;

import static org.assertj.core.api.Assertions.assertThat;
import gr.energy.billform.application.ExtractionFailure;
import gr.energy.billform.application.DocumentProblem;
import gr.energy.billform.domain.IssueCode;
import java.util.List;
import java.util.Arrays;
import java.util.ArrayList;
import java.nio.charset.StandardCharsets;
import org.springframework.context.annotation.Import;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import gr.energy.billform.application.ExtractBillUseCase;
import gr.energy.billform.application.PriorSubmissions;
import gr.energy.billform.application.SubmissionRepository;
import gr.energy.billform.application.SubmitFormUseCase;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** The page is served at the root, with an input for each field the API names. */
@WebMvcTest
@Import({SignedIn.class, ReadingSlots.class})
class FormPageTest {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private ExtractBillUseCase extractBill;

    @MockitoBean
    private SubmitFormUseCase submitForm;

    @MockitoBean
    private PriorSubmissions priorSubmissions;

    @MockitoBean
    private SubmissionRepository repository;

    @Test
    void theRootShowsTheFormPage() throws Exception {
        mvc.perform(get("/")).andExpect(forwardedUrl("index.html"));
    }

    @Test
    void thePageAndItsScriptAreServedAndTheScriptListsTheFiveFields() throws Exception {
        mvc.perform(get("/index.html"))
                .andExpect(status().isOk())
                .andExpect(content().string(Matchers.allOf(
                        Matchers.containsString("<script src=\"/app.js\""),
                        Matchers.containsString("id=\"field-template\""))));
        mvc.perform(get("/app.js"))
                .andExpect(status().isOk())
                .andExpect(content().string(Matchers.containsString(
                        "const FIELDS = [\"fullName\", \"streetAddress\", \"postalCode\", \"cityArea\", \"supplyNumber\"];")));
    }

    @Test
    void everyCodeTheServerSendsHasATextInBothLanguages() throws Exception {
        String texts = mvc.perform(get("/i18n.js")).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        List<String> codes = new ArrayList<>();
        Arrays.stream(IssueCode.values()).map(Enum::name).forEach(codes::add);
        Arrays.stream(DocumentProblem.values()).map(Enum::name).forEach(codes::add);
        Arrays.stream(ExtractionFailure.values()).map(failure -> "MODEL_" + failure.name()).forEach(codes::add);
        Arrays.stream(PriorSubmissions.Kind.values()).map(Enum::name).forEach(codes::add);
        Arrays.stream(PriorSubmissions.Kind.values()).map(kind -> kind.name() + "_NO_DETAILS").forEach(codes::add);
        codes.addAll(List.of("UNSUPPORTED_FILE_TYPE", "EMPTY_FILE", "FILE_TOO_LARGE", "BROKEN_UPLOAD", "UNEXPECTED",
                "INVALID_FORM", "LOGIN_REQUIRED", "LOGIN_FAILED", "TOO_MANY_READINGS", "FORBIDDEN", "CSRF_TOKEN_INVALID"));
        for (String code : codes) {
            assertThat(texts.split("\n      " + code + ": ", -1))
                    .as("texts for %s", code).hasSize(3);
        }
    }
}
