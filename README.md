# Skywise · Weather AI

A Spring Boot REST version of the [CodingWallah weather exercise](https://github.com/CodingWallah/LecturesCode/tree/main/WebProjectDevelopment). Search a city, see current conditions, then request a short tip about an outfit, commute, umbrella or walk. The user interface supports °C and °F, and the tips support Hinglish and English. This is a local learning project.

**First time in Eclipse?** Follow the illustrated Hinglish PDF in `docs`. It covers running the finished project and building it file by file in a fresh Eclipse workspace.

![Skywise weather dashboard showing a labelled Patna demo](docs/Skywise-Preview.png)

## Start on Windows

1. Extract the whole ZIP. Open the folder containing `pom.xml`. Use a JDK 21 or 25. The project compiles for Java 21.
2. To try the packaged app, double-click `Start-Weather.cmd`. Alternatively, import with Eclipse via **File → Import → Maven → Existing Maven Projects**, select the extracted folder, then **Finish**.
3. In Eclipse, wait for Maven downloads. Open `src/main/java/com/raviraj/weatherai/WeatherAiApplication.java` and choose **Run As → Java Application**. Embedded Tomcat starts automatically. Only run one copy on a given port.
4. When the console shows `Started WeatherAiApplication`, open [the app](http://127.0.0.1:8080/) or [offline examples](http://127.0.0.1:8080/?demo=true). Stop the console app with Ctrl+C or use the red stop button in Eclipse.

For PowerShell, run these from the project folder. Pick one launch command.

```powershell
java -version
javac -version
.\mvnw.cmd clean verify
.\mvnw.cmd spring-boot:run
```

The ZIP includes a ready-made JAR in the ignored dist folder. If you cloned the GitHub source, run the Maven build first. To run the packaged build without Maven, use `java -jar .\dist\weather-ai.jar`. After editing, use Eclipse or rebuild and run `java -jar .\target\weather-ai-1.0.0.jar`. The Windows launcher prefers the rebuilt target JAR when it exists. On Linux/macOS use `./mvnw clean verify` and `./mvnw spring-boot:run`. The first Maven build downloads dependencies. No standalone Tomcat, database, Node installation or Spring Tools plugin is required.

## Weather data

- **Live** starts with Open-Meteo for personal, non-commercial use. Internet is needed. The first search match is used. Check the returned region and country, or try a name with a two-letter country code, such as `London, GB`.
- **OpenWeather** is selected when `OPENWEATHER_API_KEY` contains your own [active key](https://home.openweathermap.org/api_keys). The app calls direct geocoding, then current weather by latitude and longitude. It requests metric units and converts wind from m/s to km/h. An invalid key returns an error. Remove the variable and restart to return to Open-Meteo.
- **Demo** is explicit. Patna, Supaul, Motihari, New Delhi and Mumbai have fictional readings. A failed live request never silently returns a sample.
- Live readings are cached for five minutes per normalized city, up to 100 entries. The timestamp is the provider's observation or model time at the location. Missing visibility is displayed as unavailable. No hourly or future predictions are made.

## Spring AI and Ollama

[Install Ollama on Windows](https://ollama.com/download/windows) if necessary. Open the Ollama desktop app and run the following in PowerShell.

```powershell
ollama list
# Run the next command only if this model is missing
ollama pull qwen3.5:4b
Invoke-RestMethod http://127.0.0.1:11434/api/tags
```

If the service is stopped, run `ollama serve` in another terminal. Only one server should listen on 11434. Select a city, topic and language, then **Get AI advice**. A real reply is identified by **Spring AI · qwen3.5:4b** and `generatedByAi=true`. **Basic tip · Rule-based** means a Java rule produced the tip. Check the model name, service and memory. After a slow first load, try again. The model weights are a separate Ollama download.

The browser calls Spring Boot. The backend passes a fixed question, the selected language and server-fetched measurements to the Spring AI ChatClient. The default Ollama URL points to your own computer. The city search goes to the selected weather provider in Live mode. The local model cannot request additional data or tools. Readings come from the weather service. Generated advice can be inaccurate.

In Eclipse, edit **Run → Run Configurations → Java Application → WeatherAiApplication → Environment → New**, then **Apply → Run**. Stop any old process first. In PowerShell, use the current terminal session, e.g. `$env:PORT="8081"`, before starting the app. Do not put keys into HTML, Java, Git or shared launch files.

| Variable | Default | Use |
| --- | --- | --- |
| PORT | 8080 | Local app port |
| OPENWEATHER_API_KEY | blank | Optional OpenWeather provider |
| OLLAMA_BASE_URL | http://127.0.0.1:11434 | Ollama server |
| OLLAMA_MODEL | qwen3.5:4b | Exact installed Ollama chat tag |
| AI_ENABLED | true | false selects only rule-based advice |

The server binds to 127.0.0.1 for local practice. It has no user accounts. Review access controls, quotas and provider terms before public use.

## REST practice

Open Postman and import `docs/Skywise.postman_collection.json`. Adjust its baseUrl variable if you changed the port.

| Method | Path | Purpose |
| --- | --- | --- |
| GET | /api/weather?city=Patna | Live city weather |
| GET | /api/weather?city=Supaul&demo=true | Sample rain |
| POST | /api/weather/advice | Read the latest weather for the city and ask about a topic |

Send JSON with `Content-Type: application/json` for the POST request.

```json
{
  "city": "Supaul",
  "demo": true,
  "topic": "UMBRELLA",
  "language": "HINGLISH"
}
```

Topics are `OUTFIT`, `COMMUTE`, `UMBRELLA` and `WALK`. Use `HINGLISH` or `ENGLISH`. Omit demo or set it to false for a live lookup. The reply contains the exact weather snapshot used, topic, language, text, generatedByAi, model and status. Status is AI, DISABLED, UNAVAILABLE or EMPTY_RESPONSE. On fallback the model is null and the valid reading is preserved. °F is a browser display preference. The backend and AI prompt use °C.

```powershell
$base = "http://127.0.0.1:8080/api/weather"
Invoke-RestMethod "$($base)?city=Patna&demo=true"
$body = @{city="Supaul"; demo=$true; topic="UMBRELLA"; language="HINGLISH"} | ConvertTo-Json
Invoke-RestMethod "$base/advice" -Method Post -ContentType "application/json" -Body $body
```

Expect 400 for a bad request, 404 for a missing city, 502 for a provider error and 503 if the weather quota is reached. The default response for an AI outage is HTTP 200 with a labelled rule-based tip.

## Read the code in this order

| File or class | What to follow |
| --- | --- |
| pom.xml and application.properties | Boot 4.2.1, Spring AI 2.1.1 BOM, Ollama model and timeouts |
| WeatherAiApplication | Spring's entry point and default component scan |
| api/WeatherController | GET parameters and POST request body |
| weather/Weather | The response record and sky categories |
| weather/WeatherService | City validation, demo selection, in-memory cache and safe errors |
| weather/WeatherClient | RestClient calls and Jackson JSON mapping for each provider |
| weather/DemoWeather | Fixed offline samples |
| ai/AdviceService | ChatClient prompt, model response and fallback rules |
| api/ApiException and api/ApiErrors | Error messages and HTTP statuses |
| src/main/resources/static | HTML, JavaScript fetch calls, CSS, SVG illustrations and local DM Sans fonts |
| WeatherApplicationTests | Real HTTP tests with local weather and Ollama test servers |

Spring MVC replaces the old servlet form mapping. Jackson maps the JSON to records, which avoids manual Gson casts. The web page reads JSON through fetch instead of JSP attributes. For a practice exercise, change the Supaul sample, restart, then inspect the JSON and the dashboard before changing the AI prompt.

## Push the source to your own GitHub repository

Create a new empty repository on GitHub. In PowerShell, open the extracted folder that contains the pom.xml. Replace YOUR-USERNAME and YOUR-REPO before using the remote command.

```powershell
git init
git add .
git status --short
git commit -m "Build Skywise weather dashboard with Spring Boot and Spring AI"
git branch -M main
git remote add origin https://github.com/YOUR-USERNAME/YOUR-REPO.git
git push -u origin main
```

The included .gitignore keeps dist, target, Eclipse metadata and private local settings out of Git. If uploading with the GitHub website, leave out dist and target manually. Include .mvn/wrapper, .gitignore and .gitattributes. GitHub hosts the source. The REST backend runs on a Java server.

## References and notices

- [Spring AI setup](https://docs.spring.io/spring-ai/reference/get-started/project-setup.html) and [Ollama Chat](https://docs.spring.io/spring-ai/reference/integrations/models/ollama/chat.html)
- [Ollama on Windows](https://docs.ollama.com/windows) and [Qwen 3.5 4B](https://ollama.com/library/qwen3.5:4b)
- [Open-Meteo current conditions](https://open-meteo.com/en/docs) and [geocoding](https://open-meteo.com/en/docs/geocoding-api). Location data from [GeoNames](https://www.geonames.org/). Readings are rounded, weather codes labelled, visibility converted to km and timestamps localized. [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/).
- [OpenWeather geocoding](https://openweathermap.org/api/geocoding-api) and [current weather](https://openweathermap.org/api/current)
- The Maven Wrapper scripts are from Apache Maven Wrapper 3.3.4 (Apache License 2.0 in docs). DM Sans is bundled with its SIL Open Font License in the fonts folder. Third-party Java dependencies retain their own licences and notices in the executable JAR.
