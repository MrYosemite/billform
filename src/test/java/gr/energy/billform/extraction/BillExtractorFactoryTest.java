package gr.energy.billform.extraction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.anthropic.client.AnthropicClient;
import com.anthropic.errors.AnthropicException;
import com.google.genai.Client;
import com.google.genai.errors.GenAiIOException;
import com.google.genai.errors.ServerException;
import com.google.genai.types.GenerateContentConfig;
import com.google.genai.types.HttpOptions;
import com.sun.net.httpserver.HttpServer;
import gr.energy.billform.application.BillExtractor;
import gr.energy.billform.application.ExtractionException;
import gr.energy.billform.domain.ImageFormat;
import gr.energy.billform.domain.PageImage;
import gr.energy.billform.pricing.ModelPrice;
import gr.energy.billform.pricing.PriceList;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.slf4j.LoggerFactory;

/** Builds real SDK clients; any request they send goes to a server on the loopback address. */
class BillExtractorFactoryTest {

    private static final ExtractionInstructions INSTRUCTIONS = ExtractionInstructions.fromClasspath();
    private static final Duration TIMEOUT = Duration.ofMillis(300);
    private static final Duration LONGER_THAN_THE_TIMEOUT = Duration.ofMillis(1500);
    private static final int NOT_FOUND = 404;
    private static final int SERVICE_UNAVAILABLE = 503;
    private static final int NO_BODY = -1;
    private static final ModelPrice ANY_PRICE =
            new ModelPrice(BigDecimal.ONE, BigDecimal.TEN, URI.create("https://example.com/pricing"), LocalDate.of(2026, 12, 11));
    private static final PriceList PRICES = new PriceList(
            Map.of("claude-test-model", ANY_PRICE, "gemini-test-model", ANY_PRICE, "test-model", ANY_PRICE,
                    "first-model", ANY_PRICE, "second-model", ANY_PRICE, "third-model", ANY_PRICE),
            new BigDecimal("1.25"));

    private final BillExtractorFactory factory = factory(Map.of(
            ModelProvider.ANTHROPIC, "anthropic-key-from-the-environment",
            ModelProvider.GEMINI, "gemini-key-from-the-environment"));

    @Test
    void buildsTheAdapterOfTheChosenProvider() {
        assertThat(factory.adapter(ModelProvider.ANTHROPIC, "claude-test-model", "medium", TIMEOUT, "anthropic-key"))
                .isInstanceOf(AnthropicBillExtractor.class);
        assertThat(factory.adapter(ModelProvider.GEMINI, "gemini-test-model", "medium", TIMEOUT, "gemini-key"))
                .isInstanceOf(GeminiBillExtractor.class);
    }

    @ParameterizedTest
    @EnumSource(ModelProvider.class)
    void everyModelCallIsMetered(ModelProvider provider) {
        assertThat(factory.create(provider, "test-model", "low", TIMEOUT)).isInstanceOf(MeteredBillExtractor.class);
    }

    @ParameterizedTest
    @EnumSource(ModelProvider.class)
    void withoutAKeyNoModelIsCalledSoNothingIsMetered(ModelProvider provider) {
        assertThat(factory(Map.of()).create(provider, "test-model", "low", TIMEOUT)).isNotInstanceOf(MeteredBillExtractor.class);
    }

    @ParameterizedTest
    @EnumSource(ModelProvider.class)
    void aModelWithoutAPriceIsRejectedEvenWithoutAKey(ModelProvider provider) {
        assertThatThrownBy(() -> factory(Map.of()).create(provider, "unpriced-model", "low", TIMEOUT))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("No price for model 'unpriced-model': add it to app.pricing.models");
    }

    @ParameterizedTest
    @EnumSource(ModelProvider.class)
    void withoutAKeyExtractionFailsAtOnceWithAClearMessage(ModelProvider provider) {
        List<PageImage> page = List.of(new PageImage(1, ImageFormat.JPEG, new byte[] {1}, 1, 1));
        BillExtractor blankKey = factory(Map.of(provider, " ")).create(provider, "test-model", "low", TIMEOUT);
        BillExtractor noKey = factory(Map.of()).create(provider, "test-model", "low", TIMEOUT);

        for (BillExtractor extractor : List.of(blankKey, noKey)) {
            assertThatThrownBy(() -> extractor.extract(page))
                    .isInstanceOfSatisfying(ExtractionException.class, e -> assertThat(e.isRetryable()).isFalse())
                    .hasMessage("Automatic reading is not set up on this server.");
        }
    }

