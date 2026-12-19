package com.raviraj.weatherai;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import com.raviraj.weatherai.api.ApiException;
import com.raviraj.weatherai.weather.WeatherClient;
import com.raviraj.weatherai.weather.WeatherService;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Starts real Tomcat and exercises the Spring AI Ollama adapter. A small local HTTP
 * server stands in for the external services. No key, model or internet is needed.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "weather.openweather-key=", "weather.ai-enabled=true", "server.address=127.0.0.1",
        "spring.ai.ollama.chat.model=qwen3.5:4b"
})
class WeatherApplicationTests {
    private static final AtomicReference<String> CHAT = new AtomicReference<>();
    private static final AtomicInteger SEARCH_CALLS = new AtomicInteger();
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final HttpClient HTTP = HttpClient.newHttpClient();
    private static final HttpServer STUB = stubServer();
    private static final String BASE = "http://127.0.0.1:" + STUB.getAddress().getPort();
    @LocalServerPort int port;

    @DynamicPropertySource
    static void providers(DynamicPropertyRegistry properties) {
        properties.add("weather.search-url", () -> BASE);
        properties.add("weather.meteo-url", () -> BASE);
        properties.add("weather.openweather-url", () -> BASE);
        properties.add("spring.ai.ollama.base-url", () -> BASE);
    }

    @AfterAll
    static void stop() {
        STUB.stop(0);
    }

    @Test void pageIsServedBySpring() throws Exception {
        var result = request("/", null);
        assertEquals(200, result.statusCode());
        assertTrue(result.body().contains("Skywise"));
    }

    @Test void sampleDoesNotClaimToBeLive() throws Exception {
        JsonNode data = get("/api/weather?city=Supaul&demo=true");
        assertTrue(data.get("demo").asBoolean());
        assertEquals("RAIN", data.get("sky").asString());
        assertTrue(data.get("observedAt").isNull());
    }

    @Test void badInputsAreRejected() throws Exception {
        assertEquals(400, request("/api/weather", null).statusCode());
        assertEquals(400, request("/api/weather?city=%20%20", null).statusCode());
        assertEquals(400, request("/api/weather?city=%3Ctest%3E", null).statusCode());
        assertEquals(400, request("/api/weather/advice", "{\"city\":\"Patna\",\"topic\":\"OTHER\"}").statusCode());
        assertEquals(400, request("/api/weather/advice", "{}").statusCode());
        assertEquals(404, request("/api/weather?city=Nowhere&demo=true", null).statusCode());
    }

    @Test void unknownCityAndProviderFailuresAreDifferent() throws Exception {
        assertEquals(404, request("/api/weather?city=Unknown", null).statusCode());
        assertEquals(503, request("/api/weather?city=Limited", null).statusCode());
        assertEquals(502, request("/api/weather?city=Incomplete", null).statusCode());
    }

    @Test void openMeteoNormalizesAndCaches() throws Exception {
        int before = SEARCH_CALLS.get();
        JsonNode result = get("/api/weather?city=New%20Delhi");
        assertEquals("Open-Meteo", result.get("source").asString());
        assertFalse(result.get("demo").asBoolean());
        assertEquals(9.5, result.get("visibilityKm").asDouble(), 0.01);
        assertEquals("PARTLY", result.get("sky").asString());
        assertEquals(13.0, result.get("windKmh").asDouble(), 0.01);
        assertEquals("1970-01-01T05:30+05:30", result.get("observedAt").asString());
        assertEquals(result, get("/api/weather?city=new%20delhi"));
        assertEquals(before + 1, SEARCH_CALLS.get());
    }

    @Test void openWeatherUsesMetricAndConvertsWind() {
        var service = new WeatherService(new WeatherClient("test-only", BASE, BASE, BASE));
        var w = service.current("Supaul", false);
        assertEquals("OpenWeather", w.source());
        assertEquals(18.0, w.windKmh(), 0.01);
        assertEquals(20.5, w.temperatureC(), 0.01);
        assertFalse(w.day());
        assertEquals("RAIN", w.sky().name());
        assertNull(w.visibilityKm());
    }

    @Test void openWeatherErrorsNeverExposeKeys() {
        var service = new WeatherService(new WeatherClient("invalid-secret", BASE, BASE, BASE));
        var failure = assertThrows(ApiException.class, () -> service.current("Patna", false));
        assertEquals(502, failure.status().value());
        assertFalse(failure.getMessage().contains("invalid-secret"));
    }

