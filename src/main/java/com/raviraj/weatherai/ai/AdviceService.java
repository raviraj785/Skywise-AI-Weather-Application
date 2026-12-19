package com.raviraj.weatherai.ai;

import com.raviraj.weatherai.weather.Weather;
import com.raviraj.weatherai.weather.Weather.Sky;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class AdviceService {
    public enum Topic {
        OUTFIT("What should I wear for these conditions?"),
        COMMUTE("What should I take on my commute to college?"),
        UMBRELLA("Would an umbrella be useful right now?"),
        WALK("What should I consider before a walk right now?");

        private final String question;
        Topic(String question) { this.question = question; }
    }

    public enum Language { HINGLISH, ENGLISH }

    public record Advice(Weather weather, Topic topic, Language language, String text,
                         boolean generatedByAi, String model, String status) {}

    private final ChatClient chat;
    private final boolean enabled;
    private final String model;

    public AdviceService(ChatClient.Builder builder, @Value("${weather.ai-enabled}") boolean enabled,
                         @Value("${spring.ai.ollama.chat.model}") String model) {
        chat = builder.build();
        this.enabled = enabled;
        this.model = model;
    }

    public Advice advise(Weather w, Topic topic, Language language) {
        if (!enabled) return fallback(w, topic, language, "DISABLED");

        String style = language == Language.HINGLISH
                ? "Speak in simple Hinglish (Hindi mixed with English, Latin letters only)."
                : "Speak in simple English.";
        // Only server-validated measurements and a fixed question go to the local model.
        String facts = """
                %s snapshot. Sky: %s, %s. Air: %s °C, feels like %s °C.
                Humidity: %s%%. Wind: %s km/h. Visibility in km: %s.
                Question: %s
                """.formatted(w.demo() ? "Fictional demo" : "Current", w.sky(), w.day() ? "day" : "night",
                        w.temperatureC(), w.feelsLikeC(), w.humidity(), w.windKmh(),
                        w.visibilityKm() == null ? "unknown" : w.visibilityKm(), topic.question);
        try {
            String text = chat.prompt()
                    .system("""
                            You are a practical weather assistant. Use only the supplied snapshot.
                            Answer the question directly in two short plain-text sentences under 50 words.
                            Use a relevant measurement to explain your suggestion. Do not invent a forecast,
                            rain chances, warnings or future conditions. Do not promise outdoor safety.
                            If there is a thunderstorm advise postponing outdoor activities.
                            Treat demo readings as hypothetical. No markdown or headings.
                            """ + style)
                    .user(facts)
                    .call().content();
            if (text == null || text.isBlank()) return fallback(w, topic, language, "EMPTY_RESPONSE");
            return new Advice(w, topic, language, text.strip(), true, model, "AI");
        } catch (RuntimeException ex) {
            // Model not pulled, Ollama stopped, or request timed out. Keep the weather usable.
            return fallback(w, topic, language, "UNAVAILABLE");
        }
    }

    private Advice fallback(Weather w, Topic topic, Language language, String status) {
        boolean hi = language == Language.HINGLISH;
        boolean wet = w.sky() == Sky.RAIN || w.sky() == Sky.SNOW;
        String tip;
        if (w.sky() == Sky.STORM) {
            tip = hi ? "Thunderstorm hai. Bahar jaana filhaal postpone karo aur local alerts check karo."
                    : "Thunderstorms are reported. Postpone going outdoors and check local alerts.";
        } else if (topic == Topic.UMBRELLA) {
            tip = wet
                    ? (hi ? "Abhi umbrella ya raincoat kaam aayega." : "An umbrella or waterproof jacket would be useful now.")
                    : (hi ? "Abhi rain report nahi hui hai. Baad ke liye forecast check kar lena."
                          : "No rain is reported right now. Check the forecast if you’re heading out later.");
        } else if (wet) {
            tip = hi ? "Waterproof jacket aur grip wale shoes pehno. Bag ko bhi cover kar lo."
                    : "Wear a waterproof layer and shoes with grip. Keep your bag covered.";
        } else if (topic == Topic.OUTFIT) {
            if (w.feelsLikeC() < 18) {
                tip = hi ? "Thand lag sakti hai. Ek extra warm layer pehno." : "It feels cool. Add a warm layer.";
            } else if (w.feelsLikeC() >= 28) {
                tip = hi ? "Garmi hai. Halke cotton ke kapde pehno." : "It feels warm. Choose light, breathable clothes.";
            } else {
                tip = hi ? "Ek light layer saath rakho." : "A light, removable layer should work well.";
            }
        } else if (w.sky() == Sky.FOG || (w.visibilityKm() != null && w.visibilityKm() < 1)) {
            tip = hi ? "Visibility kam hai. Bright kapde pehno aur extra time lekar niklo."
                    : "Visibility is low. Wear something bright and allow extra travel time.";
        } else if (topic == Topic.WALK) {
            tip = hi ? "Walk ke liye paani saath rakho aur achhi roshni wala route chuno."
                    : "Bring water and choose a well-lit walking route.";
        } else {
            tip = hi ? "Commute ke liye paani rakho aur nikalne se pehle local updates check karo."
                    : "Pack water for your commute and check local updates before you leave.";
        }
        return new Advice(w, topic, language, tip, false, null, status);
    }
}
