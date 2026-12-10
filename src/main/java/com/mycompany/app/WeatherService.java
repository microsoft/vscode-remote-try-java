package com.mycompany.app;

import java.time.Duration;

import com.fasterxml.jackson.databind.JsonNode;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Service
public class WeatherService {
    private static final String CACHE_KEY = "split";
    private static final String SPLIT_FORECAST_URL = "https://api.open-meteo.com/v1/forecast"
            + "?latitude=43.5089&longitude=16.4402"
            + "&current=temperature_2m,relative_humidity_2m,apparent_temperature,is_day,precipitation,rain,weather_code,wind_speed_10m"
            + "&daily=weather_code,precipitation_sum,wind_gusts_10m_max"
            + "&past_days=2"
            + "&timezone=Europe/Zagreb";

    private final RestClient restClient;
    private final WeatherStatusService weatherStatusService;
    private final Cache<String, JsonNode> weatherCache = Caffeine.newBuilder()
            .expireAfterWrite(Duration.ofMinutes(10))
            .maximumSize(1)
            .build();

    public WeatherService(RestClient openMeteoRestClient, WeatherStatusService weatherStatusService) {
        this.restClient = openMeteoRestClient;
        this.weatherStatusService = weatherStatusService;
    }

    public JsonNode getSplitWeather() {
        JsonNode providerResponse = weatherCache.get(CACHE_KEY, ignored -> fetchSplitWeather());
        return weatherStatusService.addStatusInformation(providerResponse);
    }

    private JsonNode fetchSplitWeather() {
        JsonNode response;
        try {
            response = restClient.get()
                    .uri(SPLIT_FORECAST_URL)
                    .retrieve()
                    .body(JsonNode.class);
        } catch (RestClientException exception) {
            throw new WeatherProviderException("Weather provider request failed", exception);
        }
        weatherStatusService.validateProviderResponse(response);
        return response;
    }
}
