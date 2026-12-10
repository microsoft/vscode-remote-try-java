package com.mycompany.app;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WeatherStatusServiceTest {
    private static final ZoneId SPLIT_TIME_ZONE = ZoneId.of("Europe/Zagreb");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 10);
    private static final Clock FIXED_CLOCK = Clock.fixed(
            TODAY.atStartOfDay(SPLIT_TIME_ZONE).toInstant(),
            SPLIT_TIME_ZONE);

    private final WeatherStatusService weatherStatusService = new WeatherStatusService(FIXED_CLOCK);

    @Test
    void preservesProviderFieldsAndUsesExactlyThePreviousTwoDates() {
        JsonNode providerResponse = providerResponse(List.of(
                TODAY.minusDays(3),
                TODAY.minusDays(2),
                TODAY.minusDays(1),
                TODAY,
                TODAY.plusDays(1)), 3);

        JsonNode response = weatherStatusService.addStatusInformation(providerResponse);

        assertThat(response.path("current").path("temperature_2m").asDouble()).isEqualTo(24.5);
        assertThat(response.path("weatherStatus").path("date").asText()).isEqualTo(TODAY.toString());
        assertThat(response.path("history").size()).isEqualTo(2);
        assertThat(response.path("history").get(0).path("date").asText()).isEqualTo(TODAY.minusDays(2).toString());
        assertThat(response.path("history").get(1).path("date").asText()).isEqualTo(TODAY.minusDays(1).toString());
    }

    @Test
    void rejectsMissingPreviousDateInsteadOfSubstitutingAnOlderOne() {
        JsonNode providerResponse = providerResponse(List.of(
                TODAY.minusDays(3),
                TODAY.minusDays(2),
                TODAY,
                TODAY.plusDays(1)), 3);

        assertThatThrownBy(() -> weatherStatusService.addStatusInformation(providerResponse))
                .isInstanceOf(WeatherProviderException.class)
                .hasMessageContaining(TODAY.minusDays(1).toString());
    }

    @ParameterizedTest
    @CsvSource({
        "45, Fog",
        "51, Drizzle",
        "61, Rain",
        "71, Snow",
        "80, Rain showers",
        "85, Snow showers"
    })
    void describesCautionWeatherCodes(int weatherCode, String description) {
        JsonNode providerResponse = providerResponse(List.of(
                TODAY.minusDays(2),
                TODAY.minusDays(1),
                TODAY,
                TODAY.plusDays(1)), weatherCode);

        JsonNode status = weatherStatusService.addStatusInformation(providerResponse).path("weatherStatus");

        assertThat(status.path("level").asText()).isEqualTo("yellow");
        assertThat(status.path("reasons").get(0).asText()).startsWith(description);
    }

    private JsonNode providerResponse(List<LocalDate> dates, int todayWeatherCode) {
        ObjectNode response = JsonNodeFactory.instance.objectNode();
        response.putObject("current").put("temperature_2m", 24.5);
        ObjectNode daily = response.putObject("daily");
        ArrayNode times = daily.putArray("time");
        ArrayNode weatherCodes = daily.putArray("weather_code");
        ArrayNode precipitation = daily.putArray("precipitation_sum");
        ArrayNode windGusts = daily.putArray("wind_gusts_10m_max");
        for (LocalDate date : dates) {
            times.add(date.toString());
            weatherCodes.add(date.equals(TODAY) ? todayWeatherCode : 3);
            precipitation.add(0);
            windGusts.add(0);
        }
        return response;
    }
}