    @Test
    void aMissingKeyIsReportedOnceHoweverManyModelsOfThatProviderAreAskedFor() {
        Logger logger = (Logger) LoggerFactory.getLogger(BillExtractorFactory.class);
        ListAppender<ILoggingEvent> logged = new ListAppender<>();
        logged.start();
        logger.addAppender(logged);
        try {
            BillExtractorFactory noKeys = factory(Map.of());
            noKeys.create(ModelProvider.GEMINI, "first-model", "minimal", TIMEOUT);
            noKeys.create(ModelProvider.GEMINI, "second-model", "low", TIMEOUT);
            noKeys.create(ModelProvider.ANTHROPIC, "third-model", "low", TIMEOUT);
        } finally {
            logger.detachAppender(logged);
        }

        assertThat(logged.list).extracting(ILoggingEvent::getFormattedMessage).containsExactly(
                "GEMINI_API_KEY is not set: bills will not be read automatically",
                "ANTHROPIC_API_KEY is not set: bills will not be read automatically");
    }

    @Test
    void anEffortLevelTheProviderLacksIsRejectedWhenTheExtractorIsBuilt() {
        assertThatThrownBy(() -> factory.create(ModelProvider.GEMINI, "gemini-test-model", "max", TIMEOUT))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Gemini has no thinking level 'max'");
        assertThatThrownBy(() -> factory.create(ModelProvider.ANTHROPIC, "claude-test-model", "minimal", TIMEOUT))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Claude has no effort level 'minimal'");
    }

    @Test
    void anthropicClientSendsTheKeyAndLeavesRetriesToTheApp() throws IOException {
        AtomicReference<String> sentCredential = new AtomicReference<>();
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            // Depending on its version the SDK sends the key as x-api-key or as a bearer token; read both.
            String apiKeyHeader = exchange.getRequestHeaders().getFirst("x-api-key");
            sentCredential.set(apiKeyHeader != null ? apiKeyHeader : exchange.getRequestHeaders().getFirst("Authorization"));
            exchange.sendResponseHeaders(NOT_FOUND, NO_BODY);
            exchange.close();
        });
        server.start();
        try {
            String baseUrl = "http://" + server.getAddress().getHostString() + ":" + server.getAddress().getPort();
            AnthropicClient client = factory.anthropicClient("anthropic-key-from-the-environment", TIMEOUT);

            assertThat(client.options().timeout().request()).isEqualTo(TIMEOUT);
            assertThat(client.options().maxRetries()).isZero();
            assertThatThrownBy(() -> client.withOptions(options -> options.baseUrl(baseUrl)).models().list())
                    .isInstanceOf(AnthropicException.class);
        } finally {
            server.stop(0);
        }
        assertThat(sentCredential.get()).endsWith("anthropic-key-from-the-environment");
    }

    @Test
    void geminiClientSendsTheKeyAndTriesOnlyOnce() {
        try (FakeGeminiServer server = new FakeGeminiServer()) {
            server.reply(SERVICE_UNAVAILABLE, "{\"error\": {\"code\": 503, \"message\": \"test\", \"status\": \"UNAVAILABLE\"}}");
            Client client = factory.geminiClient("gemini-key-from-the-environment", TIMEOUT);

            assertThat(client.vertexAI()).isFalse();
            assertThatThrownBy(() -> client.models.generateContent("gemini-test-model", "test", sendTo(server)))
                    .isInstanceOf(ServerException.class);
            assertThat(server.requestCount()).isEqualTo(1);
            assertThat(server.lastApiKey()).isEqualTo("gemini-key-from-the-environment");
        }
    }

    @Test
    void geminiClientGivesUpAfterTheTimeout() {
        try (FakeGeminiServer server = new FakeGeminiServer()) {
            server.delayEachReplyBy(LONGER_THAN_THE_TIMEOUT);
            Client client = factory.geminiClient("gemini-key-from-the-environment", TIMEOUT);
            long start = System.nanoTime();

            assertThatThrownBy(() -> client.models.generateContent("gemini-test-model", "test", sendTo(server)))
                    .isInstanceOf(GenAiIOException.class);
            assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(LONGER_THAN_THE_TIMEOUT);
        }
    }

    /** Points one request at the fake server; the client's own key, timeout and retry settings still apply. */
    private static GenerateContentConfig sendTo(FakeGeminiServer server) {
        return GenerateContentConfig.builder().httpOptions(HttpOptions.builder().baseUrl(server.url()).build()).build();
    }

    private static BillExtractorFactory factory(Map<ModelProvider, String> apiKeys) {
        return new BillExtractorFactory(apiKeys, 4096, INSTRUCTIONS, PRICES);
    }
}
