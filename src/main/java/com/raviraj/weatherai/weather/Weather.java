package com.raviraj.weatherai.weather;

/** The same JSON response shape for both online providers and the offline examples. */
public record Weather(
        String city, String region, String country,
        double temperatureC, double feelsLikeC, int humidity,
        double windKmh, int pressureHpa, Double visibilityKm,
        String condition, Sky sky, boolean day,
        String observedAt, String source, boolean demo) {

    public enum Sky { CLEAR, PARTLY, CLOUDY, FOG, RAIN, SNOW, STORM }

    public static double round1(double value) {
        return Math.round(value * 10.0) / 10.0;
    }
}
