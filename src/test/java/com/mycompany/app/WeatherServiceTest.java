package com.mycompany.app;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class WeatherServiceTest {
    private static final String SPLIT_FORECAST_URL = "https://api.open-meteo.com/v1/forecast"
            + "?latitude=43.5089&longitude=16.4402"
            + "&current=temperature_2m,relative_humidity_2m,apparent_temperature,is_day,precipitation,rain,weather_code,wind_speed_10m"
            + "&daily=weather_code,precipitation_sum,wind_gusts_10m_max"
            + "&past_days=2"
            + "&timezone=Europe/Zagreb";
    private static final ZoneId SPLIT_TIME_ZONE = ZoneId.of("Europe/Zagreb");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 10);
    private static final Clock FIXED_CLOCK = Clock.fixed(
            TODAY.atStartOfDay(SPLIT_TIME_ZONE).toInstant(),
            SPLIT_TIME_ZONE);

    @Test
    void fetchesForecastAndAddsDailyStatusesWhileCachingProviderResponse() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo(SPLIT_FORECAST_URL))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(
                        forecastJson(new int[] {95, 61, 3, 3}, new double[] {31, 12, 0, 0},
                                new double[] {75, 50, 5, 5}),
                        MediaType.APPLICATION_JSON));
        WeatherService weatherService = createWeatherService(builder.build());

        var response = weatherService.getSplitWeather();

        assertThat(response.path("current").path("temperature_2m").asDouble()).isEqualTo(24.5);
        assertThat(response.path("weatherStatus").path("date").asText()).isEqualTo(TODAY.toString());
        assertThat(response.path("weatherStatus").path("level").asText()).isEqualTo("green");
        assertThat(response.path("weatherStatus").path("reasons").size()).isZero();
        assertThat(response.path("history").size()).isEqualTo(2);
        assertThat(response.path("history").get(0).path("date").asText()).isEqualTo(TODAY.minusDays(2).toString());
        assertThat(response.path("history").get(0).path("level").asText()).isEqualTo("red");
        assertThat(response.path("history").get(0).path("reasons").size()).isEqualTo(3);
        assertThat(response.path("history").get(1).path("date").asText()).isEqualTo(TODAY.minusDays(1).toString());
        assertThat(response.path("history").get(1).path("level").asText()).isEqualTo("yellow");
        assertThat(response.path("history").get(1).path("reasons").size()).isEqualTo(3);

        assertThat(weatherService.getSplitWeather()).isEqualTo(response);

        server.verify();
    }

    @Test
    void providerFailuresAreReturnedAsErrorsAndAreNotCached() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo(SPLIT_FORECAST_URL))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withServerError());
        server.expect(requestTo(SPLIT_FORECAST_URL))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(
                        forecastJson(new int[] {3, 3, 3, 3}, new double[] {10, 30, 0, 0},
                                new double[] {40, 70, 0, 0}),
                        MediaType.APPLICATION_JSON));
        WeatherService weatherService = createWeatherService(builder.build());

        assertThatThrownBy(weatherService::getSplitWeather)
                .isInstanceOf(WeatherProviderException.class)
                .hasCauseInstanceOf(RestClientResponseException.class);
        var response = weatherService.getSplitWeather();

        assertThat(response.path("history").get(0).path("level").asText()).isEqualTo("yellow");
        assertThat(response.path("history").get(0).path("reasons").size()).isEqualTo(2);
        assertThat(response.path("history").get(1).path("level").asText()).isEqualTo("red");
        assertThat(response.path("history").get(1).path("reasons").size()).isEqualTo(2);

        server.verify();
    }

    @Test
    void malformedProviderResponseIsRejectedBeforeItIsCached() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo(SPLIT_FORECAST_URL))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        {"daily":{}}
                        """, MediaType.APPLICATION_JSON));
        server.expect(requestTo(SPLIT_FORECAST_URL))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(
                        forecastJson(new int[] {3, 3, 3, 3}, new double[] {0, 0, 0, 0},
                                new double[] {0, 0, 0, 0}),
                        MediaType.APPLICATION_JSON));
        WeatherService weatherService = createWeatherService(builder.build());

        assertThatThrownBy(weatherService::getSplitWeather)
                .isInstanceOf(WeatherProviderException.class);
        assertThat(weatherService.getSplitWeather().path("weatherStatus").path("level").asText())
                .isEqualTo("green");

        server.verify();
    }

    private WeatherService createWeatherService(RestClient restClient) {
        return new WeatherService(restClient, new WeatherStatusService(FIXED_CLOCK));
    }

    private String forecastJson(int[] weatherCodes, double[] precipitation, double[] windGusts) {
        return """
                {
                  "current":{"temperature_2m":24.5},
                  "daily":{
                    "time":["%s","%s","%s","%s"],
                    "weather_code":[%d,%d,%d,%d],
                    "precipitation_sum":[%s,%s,%s,%s],
                    "wind_gusts_10m_max":[%s,%s,%s,%s]
                  }
                }
                """.formatted(
                TODAY.minusDays(2),
                TODAY.minusDays(1),
                TODAY,
                TODAY.plusDays(1),
                weatherCodes[0],
                weatherCodes[1],
                weatherCodes[2],
                weatherCodes[3],
                precipitation[0],
                precipitation[1],
                precipitation[2],
                precipitation[3],
                windGusts[0],
                windGusts[1],
                windGusts[2],
                windGusts[3]);
    }
}
