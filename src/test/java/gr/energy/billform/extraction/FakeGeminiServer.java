package gr.energy.billform.extraction;

import com.google.genai.Client;
import com.google.genai.types.HttpOptions;
import com.google.genai.types.HttpRetryOptions;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * A stand-in for the Gemini API on the loopback address: it records the requests and answers each with
 * the status, body and delay the test set. The real SDK talks to it, so the tests check the request as
 * it goes over the wire, and nothing leaves the machine.
 */
final class FakeGeminiServer implements AutoCloseable {

    private static final int OK = 200;

    private final HttpServer server;
    private final AtomicInteger requestCount = new AtomicInteger();
    private volatile int status = OK;
    private volatile String responseBody = "{}";
    private volatile Duration delay = Duration.ZERO;
    private volatile String lastPath;
    private volatile String lastApiKey;
    private volatile String lastRequestBody;

    FakeGeminiServer() {
        try {
            server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        server.createContext("/", this::answer);
        server.start();
    }

    /** A client of the real SDK that sends to this server, with one attempt. */
    Client client() {
        return Client.builder()
                .apiKey("test-key-not-used")
                .vertexAI(false)
                .httpOptions(HttpOptions.builder()
                        .baseUrl(url())
                        .retryOptions(HttpRetryOptions.builder().attempts(1))
                        .build())
                .build();
    }

    String url() {
        return "http://" + server.getAddress().getHostString() + ":" + server.getAddress().getPort();
    }

    void reply(int status, String body) {
        this.status = status;
        this.responseBody = body;
    }

    void delayEachReplyBy(Duration delay) {
        this.delay = delay;
    }

    int requestCount() {
        return requestCount.get();
    }

    String lastPath() {
        return lastPath;
    }

    String lastApiKey() {
        return lastApiKey;
    }

    String lastRequestBody() {
        return lastRequestBody;
    }

    private void answer(HttpExchange exchange) throws IOException {
        requestCount.incrementAndGet();
        lastPath = exchange.getRequestURI().getPath();
        lastApiKey = exchange.getRequestHeaders().getFirst("x-goog-api-key");
        lastRequestBody = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        try {
            Thread.sleep(delay);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        byte[] body = responseBody.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, body.length);
        exchange.getResponseBody().write(body);
        exchange.close();
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
