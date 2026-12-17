package gr.energy.billform;

import gr.energy.billform.application.ExtractionFailure;
import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.startsWith;

import gr.energy.billform.application.BillExtractor;
import gr.energy.billform.application.BillReader;
import gr.energy.billform.application.ExtractionException;
import gr.energy.billform.domain.Confidence;
import gr.energy.billform.domain.ExtractedBill;
import gr.energy.billform.domain.ExtractedField;
import gr.energy.billform.domain.ExtractionResult;
import gr.energy.billform.domain.PageImage;
import gr.energy.billform.domain.TokenUsage;
import gr.energy.billform.extraction.RetryingBillExtractor;
import gr.energy.billform.validation.FormValidator;
import gr.energy.billform.validation.SupplyAddressCrossCheck;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import io.restassured.response.ValidatableResponse;
import io.restassured.specification.RequestSpecification;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * The running app over HTTP, as the page uses it. Everything is real (upload limits, PDF and image
 * conversion, retry, validation, error answers, saving) except the model call, which a script replaces,
 * so no key is needed and nothing is billed.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, classes = {BillFormApplication.class, BillFormApiTest.ScriptedModel.class})
class BillFormApiTest {

    private static final ExtractedBill BILL = new ExtractedBill(
            ExtractedField.of("ΔΟΚΙΜΟΠΟΥΛΟΣ ΓΕΩΡΓΙΟΣ", Confidence.HIGH),
            ExtractedField.of("ΠΑΡΑΔΕΙΓΜΑΤΟΣ 12", Confidence.HIGH),
            ExtractedField.of("113 62", Confidence.HIGH),
            ExtractedField.of("ΑΘΗΝΑ", Confidence.HIGH),
            ExtractedField.of("1 23456780-01 4", Confidence.HIGH));

    @TempDir
    static Path database;

    private static final String ADMIN = "test-admin";
    private static final String ADMIN_PASSWORD = "admin-test-password";
    private static final String OPERATOR = "test-operator";
    private static final String OPERATOR_PASSWORD = "operator-test-password";
    private static final String XSRF_COOKIE = "XSRF-TOKEN";
    private static final String XSRF_HEADER = "X-XSRF-TOKEN";

    @DynamicPropertySource
    static void databaseAndUsers(DynamicPropertyRegistry registry) {
        registry.add("app.database.file", () -> database.resolve("billform-db").toString());
        registry.add("app.users.admin.username", () -> ADMIN);
        registry.add("app.users.admin.password", () -> ADMIN_PASSWORD);
        registry.add("app.users.operator.username", () -> OPERATOR);
        registry.add("app.users.operator.password", () -> OPERATOR_PASSWORD);
    }

    @LocalServerPort
    private int port;

    @BeforeEach
    void modelReadsTheBill() {
        ScriptedModel.calls.set(0);
        ScriptedModel.script = pages -> answer(BILL);
    }

    @Test
    void aPdfBillFillsTheForm() throws IOException {
        upload("sample_1.pdf", Files.readAllBytes(Path.of("samples", "sample_1.pdf")))
                .statusCode(200)
                .contentType(ContentType.JSON)
                .body("fields.fullName.value", equalTo("ΔΟΚΙΜΟΠΟΥΛΟΣ ΓΕΩΡΓΙΟΣ"))
                .body("fields.postalCode.value", equalTo("113 62"))
                .body("fields.supplyNumber.value", equalTo("1 23456780-01 4"))
                .body("fields.supplyNumber.toCheck", equalTo(false));
        assertThat(ScriptedModel.calls).hasValue(1);
    }

    @Test
    void aJpgPhotoIsAccepted() throws IOException {
        upload("bill.jpg", image("jpg")).statusCode(200).body("fields.fullName.value", equalTo("ΔΟΚΙΜΟΠΟΥΛΟΣ ΓΕΩΡΓΙΟΣ"));
    }

    @Test
    void aPngScanIsAccepted() throws IOException {
        upload("bill.png", image("png")).statusCode(200).body("fields.fullName.value", equalTo("ΔΟΚΙΜΟΠΟΥΛΟΣ ΓΕΩΡΓΙΟΣ"));
    }

    @Test
    void anUnsupportedFileIs415AndReachesNoModel() {
        upload("notes.txt", "not a bill".getBytes())
                .statusCode(415)
                .contentType("application/problem+json")
                .body("code", equalTo("UNSUPPORTED_FILE_TYPE"))
                .body("detail", equalTo("Unsupported file type. Upload a PDF, JPG or PNG file."));
        assertThat(ScriptedModel.calls).hasValue(0);
    }

