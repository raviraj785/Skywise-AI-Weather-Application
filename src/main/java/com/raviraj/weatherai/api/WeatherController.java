package com.raviraj.weatherai.api;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;

import com.raviraj.weatherai.ai.AdviceService;
import com.raviraj.weatherai.ai.AdviceService.Advice;
import com.raviraj.weatherai.ai.AdviceService.Language;
import com.raviraj.weatherai.ai.AdviceService.Topic;
import com.raviraj.weatherai.weather.Weather;
import com.raviraj.weatherai.weather.WeatherService;

@RestController
@RequestMapping("/api/weather")
public class WeatherController {
    private final WeatherService weather;
    private final AdviceService advice;

    public WeatherController(WeatherService weather, AdviceService advice) {
        this.weather = weather;
        this.advice = advice;
    }

    @GetMapping
    public Weather current(@RequestParam String city, @RequestParam(defaultValue = "false") boolean demo) {
        return weather.current(city, demo);
    }

    public record AdviceRequest(String city, boolean demo, Topic topic, Language language) {}

    @PostMapping(path = "/advice", consumes = MediaType.APPLICATION_JSON_VALUE)
    public Advice advise(@RequestBody AdviceRequest request) {
        if (request.topic() == null || request.language() == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Choose a topic and language.");
        }
        Weather reading = weather.current(request.city(), request.demo());
        return advice.advise(reading, request.topic(), request.language());
    }
}
