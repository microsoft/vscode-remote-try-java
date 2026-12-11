package com.mycompany.app;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Web endpoints for the sample application. */
@RestController
public class HelloController {
  private final WeatherService weatherService;

  public HelloController(WeatherService weatherService) {
    this.weatherService = weatherService;
  }

  @GetMapping("/hello")
  public String hello() {
    return "hello world";
  }

  @GetMapping("/weather")
  public JsonNode weather() {
    return weatherService.getSplitWeather();
  }

  /**
   * Returns a safe client error when the weather provider is unavailable.
   *
   * @return the problem response
   */
  @ExceptionHandler(WeatherProviderException.class)
  public ResponseEntity<ProblemDetail> handleWeatherProviderFailure() {
    ProblemDetail problem =
        ProblemDetail.forStatusAndDetail(
            HttpStatus.BAD_GATEWAY, "Weather data is temporarily unavailable");
    return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(problem);
  }
}
