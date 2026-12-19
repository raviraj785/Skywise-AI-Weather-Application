package com.raviraj.weatherai.weather;

import java.net.http.HttpClient;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.raviraj.weatherai.api.ApiException;
import com.raviraj.weatherai.weather.Weather.Sky;

import static com.raviraj.weatherai.weather.Weather.round1;
import static com.raviraj.weatherai.weather.WeatherService.unavailable;

/** Translate provider-specific JSON records to one Weather object. */
@Component
public class WeatherClient {
    private final RestClient http;
    private final String key;
    private final String openWeatherUrl;
    private final String searchUrl;
    private final String meteoUrl;

    public WeatherClient(@Value("${weather.openweather-key}") String key,
                         @Value("${weather.openweather-url}") String openWeatherUrl,
                         @Value("${weather.search-url}") String searchUrl,
                         @Value("${weather.meteo-url}") String meteoUrl) {
        this.key = key.strip();
        this.openWeatherUrl = openWeatherUrl;
        this.searchUrl = searchUrl;
        this.meteoUrl = meteoUrl;
        HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(client);
        factory.setReadTimeout(Duration.ofSeconds(8));
        http = RestClient.builder().requestFactory(factory).build();
    }

    Weather find(String city) {
        return key.isBlank() ? openMeteo(city) : openWeather(city);
    }

    private Weather openMeteo(String city) {
        Search search = http.get()
                .uri(searchUrl + "/v1/search?name={city}&count=1&language=en", city)
                .retrieve().body(Search.class);
        if (search == null) throw unavailable();
        if (search.results() == null || search.results().isEmpty()) throw notFound();
        Place place = search.results().getFirst();
        if (place == null) throw unavailable();
        require(place.name(), place.latitude(), place.longitude());

        String fields = "temperature_2m,apparent_temperature,relative_humidity_2m,wind_speed_10m,"
                + "pressure_msl,visibility,weather_code,is_day";
        Forecast data = http.get().uri(meteoUrl + "/v1/forecast?latitude={lat}&longitude={lon}"
                        + "&current=" + fields + "&timezone=auto&timeformat=unixtime&wind_speed_unit=kmh",
                        place.latitude(), place.longitude())
                .retrieve().body(Forecast.class);
        if (data == null || data.current() == null) throw unavailable();
        Now n = data.current();
        require(n.temperature(), n.feelsLike(), n.humidity(), n.wind(), n.pressure(),
                n.code(), n.day(), n.time(), data.offset());
        Condition condition = describe(n.code());
        return new Weather(place.name(), place.admin1(), place.countryCode(),
                round1(n.temperature()), round1(n.feelsLike()), n.humidity(), round1(n.wind()),
                (int) Math.round(n.pressure()), kilometres(n.visibility()), condition.label(), condition.sky(),
                n.day() == 1, localTime(n.time(), data.offset()), "Open-Meteo", false);
    }

    private Weather openWeather(String city) {
        // Use direct geocoding first. The current weather request uses coordinates.
        Location[] places = http.get().uri(openWeatherUrl + "/geo/1.0/direct?q={city}&limit=1&appid={key}",
                        city, key)
                .retrieve().body(Location[].class);
        if (places == null) throw unavailable();
        if (places.length == 0) throw notFound();
        Location place = places[0];
        if (place == null) throw unavailable();
        require(place.name(), place.lat(), place.lon());

        Reading r = http.get().uri(openWeatherUrl + "/data/2.5/weather?lat={lat}&lon={lon}&units=metric&appid={key}",
                        place.lat(), place.lon(), key)
                .retrieve().body(Reading.class);
        if (r == null || r.weather() == null || r.weather().isEmpty()) throw unavailable();
        Details main = r.main();
        Description desc = r.weather().getFirst();
        require(main, desc, r.wind(), r.dt(), r.timezone());
        require(main.temp(), main.feelsLike(), main.humidity(), main.pressure(),
                r.wind().speed(), desc.id(), desc.description(), desc.icon());
        return new Weather(place.name(), place.state(), place.country(), round1(main.temp()),
                round1(main.feelsLike()), main.humidity(), round1(r.wind().speed() * 3.6),
                main.pressure(), kilometres(r.visibility()), desc.description(), skyForId(desc.id()),
                desc.icon().endsWith("d"), localTime(r.dt(), r.timezone()), "OpenWeather", false);
    }

