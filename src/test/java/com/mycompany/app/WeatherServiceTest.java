package com.mycompany.app;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class WeatherServiceTest {
    private static final String SPLIT_FORECAST_URL = "https://api.open-meteo.com/v1/forecast"
            + "?latitude=43.5089&longitude=16.4402"
            + "&current=temperature_2m,relative_humidity_2m,apparent_temperature,is_day,precipitation,rain,weather_code,wind_speed_10m"
            + "&timezone=Europe/Zagreb";

    @Test
    void fetchesAndReturnsTheSplitForecast() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo(SPLIT_FORECAST_URL))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        {"current":{"temperature_2m":24.5}}
                        """, MediaType.APPLICATION_JSON));
        WeatherService weatherService = new WeatherService(builder.build());

        assertThat(weatherService.getSplitWeather().path("current").path("temperature_2m").asDouble())
                .isEqualTo(24.5);

        server.verify();
    }
}
