
package carbonscheduler;

import java.util.List;
import java.util.Map;

/**
 * Carbon intensity provider using the Electricity Maps API.
 *
 * Carbon intensity unit: gCO2/kWh.
 */
public class ElectricityMapsProvider implements CarbonProvider {

    private final String apiKey;
    private final String baseUrl;

    /**
     * Creates an Electricity Maps provider.
     *
     * Example base URL:
     * https://api.electricitymaps.com/v3
     */
    public ElectricityMapsProvider(
            String apiKey,
            String baseUrl) {

        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalArgumentException(
                    "Electricity Maps API key cannot be empty."
            );
        }

        if (baseUrl == null || baseUrl.isBlank()) {
            throw new IllegalArgumentException(
                    "Electricity Maps base URL cannot be empty."
            );
        }

        String normalized = baseUrl.trim();

        while (normalized.endsWith("/")) {
            normalized = normalized.substring(
                    0,
                    normalized.length() - 1
            );
        }

        if (!normalized.startsWith("https://")) {
            throw new IllegalArgumentException(
                    "Electricity Maps API must use HTTPS."
            );
        }

        this.apiKey = apiKey.trim();
        this.baseUrl = normalized;
    }

    @Override
    public String name() {
        return "Electricity Maps";
    }

    /**
     * Retrieves the latest carbon intensity for a zone.
     */
    public double current(String zone) throws Exception {

        validateZone(zone);

        String url = baseUrl
                + "/carbon-intensity/latest?zone="
                + HttpUtil.enc(zone.trim());

        String json = HttpUtil.get(
                url,
                Map.of("auth-token", apiKey)
        );

        Double intensity = HttpUtil.extractNumber(
                json,
                "carbonIntensity"
        );

        if (intensity == null) {
            throw new RuntimeException(
                    "Electricity Maps response does not contain "
                    + "a valid carbonIntensity value."
            );
        }

        validateIntensity(intensity);

        return intensity;
    }

    /**
     * Retrieves and converts a carbon-intensity forecast
     * into hourly values.
     *
     * Missing hourly forecast values remain NaN.
     */
    @Override
    public double[] hourlyForecast(
            String zone,
            int hours) throws Exception {

        validateZone(zone);

        if (hours <= 0) {
            throw new IllegalArgumentException(
                    "Forecast hours must be greater than zero."
            );
        }

        String url = baseUrl
                + "/carbon-intensity/forecast?zone="
                + HttpUtil.enc(zone.trim());

        String json = HttpUtil.get(
                url,
                Map.of("auth-token", apiKey)
        );

        List<Object[]> points = HttpUtil.extractPoints(
                json,
                "datetime",
                "carbonIntensity"
        );

        if (points.isEmpty()) {
            throw new RuntimeException(
                    "Electricity Maps returned no usable forecast "
                    + "points for zone: " + zone
            );
        }

        double[] forecast = HttpUtil.toHourly(
                points,
                hours
        );

        for (int i = 0; i < forecast.length; i++) {

            if (Double.isFinite(forecast[i])
                    && forecast[i] < 0) {

                throw new RuntimeException(
                        "Electricity Maps returned negative "
                        + "carbon intensity at forecast hour " + i
                );
            }
        }

        return forecast;
    }

    /**
     * Validates a zone identifier.
     */
    private void validateZone(String zone) {

        if (zone == null || zone.isBlank()) {
            throw new IllegalArgumentException(
                    "Electricity Maps zone cannot be empty."
            );
        }
    }

    /**
     * Validates a carbon-intensity value.
     */
    private void validateIntensity(double intensity) {

        if (!Double.isFinite(intensity) || intensity < 0) {
            throw new RuntimeException(
                    "Electricity Maps returned an invalid "
                    + "carbon intensity value."
            );
        }
    }
}