    private static String localTime(long seconds, int offsetSeconds) {
        return Instant.ofEpochSecond(seconds).atOffset(ZoneOffset.ofTotalSeconds(offsetSeconds)).toString();
    }

    private static Double kilometres(Double metres) {
        return metres == null ? null : round1(metres / 1000.0);
    }

    private static void require(Object... fields) {
        for (Object field : fields) if (field == null) throw unavailable();
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "City not found. Try a name like Patna or London, GB.");
    }

    private record Condition(String label, Sky sky) {}

    // Open-Meteo uses WMO weather codes.
    private static Condition describe(int code) {
        return switch (code) {
            case 0 -> new Condition("Clear sky", Sky.CLEAR);
            case 1 -> new Condition("Mainly clear", Sky.PARTLY);
            case 2 -> new Condition("Partly cloudy", Sky.PARTLY);
            case 3 -> new Condition("Overcast", Sky.CLOUDY);
            case 45, 48 -> new Condition("Fog", Sky.FOG);
            case 51, 53, 55, 56, 57 -> new Condition("Drizzle", Sky.RAIN);
            case 61, 63, 65, 66, 67 -> new Condition("Rain", Sky.RAIN);
            case 80, 81, 82 -> new Condition("Rain showers", Sky.RAIN);
            case 71, 73, 75, 77, 85, 86 -> new Condition("Snow", Sky.SNOW);
            case 95, 96, 99 -> new Condition("Thunderstorms", Sky.STORM);
            default -> new Condition("Conditions unknown", Sky.CLOUDY);
        };
    }

    private static Sky skyForId(int id) {
        return switch (id / 100) {
            case 2 -> Sky.STORM;
            case 3, 5 -> Sky.RAIN;
            case 6 -> Sky.SNOW;
            case 7 -> Sky.FOG;
            case 8 -> id == 800 ? Sky.CLEAR : id < 803 ? Sky.PARTLY : Sky.CLOUDY;
            default -> Sky.CLOUDY;
        };
    }

    // The provider sends many more fields. We map only the ones our app needs.
    @JsonIgnoreProperties(ignoreUnknown = true)
    record Search(List<Place> results) {}
    @JsonIgnoreProperties(ignoreUnknown = true)
    record Place(String name, String admin1, @JsonProperty("country_code") String countryCode,
                 Double latitude, Double longitude) {}
    @JsonIgnoreProperties(ignoreUnknown = true)
    record Forecast(@JsonProperty("utc_offset_seconds") Integer offset, Now current) {}
    @JsonIgnoreProperties(ignoreUnknown = true)
    record Now(Long time, @JsonProperty("temperature_2m") Double temperature,
               @JsonProperty("apparent_temperature") Double feelsLike,
               @JsonProperty("relative_humidity_2m") Integer humidity,
               @JsonProperty("wind_speed_10m") Double wind,
               @JsonProperty("pressure_msl") Double pressure, Double visibility,
               @JsonProperty("weather_code") Integer code, @JsonProperty("is_day") Integer day) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Location(String name, String state, String country, Double lat, Double lon) {}
    @JsonIgnoreProperties(ignoreUnknown = true)
    record Reading(Details main, Wind wind, List<Description> weather, Double visibility, Long dt, Integer timezone) {}
    @JsonIgnoreProperties(ignoreUnknown = true)
    record Details(Double temp, @JsonProperty("feels_like") Double feelsLike, Integer humidity, Integer pressure) {}
    @JsonIgnoreProperties(ignoreUnknown = true)
    record Wind(Double speed) {}
    @JsonIgnoreProperties(ignoreUnknown = true)
    record Description(Integer id, String description, String icon) {}
}
