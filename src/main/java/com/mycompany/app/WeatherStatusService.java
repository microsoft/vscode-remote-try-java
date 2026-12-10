package com.mycompany.app;

import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.stereotype.Service;

@Service
public class WeatherStatusService {
    static final java.time.ZoneId LOCATION_TIME_ZONE = java.time.ZoneId.of("Europe/Zagreb");

    private static final int CAUTION_WEATHER_CODE_MIN = 45;
    private static final int CAUTION_WEATHER_CODE_MAX = 86;
    private static final int THUNDERSTORM_WEATHER_CODE_MIN = 95;
    private static final int THUNDERSTORM_WEATHER_CODE_MAX = 99;
    private static final double YELLOW_PRECIPITATION_MM = 10;
    private static final double RED_PRECIPITATION_MM = 30;
    private static final double YELLOW_WIND_GUST_KMH = 40;
    private static final double RED_WIND_GUST_KMH = 70;

    private final Clock clock;

    public WeatherStatusService(Clock clock) {
        this.clock = clock;
    }

    public void validateProviderResponse(JsonNode providerResponse) {
        List<DailyWeather> dailyWeather = readDailyWeather(providerResponse);
        LocalDate today = LocalDate.now(clock);
        requireDate(dailyWeather, today.minusDays(2));
        requireDate(dailyWeather, today.minusDays(1));
        requireDate(dailyWeather, today);
        requireDate(dailyWeather, today.plusDays(1));
    }

    public JsonNode addStatusInformation(JsonNode providerResponse) {
        List<DailyWeather> dailyWeather = readDailyWeather(providerResponse);
        LocalDate today = LocalDate.now(clock);
        ObjectNode response = providerResponse.deepCopy();
        response.set("weatherStatus", statusNode(requireDate(dailyWeather, today)));

        ArrayNode history = response.putArray("history");
        history.add(statusNode(requireDate(dailyWeather, today.minusDays(2))));
        history.add(statusNode(requireDate(dailyWeather, today.minusDays(1))));
        return response;
    }

    private List<DailyWeather> readDailyWeather(JsonNode providerResponse) {
        if (providerResponse == null || !providerResponse.isObject()) {
            throw new WeatherProviderException("Open-Meteo returned an invalid weather response");
        }

        JsonNode daily = providerResponse.path("daily");
        JsonNode times = daily.path("time");
        JsonNode weatherCodes = daily.path("weather_code");
        JsonNode precipitationTotals = daily.path("precipitation_sum");
        JsonNode windGusts = daily.path("wind_gusts_10m_max");
        if (!times.isArray()
                || !weatherCodes.isArray()
                || !precipitationTotals.isArray()
                || !windGusts.isArray()
                || times.isEmpty()
                || weatherCodes.size() != times.size()
                || precipitationTotals.size() != times.size()
                || windGusts.size() != times.size()) {
            throw new WeatherProviderException("Open-Meteo response is missing daily weather data");
        }

        List<DailyWeather> dailyWeather = new ArrayList<>();
        Set<LocalDate> dates = new HashSet<>();
        for (int index = 0; index < times.size(); index++) {
            LocalDate date = parseDate(times.get(index));
            if (!dates.add(date)) {
                throw new WeatherProviderException("Open-Meteo response contains duplicate daily dates");
            }
            dailyWeather.add(new DailyWeather(
                    date,
                    requiredNumber(weatherCodes.get(index), "weather_code").intValue(),
                    requiredNumber(precipitationTotals.get(index), "precipitation_sum").doubleValue(),
                    requiredNumber(windGusts.get(index), "wind_gusts_10m_max").doubleValue()));
        }
        return dailyWeather;
    }

    private LocalDate parseDate(JsonNode value) {
        if (value == null || !value.isTextual()) {
            throw new WeatherProviderException("Open-Meteo response contains an invalid daily date");
        }
        try {
            return LocalDate.parse(value.asText());
        } catch (DateTimeParseException exception) {
            throw new WeatherProviderException("Open-Meteo response contains an invalid daily date", exception);
        }
    }

    private Number requiredNumber(JsonNode value, String field) {
        if (value == null || !value.isNumber()) {
            throw new WeatherProviderException("Open-Meteo response is missing daily " + field);
        }
        return value.numberValue();
    }

    private DailyWeather requireDate(List<DailyWeather> dailyWeather, LocalDate date) {
        return dailyWeather.stream()
                .filter(weather -> weather.date().equals(date))
                .findFirst()
                .orElseThrow(() -> new WeatherProviderException(
                        "Open-Meteo response is missing weather for " + date));
    }

    private ObjectNode statusNode(DailyWeather weather) {
        ClassifiedStatus status = classify(weather);
        ObjectNode result = JsonNodeFactory.instance.objectNode();
        result.put("date", weather.date().toString());
        result.put("level", status.level().jsonValue);
        ArrayNode reasons = result.putArray("reasons");
        status.reasons().forEach(reasons::add);
        return result;
    }

    private ClassifiedStatus classify(DailyWeather weather) {
        boolean thunderstorm = weather.weatherCode() >= THUNDERSTORM_WEATHER_CODE_MIN
                && weather.weatherCode() <= THUNDERSTORM_WEATHER_CODE_MAX;
        boolean cautionWeather = weather.weatherCode() >= CAUTION_WEATHER_CODE_MIN
                && weather.weatherCode() <= CAUTION_WEATHER_CODE_MAX;
        boolean redPrecipitation = weather.precipitationMm() >= RED_PRECIPITATION_MM;
        boolean yellowPrecipitation = weather.precipitationMm() >= YELLOW_PRECIPITATION_MM;
        boolean redWind = weather.maxWindGustKmh() >= RED_WIND_GUST_KMH;
        boolean yellowWind = weather.maxWindGustKmh() >= YELLOW_WIND_GUST_KMH;

        WeatherLevel level = thunderstorm || redPrecipitation || redWind
                ? WeatherLevel.RED
                : cautionWeather || yellowPrecipitation || yellowWind
                        ? WeatherLevel.YELLOW
                        : WeatherLevel.GREEN;
        List<String> reasons = new ArrayList<>();
        if (thunderstorm) {
            reasons.add("Thunderstorm (weather code " + weather.weatherCode() + ")");
        } else if (cautionWeather) {
            reasons.add(weatherDescription(weather.weatherCode())
                    + " (weather code " + weather.weatherCode() + ")");
        }
        if (yellowPrecipitation) {
            reasons.add("Daily precipitation " + formatMeasurement(weather.precipitationMm()) + " mm");
        }
        if (yellowWind) {
            reasons.add("Maximum wind gust " + formatMeasurement(weather.maxWindGustKmh()) + " km/h");
        }
        return new ClassifiedStatus(level, List.copyOf(reasons));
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

    private record DailyWeather(
            LocalDate date,
            int weatherCode,
            double precipitationMm,
            double maxWindGustKmh) {
    }

    private record ClassifiedStatus(WeatherLevel level, List<String> reasons) {
    }

    private enum WeatherLevel {
        RED("red"),
        YELLOW("yellow"),
        GREEN("green");

        private final String jsonValue;

        WeatherLevel(String jsonValue) {
            this.jsonValue = jsonValue;
        }
    }
}