    @Test
    void aFileOverTheLimitIs413AndReachesNoModel() {
        upload("huge.pdf", new byte[21 * 1024 * 1024])
                .statusCode(413)
                .body("code", equalTo("FILE_TOO_LARGE"))
                .body("detail", equalTo("The file is larger than 20MB. Upload a smaller copy of the bill."));
        assertThat(ScriptedModel.calls).hasValue(0);
    }

    @Test
    void aModelThatTimesOutIsTriedTwiceThen503SoTheUserFillsTheFormByHand() throws IOException {
        ScriptedModel.script = pages -> {
            throw new ExtractionException(ExtractionFailure.UNAVAILABLE, "The model service could not be reached.", true, null);
        };

        upload("bill.png", image("png"))
                .statusCode(503)
                .body("title", equalTo("The bill could not be read automatically"))
                .body("code", equalTo("MODEL_UNAVAILABLE"))
                .body("detail", equalTo("The model service could not be reached."));
        assertThat(ScriptedModel.calls).hasValue(2);
    }

    @Test
    void missingAndInvalidFieldsAreHighlightedWithTheReason() throws IOException {
        ScriptedModel.script = pages -> answer(new ExtractedBill(
                BILL.fullName(), BILL.streetAddress(), ExtractedField.of("1136", Confidence.HIGH), BILL.cityArea(), ExtractedField.notFound()));

        upload("bill.png", image("png"))
                .statusCode(200)
                .body("fields.fullName.toCheck", equalTo(false))
                .body("fields.postalCode.toCheck", equalTo(true))
                .body("fields.postalCode.issues.code", hasItem("POSTAL_CODE_NOT_5_DIGITS"))
                .body("fields.supplyNumber.value", equalTo(""))
                .body("fields.supplyNumber.toCheck", equalTo(true))
                .body("fields.supplyNumber.issues.code", hasItem("FIELD_REQUIRED"));
    }

    @Test
    void aSubmissionWithCorrectionsIsSavedWithTheFieldsTheUserChanged() {
        String id = loggedIn(OPERATOR, OPERATOR_PASSWORD).contentType(ContentType.JSON).body("""
                        {"form": {"fullName": "ΔΟΚΙΜΟΠΟΥΛΟΣ ΓΕΩΡΓΙΟΣ", "streetAddress": "ΠΑΡΑΔΕΙΓΜΑΤΟΣ 14", "postalCode": "113 62",
                                  "cityArea": "ΑΘΗΝΑ", "supplyNumber": "1 23456780-01 4"},
                         "extracted": {"fullName": "ΔΟΚΙΜΟΠΟΥΛΟΣ ΓΕΩΡΓΙΟΣ", "streetAddress": "ΠΑΡΑΔΕΙΓΜΑΤΟΣ 12", "postalCode": "113 62",
                                       "cityArea": "ΑΘΗΝΑ", "supplyNumber": "1 23456780-01 4"}}""")
                .post("/api/submissions")
                .then()
                .statusCode(201)
                .body("id", notNullValue())
                .body("correctedFields", contains("streetAddress"))
                .extract().path("id");

        loggedIn(ADMIN, ADMIN_PASSWORD).get("/api/submissions")
                .then()
                .statusCode(200)
                .body("find { it.reference == '" + id + "' }.fields.streetAddress", equalTo("ΠΑΡΑΔΕΙΓΜΑΤΟΣ 14"))
                .body("find { it.reference == '" + id + "' }.correctedFields", contains("streetAddress"));
    }

    @Test
    void aSubmissionFilledByHandHasNoCorrections() {
        loggedIn(OPERATOR, OPERATOR_PASSWORD).contentType(ContentType.JSON).body("""
                        {"form": {"fullName": "ΥΠΟΘΕΤΙΚΗ ΜΑΡΙΑ", "streetAddress": "ΔΟΚΙΜΗΣ 22", "postalCode": "13561",
                                  "cityArea": "ΑΓ.ΑΝΑΡΓΥΡΟΙ", "supplyNumber": "1-98765432-09"}}""")
                .post("/api/submissions")
                .then()
                .statusCode(201)
                .body("correctedFields", empty());
    }

