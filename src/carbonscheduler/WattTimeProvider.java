
package carbonscheduler;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;

/**
 * Carbon forecast provider using the WattTime API.
 *
 * Uses the co2_moer marginal emissions signal.
 */
public class WattTimeProvider implements CarbonProvider {

    private static final String BASE =
            "https://api.watttime.org";

    /**
     * Conversion factor, assuming source values are in lbs/MWh.
     *
     * 1 lbs/MWh = 0.453592 g/kWh
     */
    private static final double LBS_PER_MWH_TO_G_PER_KWH =
            0.453592;

    private static final long TOKEN_REFRESH_INTERVAL =
            25 * 60 * 1_000_000_000L;

    private final String user;
    private final String pass;

    private String cachedToken;

    private long tokenCreatedAt;

    public WattTimeProvider(String user, String pass) {

        if (user == null || user.isBlank()) {
            throw new IllegalArgumentException(
                    "WattTime username cannot be empty."
            );
        }

        if (pass == null || pass.isBlank()) {
            throw new IllegalArgumentException(
                    "WattTime password cannot be empty."
            );
        }

        this.user = user;
        this.pass = pass;
    }

    @Override
    public String name() {
        return "WattTime";
    }

    /**
     * Returns a cached access token when it is still valid.
     * Otherwise, authenticates again.
     *
     * Uses monotonic time to avoid system-clock changes
     * affecting token expiry calculations.
     */
    private synchronized String token() throws Exception {

        long now = System.nanoTime();

        boolean expired = cachedToken == null
                || now - tokenCreatedAt >= TOKEN_REFRESH_INTERVAL;

        if (expired) {

            String credentials = user + ":" + pass;

            String basic = Base64.getEncoder().encodeToString(
                    credentials.getBytes(StandardCharsets.UTF_8)
            );

            String json = HttpUtil.get(
                    BASE + "/login",
                    Map.of(
                            "Authorization",
                            "Basic " + basic
                    )
            );

            String newToken = HttpUtil.extractString(
                    json,
                    "token"
            );

            if (newToken == null || newToken.isBlank()) {

                cachedToken = null;

                throw new RuntimeException(
                        "WattTime authentication failed: "
                        + "no valid access token was returned."
                );
            }

            cachedToken = newToken;
            tokenCreatedAt = System.nanoTime();
        }

        return cachedToken;
    }

    /**
     * Finds a WattTime region using geographic coordinates.
     *
     * The returned region code can be passed to hourlyForecast().
     */
    public String regionFromLocation(
            double latitude,
            double longitude) throws Exception {

        validateCoordinates(latitude, longitude);

        String url = BASE
                + "/v3/region-from-loc?latitude="
                + latitude
                + "&longitude="
                + longitude
                + "&signal_type=co2_moer";

        String json = HttpUtil.get(
                url,
                Map.of(
                        "Authorization",
                        "Bearer " + token()
                )
        );

        String region = HttpUtil.extractString(
                json,
                "region"
        );

        if (region == null || region.isBlank()) {

            throw new RuntimeException(
                    "WattTime did not return a valid region code."
            );
        }

        return region.trim();
    }

    /**
     * Retrieves the hourly marginal emissions forecast.
     *
     * Expected source unit: lbs/MWh.
     * Converted unit: gCO2/kWh.
     */
    @Override
    public double[] hourlyForecast(
            String region,
            int hours) throws Exception {

        validateRegion(region);

        if (hours <= 0) {
            throw new IllegalArgumentException(
                    "Forecast hours must be greater than zero."
            );
        }

        String url = BASE
                + "/v3/forecast?region="
                + HttpUtil.enc(region.trim())
                + "&signal_type=co2_moer";

        String json = HttpUtil.get(
                url,
                Map.of(
                        "Authorization",
                        "Bearer " + token()
                )
        );

        List<Object[]> points = HttpUtil.extractPoints(
                json,
                "point_time",
                "value"
        );

        if (points.isEmpty()) {

            throw new RuntimeException(
                    "WattTime returned no usable forecast points "
                    + "for region: " + region
            );
        }

        // Convert source values from lbs/MWh to gCO2/kWh.
        List<Object[]> convertedPoints = new ArrayList<>();

        for (Object[] point : points) {

            double sourceValue = (Double) point[1];

            double converted = sourceValue
                    * LBS_PER_MWH_TO_G_PER_KWH;

            if (!Double.isFinite(converted) || converted < 0) {

                throw new RuntimeException(
                        "WattTime returned a negative or invalid "
                        + "MOER value for region: " + region
                );
            }

            convertedPoints.add(new Object[]{
                point[0],
                converted
            });
        }

        return HttpUtil.toHourly(
                convertedPoints,
                hours
        );
    }

    /**
     * Validates geographic coordinates.
     */
    private void validateCoordinates(
            double latitude,
            double longitude) {

        if (!Double.isFinite(latitude)
                || latitude < -90
                || latitude > 90) {

            throw new IllegalArgumentException(
                    "Latitude must be between -90 and 90."
            );
        }

        if (!Double.isFinite(longitude)
                || longitude < -180
                || longitude > 180) {

            throw new IllegalArgumentException(
                    "Longitude must be between -180 and 180."
            );
        }
    }

    /**
     * Validates a WattTime region identifier.
     */
    private void validateRegion(String region) {

        if (region == null || region.isBlank()) {
            throw new IllegalArgumentException(
                    "WattTime region cannot be empty."
            );
        }
    }
}
