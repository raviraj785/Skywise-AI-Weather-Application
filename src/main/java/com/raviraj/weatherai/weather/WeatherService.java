package com.raviraj.weatherai.weather;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import com.raviraj.weatherai.api.ApiException;

@Service
public class WeatherService {
    private static final Pattern CITY = Pattern.compile("[\\p{L}][\\p{L}\\p{M} .,'’\\-]{1,79}");
    private final WeatherClient client;
    private final Map<String, Entry> cache = new LinkedHashMap<>();
    private record Entry(Weather data, Instant expiresAt) {}

    public WeatherService(WeatherClient client) {
        this.client = client;
    }

    public Weather current(String input, boolean demo) {
        String city = input == null ? "" : input.strip().replaceAll(" +", " ");
        if (!CITY.matcher(city).matches()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Enter a city name using 2–80 characters, e.g. Patna.");
        }
        if (demo) return DemoWeather.forCity(city);

        // Reuse a recent reading when the user asks the AI about the same city.
        String key = city.toLowerCase(Locale.ROOT);
        synchronized (cache) {
            Entry entry = cache.get(key);
            if (entry != null && entry.expiresAt().isAfter(Instant.now())) return entry.data();
        }
        Weather fresh = fetch(city);
        synchronized (cache) {
            cache.put(key, new Entry(fresh, Instant.now().plusSeconds(300)));
            if (cache.size() > 100) cache.remove(cache.keySet().iterator().next());
        }
        return fresh;
    }

    private Weather fetch(String city) {
        try {
            return client.find(city);
        } catch (RestClientResponseException ex) {
            throw switch (ex.getStatusCode().value()) {
                case 401, 403 -> new ApiException(HttpStatus.BAD_GATEWAY,
                        "Weather access denied. Check your OpenWeather key or remove it and restart.");
                case 404 -> new ApiException(HttpStatus.NOT_FOUND, "City not found. Check the spelling.");
                case 429 -> new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                        "Weather request limit reached. Try later or select Demo.");
                default -> unavailable();
            };
        } catch (RestClientException | java.time.DateTimeException | IllegalArgumentException ex) {
            // Do not log the exception body. It may contain a URL with appid.
            throw unavailable();
        }
    }

    static ApiException unavailable() {
        return new ApiException(HttpStatus.BAD_GATEWAY,
                "Live weather is unavailable. Check your connection, retry or select Demo.");
    }
}
