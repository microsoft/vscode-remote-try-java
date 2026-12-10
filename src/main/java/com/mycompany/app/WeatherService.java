package com.mycompany.app;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

@Service
public class WeatherService {
    private static final String SPLIT_FORECAST_URL = "https://api.open-meteo.com/v1/forecast"
            + "?latitude=43.5089&longitude=16.4402"
            + "&current=temperature_2m,relative_humidity_2m,apparent_temperature,is_day,precipitation,rain,weather_code,wind_speed_10m"
            + "&timezone=Europe/Zagreb";

    private final RestClient restClient;

    public WeatherService(RestClient openMeteoRestClient) {
        this.restClient = openMeteoRestClient;
    }

    public JsonNode getSplitWeather() {
        return restClient.get()
                .uri(SPLIT_FORECAST_URL)
                .retrieve()
                .body(JsonNode.class);
    }
}
