package com.mycompany.app;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(HelloController.class)
class HelloControllerTest {
    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private WeatherService weatherService;

    @Test
    void helloReturnsHelloWorld() throws Exception {
        mockMvc.perform(get("/hello"))
                .andExpect(status().isOk())
                .andExpect(content().string("hello world"));
    }

    @Test
    void weatherReturnsSplitForecast() throws Exception {
        when(weatherService.getSplitWeather()).thenReturn(objectMapper.readTree("""
                {
                  "current":{"temperature_2m":24.5,"relative_humidity_2m":61},
                  "weatherStatus":{"date":"2026-12-10","level":"green","reasons":[]},
                  "history":[
                    {"date":"2026-12-08","level":"yellow","reasons":["Rain (weather code 61)"]},
                    {"date":"2026-12-09","level":"red","reasons":["Thunderstorm (weather code 95)"]}
                  ]
                }
                """));

        mockMvc.perform(get("/weather"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.current.temperature_2m").value(24.5))
                .andExpect(jsonPath("$.current.relative_humidity_2m").value(61))
                .andExpect(jsonPath("$.weatherStatus.level").value("green"))
                .andExpect(jsonPath("$.weatherStatus.date").value("2026-12-10"))
                .andExpect(jsonPath("$.weatherStatus.reasons").isEmpty())
                .andExpect(jsonPath("$.history").isArray())
                .andExpect(jsonPath("$.history.length()").value(2))
                .andExpect(jsonPath("$.history[0].level").value("yellow"))
                .andExpect(jsonPath("$.history[0].reasons[0]").value("Rain (weather code 61)"))
                .andExpect(jsonPath("$.history[1].level").value("red"));
    }

    @Test
    void reportsProviderFailureAsBadGateway() throws Exception {
        when(weatherService.getSplitWeather())
                .thenThrow(new WeatherProviderException("Weather provider request failed"));

        mockMvc.perform(get("/weather"))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.status").value(502))
                .andExpect(jsonPath("$.detail").value("Weather data is temporarily unavailable"));
    }
}