    @Test
    void anApiCallWithoutLoginIs401() {
        given().port(port).get("/api/submissions")
                .then()
                .statusCode(401)
                .contentType("application/problem+json")
                .body("code", equalTo("LOGIN_REQUIRED"));
        String token = given().port(port).get("/login.html").cookie(XSRF_COOKIE);
        given().port(port).cookie(XSRF_COOKIE, token).header(XSRF_HEADER, token)
                .multiPart("file", "bill.pdf", new byte[] {'%', 'P', 'D', 'F'}).post("/api/readings")
                .then()
                .statusCode(401)
                .body("code", equalTo("LOGIN_REQUIRED"));
    }

    @Test
    void thePageWithoutLoginGoesToTheLoginPage() {
        given().port(port).redirects().follow(false).get("/")
                .then()
                .statusCode(302)
                .header("Location", org.hamcrest.Matchers.endsWith("/login.html"));
        given().port(port).get("/login.html").then().statusCode(200);
    }

    @Test
    void theLoginPageGetsItsScriptsAndStylesWithoutLogin() {
        for (String file : new String[] {"/login.js", "/theme.js", "/i18n.js", "/styles.css"}) {
            given().port(port).redirects().follow(false).get(file).then().statusCode(200);
        }
    }

    @Test
    void everyPageGetsTheContentSecurityPolicy() {
        given().port(port).get("/login.html").then()
                .statusCode(200)
                .header("Content-Security-Policy", equalTo("default-src 'self'; img-src 'self' blob: data:; frame-src blob:; "
                        + "object-src 'none'; base-uri 'none'; form-action 'self'; frame-ancestors 'none'"));
        loggedIn(OPERATOR, OPERATOR_PASSWORD).get("/").then()
                .header("Content-Security-Policy", startsWith("default-src 'self';"));
    }

    @Test
    void aWrongPasswordIs401() {
        String token = given().port(port).get("/login.html").cookie(XSRF_COOKIE);
        given().port(port).cookie(XSRF_COOKIE, token).header(XSRF_HEADER, token)
                .formParam("username", OPERATOR).formParam("password", "wrong").post("/login")
                .then()
                .statusCode(401)
                .body("code", equalTo("LOGIN_FAILED"));
    }

    @Test
    void anOperatorCannotSeeTheSubmissions() {
        loggedIn(OPERATOR, OPERATOR_PASSWORD).get("/api/submissions")
                .then()
                .statusCode(403)
                .contentType("application/problem+json")
                .body("code", equalTo("FORBIDDEN"));
    }

    @Test
    void thePageGetsTheUploadLimitsFromTheServer() {
        loggedIn(OPERATOR, OPERATOR_PASSWORD).get("/api/upload-limits")
                .then()
                .statusCode(200)
                .body("maxFiles", equalTo(10))
                .body("maxParallel", equalTo(2))
                .body("maxFileBytes", equalTo(20 * 1024 * 1024))
                .body("maxFileSize", equalTo("20MB"));
    }

    @Test
    void anOperatorCannotReachTheSubmissionsWithHeadEither() {
        loggedIn(OPERATOR, OPERATOR_PASSWORD).head("/api/submissions").then().statusCode(403);
        loggedIn(ADMIN, ADMIN_PASSWORD).head("/api/submissions").then().statusCode(200);
    }

