const el = (id) => document.getElementById(id);
let activeCity = 'Patna';
let demo = new URLSearchParams(location.search).get('demo') === 'true';
let unit = 'C';
let topic = 'OUTFIT';
let reading = null;
let weatherRequest;
let adviceRequest;

// Keep button styles and screen-reader states in sync.
function selectButton(group, value) {
  for (const button of el(group).querySelectorAll('button')) {
    button.setAttribute('aria-pressed', String(button.value === value));
  }
}

function choose(group, handler) {
  el(group).addEventListener('click', (event) => {
    const button = event.target.closest('button');
    if (button) handler(button);
  });
}

async function json(url, options) {
  const response = await fetch(url, options);
  const data = await response.json();
  if (!response.ok) throw new Error(data.message || 'Request failed. Please try again.');
  return data;
}

function clearAdvice() {
  adviceRequest?.abort();
  el('answer').hidden = true;
  el('ask').disabled = false;
}

function temperature(celsius) {
  return Math.round(unit === 'F' ? (celsius * 9) / 5 + 32 : celsius);
}

function showReading(w) {
  reading = w;
  el('hero').className = (w.day ? 'day ' : 'night ') + w.sky.toLowerCase();
  el('city').textContent = [...new Set([w.city, w.region, w.country].filter(Boolean))].join(', ');
  // observedAt is already in the city's local offset. Keep the user's PC timezone out of the display.
  let stamp = 'Demo · Sample data';
  if (w.observedAt) {
    const local = new Date(w.observedAt.slice(0, 16) + ':00Z');
    stamp =
      new Intl.DateTimeFormat('en-IN', {
        weekday: 'short',
        day: 'numeric',
        month: 'short',
        hour: 'numeric',
        minute: '2-digit',
        hour12: true,
        timeZone: 'UTC',
      }).format(local) + ' · Local time';
  }
  el('time').textContent = stamp;
  el('temp').textContent = temperature(w.temperatureC);
  el('unit').textContent = '°' + unit;
  el('condition').textContent = w.condition;
  el('feels').textContent = 'Feels like ' + temperature(w.feelsLikeC) + '°' + unit;
  el('humidity').textContent = w.humidity + '%';
  el('windSpeed').textContent = w.windKmh + ' km/h';
  el('visibility').textContent = w.visibilityKm == null ? 'Unavailable' : w.visibilityKm + ' km';
  el('pressure').textContent = w.pressureHpa + ' hPa';
  el('credit').replaceChildren();
  if (w.demo) {
    el('credit').textContent = 'Fictional readings for practice';
  } else {
    const addLink = (name, url) => {
      const a = document.createElement('a');
      a.href = url;
      a.textContent = name;
      a.rel = 'noopener noreferrer';
      a.target = '_blank';
      el('credit').append(a);
    };
    el('credit').append('Weather by ');
    if (w.source === 'OpenWeather') addLink('OpenWeather', 'https://openweathermap.org/');
    else {
      addLink('Open-Meteo', 'https://open-meteo.com/');
      el('credit').append(' · ');
      addLink('GeoNames', 'https://www.geonames.org/');
      el('credit').append(' · Rounded values · ');
      addLink('CC BY 4.0', 'https://creativecommons.org/licenses/by/4.0/');
    }
  }
  el('report').hidden = el('planner').hidden = false;
}

async function loadCity(name) {
  clearAdvice();
  weatherRequest?.abort();
  const request = new AbortController();
  weatherRequest = request;
  activeCity = name.trim();
  reading = null;
  el('report').hidden = el('planner').hidden = true;
  el('credit').replaceChildren();
  el('notice').hidden = false;
  el('notice').textContent = 'Getting weather for ' + activeCity + '…';
  el('notice').className = 'loading';
  selectButton('mode', demo ? 'demo' : 'live');
  el('quick').value = '';
  for (const button of el('cities').querySelectorAll('button')) {
    if (button.textContent.toLowerCase() === activeCity.toLowerCase())
      el('quick').value = button.textContent;
    button.setAttribute(
      'aria-pressed',
      String(button.textContent.toLowerCase() === activeCity.toLowerCase()),
    );
  }
  try {
    const params = new URLSearchParams({ city: activeCity, demo });
    const result = await json('/api/weather?' + params, { signal: request.signal });
    if (request.signal.aborted) return;
    el('notice').hidden = true;
    el('query').value = '';
    showReading(result);
  } catch (error) {
    if (request.signal.aborted) return;
    el('notice').className = 'error';
    el('notice').textContent = error.message + ' ';
    const retry = document.createElement('button');
    retry.textContent = 'Retry';
    retry.onclick = () => loadCity(activeCity);
    el('notice').append(retry);
  }
}

function answer(title, message, help = '') {
  el('origin').textContent = title;
  el('tip').textContent = message;
  el('help').textContent = help;
  el('answer').hidden = false;
}

el('planForm').addEventListener('submit', async (event) => {
  event.preventDefault();
  if (!reading) return;
  clearAdvice();
  const request = new AbortController();
  adviceRequest = request;
  el('ask').disabled = true;
  answer('Asking Ollama…', 'The first reply can take a little longer while your local model loads.');
  try {
    const data = await json('/api/weather/advice', {
      method: 'POST',
      signal: request.signal,
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ city: activeCity, demo, topic, language: el('language').value }),
    });
    if (request.signal.aborted) return;
    showReading(data.weather);
    const source = data.generatedByAi ? 'Spring AI · ' + data.model : 'Basic tip · Rule-based';
    const help = data.generatedByAi
      ? 'Based only on this reading. Check local forecasts before heading out.'
      : data.status === 'DISABLED'
        ? 'AI is switched off in your server settings.'
        : 'Ollama did not return a reply. Start Ollama and check the installed model, then try again.';
    answer(source + (demo ? ' · Demo weather' : ''), data.text, help);
  } catch (error) {
    if (!request.signal.aborted) answer('Could not get advice', error.message);
  } finally {
    if (!request.signal.aborted) el('ask').disabled = false;
  }
});

el('searchForm').addEventListener('submit', (event) => {
  event.preventDefault();
  loadCity(el('query').value);
});
for (const button of el('cities').children) {
  el('quick').add(new Option(button.textContent, button.textContent));
}
el('quick').addEventListener('change', () => loadCity(el('quick').value));
choose('cities', (button) => loadCity(button.textContent));
choose('mode', (button) => {
  demo = button.value === 'demo';
  const sampleCity = [...el('cities').children].some(
    (b) => b.textContent.toLowerCase() === activeCity.toLowerCase(),
  );
  loadCity(demo && !sampleCity ? 'Patna' : activeCity);
});
choose('units', (button) => {
  unit = button.value;
  selectButton('units', unit);
  if (reading) showReading(reading);
});
choose('topics', (button) => {
  topic = button.value;
  selectButton('topics', topic);
  clearAdvice();
});
el('language').addEventListener('change', clearAdvice);
loadCity(activeCity);
