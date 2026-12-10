# Weather API

`GET /weather` returns the Open-Meteo forecast fields together with `weatherStatus` for today and `history` for the two previous completed days. Each status has a Split-local date, a lowercase `level` (`green`, `yellow`, or `red`), and a `reasons` list.

The status is a simple informational heuristic based on the daily weather code, precipitation total, and maximum wind gust. It is not an official weather alert or safety warning.

Red takes precedence over yellow:

- **Red:** weather code 95–99, precipitation at least 30 mm/day, or maximum gust at least 70 km/h.
- **Yellow:** weather code 45–86, precipitation at least 10 mm/day, or maximum gust at least 40 km/h.
- **Green:** none of those conditions.

If the provider request fails or returns invalid data, the endpoint responds with HTTP 502 and a `ProblemDetail` message. Provider responses are cached in the running JVM for 10 minutes; failed responses are not cached.
