package com.mycompany.app;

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

    @Test
    void fetchesForecastAndAddsDailyStatusesWhileCachingProviderResponse() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        LocalDate today = LocalDate.now(SPLIT_TIME_ZONE);
        server.expect(requestTo(SPLIT_FORECAST_URL))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        {
                          "current":{"temperature_2m":24.5},
                          "daily":{
                            "time":["%s","%s","%s"],
                            "weather_code":[95,61,3],
                            "precipitation_sum":[31,12,0],
                            "wind_gusts_10m_max":[75,50,5]
                          }
                        }
                        """.formatted(today.minusDays(2), today.minusDays(1), today), MediaType.APPLICATION_JSON));
        WeatherService weatherService = new WeatherService(builder.build());

        var response = weatherService.getSplitWeather();
        assertThat(response.path("current").path("temperature_2m").asDouble()).isEqualTo(24.5);
        assertThat(response.path("weatherStatus").path("date").asText()).isEqualTo(today.toString());
        assertThat(response.path("weatherStatus").path("level").asText()).isEqualTo("green");
        assertThat(response.path("weatherStatus").path("reasons").size()).isZero();
        assertThat(response.path("history").size()).isEqualTo(2);
        assertThat(response.path("history").get(0).path("date").asText()).isEqualTo(today.minusDays(2).toString());
        assertThat(response.path("history").get(0).path("level").asText()).isEqualTo("red");
        assertThat(response.path("history").get(0).path("reasons").size()).isEqualTo(3);
        assertThat(response.path("history").get(1).path("date").asText()).isEqualTo(today.minusDays(1).toString());
        assertThat(response.path("history").get(1).path("level").asText()).isEqualTo("yellow");
        assertThat(response.path("history").get(1).path("reasons").size()).isEqualTo(3);

        assertThat(weatherService.getSplitWeather()).isEqualTo(response);

        server.verify();
    }

    @Test
    void classifiesAtThresholdsAndDoesNotCacheProviderFailures() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        LocalDate today = LocalDate.now(SPLIT_TIME_ZONE);
        server.expect(requestTo(SPLIT_FORECAST_URL))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withServerError());
        server.expect(requestTo(SPLIT_FORECAST_URL))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        {
                          "daily":{
                            "time":["%s","%s","%s"],
                            "weather_code":[3,3,3],
                            "precipitation_sum":[10,30,0],
                            "wind_gusts_10m_max":[40,70,0]
                          }
                        }
                        """.formatted(today.minusDays(2), today.minusDays(1), today), MediaType.APPLICATION_JSON));
        WeatherService weatherService = new WeatherService(builder.build());

        assertThatThrownBy(weatherService::getSplitWeather)
                .isInstanceOf(RestClientResponseException.class);
        var response = weatherService.getSplitWeather();

        assertThat(response.path("history").get(0).path("level").asText()).isEqualTo("yellow");
        assertThat(response.path("history").get(0).path("reasons").size()).isEqualTo(2);
        assertThat(response.path("history").get(1).path("level").asText()).isEqualTo("red");
        assertThat(response.path("history").get(1).path("reasons").size()).isEqualTo(2);

        server.verify();
    }
}