    @Test void realChatClientSendsModelAndReadingToOllamaProtocol() throws Exception {
        JsonNode answer = postAdvice("Patna", "OUTFIT");
        assertTrue(answer.get("generatedByAi").asBoolean(), answer.toString());
        assertEquals("Test model reply", answer.get("text").asString());
        JsonNode prompt = JSON.readTree(CHAT.get());
        assertEquals("qwen3.5:4b", prompt.get("model").asString());
        assertFalse(prompt.get("stream").asBoolean());
        assertTrue(prompt.get("messages").toString().contains("Hinglish"));
        assertTrue(prompt.get("messages").toString().contains("27.0"));
        assertTrue(prompt.get("messages").toString().contains("wear"));
    }

    @Test void modelFailureReturnsClearlyLabelledBasicTip() throws Exception {
        JsonNode answer = postAdvice("Supaul", "UMBRELLA");
        assertFalse(answer.get("generatedByAi").asBoolean());
        assertEquals("UNAVAILABLE", answer.get("status").asString());
        assertTrue(answer.get("text").asString().contains("umbrella"));
    }

    private JsonNode postAdvice(String city, String topic) throws Exception {
        var result = request("/api/weather/advice", """
                {"city":"%s","topic":"%s","language":"HINGLISH","demo":true}
                """.formatted(city, topic));
        assertEquals(200, result.statusCode(), result.body());
        return JSON.readTree(result.body());
    }

    private JsonNode get(String path) throws Exception {
        var result = request(path, null);
        assertEquals(200, result.statusCode(), result.body());
        return JSON.readTree(result.body());
    }

    private HttpResponse<String> request(String path, String body) throws Exception {
        var builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .timeout(Duration.ofSeconds(15));
        if (body != null) {
            builder.header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body));
        }
        return HTTP.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static HttpServer stubServer() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/v1/search", exchange -> {
                String query = exchange.getRequestURI().getQuery();
                if (query.contains("Unknown")) respond(exchange, 200, "{}");
                else if (query.contains("Limited")) respond(exchange, 429, "{}");
                else if (query.contains("Incomplete")) respond(exchange, 200, "{\"results\":[{}]}");
                else {
                    SEARCH_CALLS.incrementAndGet();
                    respond(exchange, 200, """
                        {"results":[{"name":"New Delhi","country_code":"IN","latitude":28.61,"longitude":77.21}]}
                        """);
                }
            });
            server.createContext("/v1/forecast", exchange -> respond(exchange, 200, """
                {"utc_offset_seconds":19800,"current":{"time":0,"temperature_2m":21.3,"apparent_temperature":20,
                "relative_humidity_2m":57,"wind_speed_10m":13,"pressure_msl":1017,"visibility":9500,
                "weather_code":2,"is_day":1}}
                """));
            server.createContext("/geo/1.0/direct", exchange -> {
                if (exchange.getRequestURI().getQuery().contains("invalid-secret"))
                    respond(exchange, 401, "{\"error\":\"invalid-secret\"}");
                else respond(exchange, 200, """
                    [{"name":"Supaul","state":"Bihar","country":"IN","lat":26.1,"lon":86.6}]
                    """);
            });
            server.createContext("/data/2.5/weather", exchange -> {
                if (!exchange.getRequestURI().getQuery().contains("units=metric")) respond(exchange, 400, "{}");
                else respond(exchange, 200, """
                    {"main":{"temp":20.5,"feels_like":21,"humidity":88,"pressure":1011},"wind":{"speed":5},
                     "weather":[{"id":500,"description":"light rain","icon":"10n"}],"timezone":19800,"dt":0}
                    """);
            });
            server.createContext("/api/chat", exchange -> {
                String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                if (body.contains("umbrella")) respond(exchange, 404, "{\"error\":\"model unavailable\"}");
                else {
                    CHAT.set(body);
                    respond(exchange, 200, """
                        {"model":"qwen3.5:4b","created_at":"2026-01-01T00:00:00Z","done":true,"done_reason":"stop",
                         "message":{"role":"assistant","content":"Test model reply"},"prompt_eval_count":14,"eval_count":3}
                        """);
                }
            });
            server.start();
            return server;
        } catch (IOException failure) {
            throw new IllegalStateException(failure);
        }
    }

    private static void respond(HttpExchange exchange, int status, String json) throws IOException {
        byte[] data = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, data.length);
        try (var stream = exchange.getResponseBody()) { stream.write(data); }
    }
}
