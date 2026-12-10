package com.mycompany.app;

import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

@Service
public class WeatherService {
    private static final String CACHE_KEY = "split";
    private static final ZoneId SPLIT_TIME_ZONE = ZoneId.of("Europe/Zagreb");
    private static final String SPLIT_FORECAST_URL = "https://api.open-meteo.com/v1/forecast"
            + "?latitude=43.5089&longitude=16.4402"
            + "&current=temperature_2m,relative_humidity_2m,apparent_temperature,is_day,precipitation,rain,weather_code,wind_speed_10m"
            + "&daily=weather_code,precipitation_sum,wind_gusts_10m_max"
            + "&past_days=2"
            + "&timezone=Europe/Zagreb";

    private final RestClient restClient;
    private final Cache<String, JsonNode> weatherCache = Caffeine.newBuilder()
            .expireAfterWrite(Duration.ofMinutes(10))
            .maximumSize(1)
            .build();

    public WeatherService(RestClient openMeteoRestClient) {
        this.restClient = openMeteoRestClient;
    }

    public JsonNode getSplitWeather() {
        JsonNode providerResponse = weatherCache.get(CACHE_KEY, key -> fetchSplitWeather());
        return addStatusInformation(providerResponse);
    }

    private JsonNode fetchSplitWeather() {
        JsonNode response = restClient.get()
                .uri(SPLIT_FORECAST_URL)
                .retrieve()
                .body(JsonNode.class);
        if (response == null || !response.isObject()) {
            throw new IllegalStateException("Open-Meteo returned an invalid weather response");
        }
        return response;
    }

    private JsonNode addStatusInformation(JsonNode providerResponse) {
        ObjectNode response = providerResponse.deepCopy();
        JsonNode daily = response.path("daily");
        JsonNode times = daily.path("time");
        if (!times.isArray()) {
            throw new IllegalStateException("Open-Meteo response is missing daily dates");
        }

        LocalDate today = LocalDate.now(SPLIT_TIME_ZONE);
        List<DailyDate> dates = new ArrayList<>();
        int todayIndex = -1;
        for (int i = 0; i < times.size(); i++) {
            JsonNode time = times.get(i);
            if (time == null || !time.isTextual()) {
                throw new IllegalStateException("Open-Meteo response contains an invalid daily date");
            }
            LocalDate date = LocalDate.parse(time.asText());
            dates.add(new DailyDate(i, date));
            if (date.equals(today)) {
                todayIndex = i;
            }
        }
        if (todayIndex < 0) {
            throw new IllegalStateException("Open-Meteo response does not contain today's weather");
        }

        List<DailyDate> previousDays = dates.stream()
                .filter(dailyDate -> dailyDate.date().isBefore(today))
                .toList();
        if (previousDays.size() < 2) {
            throw new IllegalStateException("Open-Meteo response does not contain the previous two days");
        }

        response.set("weatherStatus", createStatus(daily, todayIndex, today));
        ArrayNode history = response.putArray("history");
        for (DailyDate previousDay : previousDays.subList(previousDays.size() - 2, previousDays.size())) {
            history.add(createStatus(daily, previousDay.index(), previousDay.date()));
        }
        return response;
    }

    private ObjectNode createStatus(JsonNode daily, int index, LocalDate date) {
        int weatherCode = requiredNumber(daily, "weather_code", index).intValue();
        double precipitation = requiredNumber(daily, "precipitation_sum", index).doubleValue();
        double windGust = requiredNumber(daily, "wind_gusts_10m_max", index).doubleValue();

        boolean red = isThunderstorm(weatherCode)
                || precipitation >= 30
                || windGust >= 70;
        boolean yellow = isCautionWeather(weatherCode)
                || precipitation >= 10
                || windGust >= 40;

        ObjectNode status = JsonNodeFactory.instance.objectNode();
        status.put("date", date.toString());
        status.put("level", red ? "red" : yellow ? "yellow" : "green");
        ArrayNode reasons = status.putArray("reasons");
        if (isThunderstorm(weatherCode)) {
            reasons.add("Thunderstorm (weather code " + weatherCode + ")");
        } else if (isCautionWeather(weatherCode)) {
            reasons.add(weatherDescription(weatherCode) + " (weather code " + weatherCode + ")");
        }
        if (precipitation >= 10) {
            reasons.add("Daily precipitation " + formatMeasurement(precipitation) + " mm");
        }
        if (windGust >= 40) {
            reasons.add("Maximum wind gust " + formatMeasurement(windGust) + " km/h");
        }
        return status;
    }

    private Number requiredNumber(JsonNode daily, String field, int index) {
        JsonNode values = daily.path(field);
        JsonNode value = values.isArray() && index < values.size() ? values.get(index) : null;
        if (value == null || !value.isNumber()) {
            throw new IllegalStateException("Open-Meteo response is missing daily " + field);
        }
        return value.numberValue();
    }

    private boolean isThunderstorm(int weatherCode) {
        return weatherCode >= 95 && weatherCode <= 99;
    }

    private boolean isCautionWeather(int weatherCode) {
        return weatherCode >= 45 && weatherCode <= 86;
    }

    private String weatherDescription(int weatherCode) {
        if (weatherCode <= 48) {
            return "Fog";
        }
        if (weatherCode <= 57) {
            return "Drizzle";
        }
        if (weatherCode <= 67) {
            return "Rain";
        }
        if (weatherCode <= 77) {
            return "Snow";
        }
        if (weatherCode <= 82) {
            return "Rain showers";
        }
        return "Snow showers";
    }

    private String formatMeasurement(double value) {
        return String.format(Locale.ROOT, "%.1f", value);
    }

    private record DailyDate(int index, LocalDate date) {
    }
}