    @Test
    void aRepeatShowsTheEarlierReferenceToAnAdminOnly() {
        String form = """
                {"form": {"fullName": "ΒΑΣΙΛΕΙΟΥ ΑΝΝΑ", "streetAddress": "ΚΗΦΙΣΙΑΣ 12", "postalCode": "11526",
                          "cityArea": "ΑΘΗΝΑ", "supplyNumber": "1-04444444-02"}}""";
        String id = loggedIn(OPERATOR, OPERATOR_PASSWORD).contentType(ContentType.JSON).body(form).post("/api/submissions")
                .then().statusCode(201).extract().path("id");

        loggedIn(OPERATOR, OPERATOR_PASSWORD).contentType(ContentType.JSON).body(form).post("/api/submissions")
                .then()
                .statusCode(409)
                .body("code", equalTo("DUPLICATE_SUBMISSION"))
                .body("priorSubmission.code", equalTo("DUPLICATE_SUBMISSION"))
                .body("priorSubmission.reference", org.hamcrest.Matchers.nullValue())
                .body("priorSubmission.submittedAt", org.hamcrest.Matchers.nullValue())
                .body("detail", org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString(id)));
        loggedIn(ADMIN, ADMIN_PASSWORD).contentType(ContentType.JSON).body(form).post("/api/submissions")
                .then()
                .statusCode(409)
                .body("priorSubmission.reference", equalTo(id))
                .body("priorSubmission.submittedAt", notNullValue());
    }

    @Test
    void rule1TheSameSupplyForAnotherHolderWarnsTheAdminWithTheEarlierHolderAndSavesOnConfirmation() {
        String id = submit(ADMIN, ADMIN_PASSWORD, "ΒΑΣΙΛΕΙΟΥ ΑΝΝΑ", "ΚΗΦΙΣΙΑΣ 12", "1-05555555-03", false)
                .statusCode(201).extract().path("id");

        submit(ADMIN, ADMIN_PASSWORD, "ΜΑΝΩΛΑΚΗΣ ΠΕΤΡΟΣ", "ΚΗΦΙΣΙΑΣ 12", "1-05555555-03", false)
                .statusCode(409)
                .body("priorSubmission.code", equalTo("SUPPLY_SUBMITTED_BEFORE"))
                .body("priorSubmission.reference", equalTo(id))
                .body("priorSubmission.earlierHolder", equalTo("ΒΑΣΙΛΕΙΟΥ ΑΝΝΑ"));
        submit(OPERATOR, OPERATOR_PASSWORD, "ΜΑΝΩΛΑΚΗΣ ΠΕΤΡΟΣ", "ΚΗΦΙΣΙΑΣ 12", "1-05555555-03", false)
                .statusCode(409)
                .body("priorSubmission.earlierHolder", org.hamcrest.Matchers.nullValue());
        submit(OPERATOR, OPERATOR_PASSWORD, "ΜΑΝΩΛΑΚΗΣ ΠΕΤΡΟΣ", "ΚΗΦΙΣΙΑΣ 12", "1-05555555-03", true)
                .statusCode(201);
    }

    @Test
    void rules2And3OtherSupplyNumbersSaveWithoutAnyConfirmation() {
        submit(OPERATOR, OPERATOR_PASSWORD, "ΒΑΣΙΛΕΙΟΥ ΑΝΝΑ", "ΚΗΦΙΣΙΑΣ 12", "1-06666666-04", false).statusCode(201);

        submit(OPERATOR, OPERATOR_PASSWORD, "ΒΑΣΙΛΕΙΟΥ ΑΝΝΑ", "ΣΟΛΩΝΟΣ 3", "1-07777777-05", false).statusCode(201);
        submit(OPERATOR, OPERATOR_PASSWORD, "ΒΑΣΙΛΕΙΟΥ ΑΝΝΑ", "ΚΗΦΙΣΙΑΣ 12", "1-06666611-04", false).statusCode(201);
    }

    @Test
    void rule4ASupplyNumberOneDigitApartWarnsAndSavesOnConfirmation() {
        submit(OPERATOR, OPERATOR_PASSWORD, "ΒΑΣΙΛΕΙΟΥ ΑΝΝΑ", "ΚΗΦΙΣΙΑΣ 12", "1-08888888-06", false).statusCode(201);

        submit(OPERATOR, OPERATOR_PASSWORD, "ΒΑΣΙΛΕΙΟΥ ΑΝΝΑ", "ΚΗΦΙΣΙΑΣ 12", "1-08888889-06", false)
                .statusCode(409)
                .body("code", equalTo("SIMILAR_SUPPLY_NUMBER"));
        submit(OPERATOR, OPERATOR_PASSWORD, "ΒΑΣΙΛΕΙΟΥ ΑΝΝΑ", "ΚΗΦΙΣΙΑΣ 12", "1-08888889-06", true).statusCode(201);
    }

    private ValidatableResponse submit(String user, String password, String fullName, String street, String supply, boolean confirm) {
        String body = """
                {"form": {"fullName": "%s", "streetAddress": "%s", "postalCode": "11526", "cityArea": "ΑΘΗΝΑ",
                          "supplyNumber": "%s"}, "confirmDuplicate": %s}""".formatted(fullName, street, supply, confirm);
        return loggedIn(user, password).contentType(ContentType.JSON).body(body).post("/api/submissions").then();
    }

    @Test
    void aPostWithoutTheCsrfTokenIs403AndSavesNothing() {
        String session = sessionOf(OPERATOR, OPERATOR_PASSWORD).cookie("JSESSIONID");
        given().port(port).cookie("JSESSIONID", session).contentType(ContentType.JSON).body("""
                        {"form": {"fullName": "ΑΝΤΩΝΙΟΥ ΣΟΦΙΑ", "streetAddress": "ΕΡΜΟΥ 5", "postalCode": "10563",
                                  "cityArea": "ΑΘΗΝΑ", "supplyNumber": "1-01234567-08"}}""")
                .post("/api/submissions")
                .then()
                .statusCode(403)
                .body("code", equalTo("CSRF_TOKEN_INVALID"));
        loggedIn(ADMIN, ADMIN_PASSWORD).get("/api/submissions")
                .then()
                .body("fields.fullName", org.hamcrest.Matchers.not(hasItem("ΑΝΤΩΝΙΟΥ ΣΟΦΙΑ")));
    }

    @Test
    void theLoggedInUserIsKnownAndRecordedOnTheSubmission() {
        loggedIn(OPERATOR, OPERATOR_PASSWORD).get("/api/me")
                .then()
                .body("username", equalTo(OPERATOR))
                .body("roles", contains("OPERATOR"));
        loggedIn(ADMIN, ADMIN_PASSWORD).get("/api/me")
                .then()
                .body("roles", contains("ADMIN", "OPERATOR"));
        String id = loggedIn(OPERATOR, OPERATOR_PASSWORD).contentType(ContentType.JSON).body("""
                        {"form": {"fullName": "ΔΕΙΓΜΑΤΟΣ ΠΕΤΡΟΣ", "streetAddress": "ΠΑΤΗΣΙΩΝ 100", "postalCode": "10434",
                                  "cityArea": "ΑΘΗΝΑ", "supplyNumber": "1-07654321-04"}}""")
                .post("/api/submissions")
                .then()
                .statusCode(201)
                .extract().path("id");
        loggedIn(ADMIN, ADMIN_PASSWORD).get("/api/submissions")
                .then()
                .body("find { it.reference == '" + id + "' }.submittedBy", equalTo(OPERATOR));
    }

    /** A request as the given user: logged in through the login form, with the session and CSRF token. */
    private RequestSpecification loggedIn(String username, String password) {
        Response login = sessionOf(username, password);
        String session = login.cookie("JSESSIONID");
        // Logging in replaces the CSRF token; the next response hands out the new one.
        String token = given().port(port).cookie("JSESSIONID", session).get("/api/me").cookie(XSRF_COOKIE);
        return given().port(port).cookie("JSESSIONID", session).cookie(XSRF_COOKIE, token).header(XSRF_HEADER, token);
    }

    private Response sessionOf(String username, String password) {
        String token = given().port(port).get("/login.html").cookie(XSRF_COOKIE);
        Response login = given().port(port).cookie(XSRF_COOKIE, token).header(XSRF_HEADER, token)
                .formParam("username", username).formParam("password", password).post("/login");
        login.then().statusCode(204);
        return login;
    }

    private ValidatableResponse upload(String name, byte[] content) {
        return loggedIn(OPERATOR, OPERATOR_PASSWORD).multiPart("file", name, content).post("/api/readings").then();
    }

    private static ExtractionResult answer(ExtractedBill bill) {
        return ExtractionResult.unmetered(bill, "scripted-model", new TokenUsage(1000, 100));
    }

    /** A plain page, as a phone photo or scan would arrive; the scripted model does not look at it. */
    private static byte[] image(String format) throws IOException {
        BufferedImage page = new BufferedImage(1240, 1754, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = page.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, page.getWidth(), page.getHeight());
        g.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(page, format, out);
        return out.toByteArray();
    }

    /** The app's own reader and retry, with a script in place of the model and no wait between attempts. */
    @TestConfiguration
    static class ScriptedModel {

        static final AtomicInteger calls = new AtomicInteger();
        static volatile Function<List<PageImage>, ExtractionResult> script;

        @Bean
        @Primary
        BillReader scriptedBillReader(FormValidator validator) {
            BillExtractor model = pages -> {
                calls.incrementAndGet();
                assertThat(pages).isNotEmpty();
                return script.apply(pages);
            };
            return new BillReader(new RetryingBillExtractor(model, 2, Duration.ofMillis(1)), Optional.empty(),
                    validator, new SupplyAddressCrossCheck());
        }
    }
}
