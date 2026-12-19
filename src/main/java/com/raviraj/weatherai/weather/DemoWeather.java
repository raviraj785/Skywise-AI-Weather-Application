package com.raviraj.weatherai.weather;

import java.util.Locale;
import org.springframework.http.HttpStatus;
import com.raviraj.weatherai.api.ApiException;
import com.raviraj.weatherai.weather.Weather.Sky;

/** Invented examples. A demo is only returned if the caller explicitly requests it. */
final class DemoWeather {
    private DemoWeather() {}

    static Weather forCity(String name) {
        return switch (name.toLowerCase(Locale.ROOT)) {
            case "patna" -> new Weather("Patna", "Bihar", "IN", 27, 29, 66, 12.6, 1012, 9.5,
                    "Partly cloudy", Sky.PARTLY, true, null, "Sample data", true);
            case "supaul" -> new Weather("Supaul", "Bihar", "IN", 23, 24, 88, 16.2, 1007, 5.2,
                    "Light rain", Sky.RAIN, true, null, "Sample data", true);
            case "motihari" -> new Weather("Motihari", "Bihar", "IN", 17, 16, 71, 7.2, 1016, 8.8,
                    "Clear sky", Sky.CLEAR, false, null, "Sample data", true);
            case "new delhi", "delhi" -> new Weather("New Delhi", "Delhi", "IN", 19, 18, 90, 4.3, 1018, 0.6,
                    "Fog", Sky.FOG, true, null, "Sample data", true);
            case "mumbai" -> new Weather("Mumbai", "Maharashtra", "IN", 30, 35, 82, 28.8, 1003, 4.7,
                    "Thunderstorms", Sky.STORM, false, null, "Sample data", true);
            default -> throw new ApiException(HttpStatus.NOT_FOUND,
                    "Try Patna, Supaul, Motihari, New Delhi or Mumbai in demo mode. Switch to Live for more cities.");
        };
    }
}
