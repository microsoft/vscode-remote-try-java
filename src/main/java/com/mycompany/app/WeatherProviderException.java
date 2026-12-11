package com.mycompany.app;

/** Indicates that weather data could not be retrieved or validated. */
public class WeatherProviderException extends RuntimeException {
  public WeatherProviderException(String message) {
    super(message);
  }

  public WeatherProviderException(String message, Throwable cause) {
    super(message, cause);
  }
}
