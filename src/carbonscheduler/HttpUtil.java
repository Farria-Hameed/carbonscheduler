
package carbonscheduler;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Shared HTTP and forecast-processing utilities.
 *
 * No external JSON library is required.
 */
public class HttpUtil {

    private static final HttpClient CLIENT =
            HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(10))
                    .followRedirects(HttpClient.Redirect.NORMAL)
                    .build();

    private static final Duration REQUEST_TIMEOUT =
            Duration.ofSeconds(20);

    private HttpUtil() {
        // Utility class: prevent object creation.
    }

    /**
     * Sends an HTTP GET request.
     *
     * Accepts successful HTTP 2xx responses.
     */
    public static String get(
            String url,
            Map<String, String> headers) throws Exception {

        if (url == null || url.isBlank()) {
            throw new IllegalArgumentException(
                    "Request URL cannot be empty."
            );
        }

        URI uri;

        try {
            uri = URI.create(url);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException(
                    "Invalid request URL.", ex
            );
        }

        String scheme = uri.getScheme();

        if (scheme == null
                || !(scheme.equalsIgnoreCase("http")
                || scheme.equalsIgnoreCase("https"))
                || uri.getHost() == null) {

            throw new IllegalArgumentException(
                    "Request URL must use HTTP or HTTPS."
            );
        }

        HttpRequest.Builder builder =
                HttpRequest.newBuilder(uri)
                        .timeout(REQUEST_TIMEOUT)
                        .GET();

        if (headers != null) {

            for (Map.Entry<String, String> entry
                    : headers.entrySet()) {

                if (entry.getKey() == null
                        || entry.getKey().isBlank()
                        || entry.getValue() == null) {

                    throw new IllegalArgumentException(
                            "HTTP headers cannot contain null or blank values."
                    );
                }

                builder.header(
                        entry.getKey(),
                        entry.getValue()
                );
            }
        }

        HttpResponse<String> response;

        try {

            response = CLIENT.send(
                    builder.build(),
                    HttpResponse.BodyHandlers.ofString(
                            StandardCharsets.UTF_8
                    )
            );

        } catch (InterruptedException ex) {

            Thread.currentThread().interrupt();

            throw new Exception(
                    "HTTP request was interrupted.", ex
            );
        }

        int status = response.statusCode();

        if (status < 200 || status >= 300) {

            throw new RuntimeException(
                    "HTTP request failed with status code "
                    + status + "."
            );
        }

        return response.body();
    }

    /**
     * URL-encodes a string using UTF-8.
     */
    public static String enc(String value) {

        if (value == null) {
            throw new IllegalArgumentException(
                    "Value to encode cannot be null."
            );
        }

        return URLEncoder.encode(
                value,
                StandardCharsets.UTF_8
        );
    }

    /**
     * Extracts timestamp and numeric-value pairs from flat JSON objects.
     *
     * Each returned Object[] contains:
     * [0] Instant
     * [1] Double
     *
     * This lightweight parser supports flat objects only.
     */
    public static List<Object[]> extractPoints(
            String json,
            String timeKey,
            String valueKey) {

        List<Object[]> result = new ArrayList<>();

        if (json == null || json.isBlank()) {
            return result;
        }

        validateKey(timeKey);
        validateKey(valueKey);

        Pattern objectPattern =
                Pattern.compile("\\{[^{}]*\\}");

        Pattern timePattern = Pattern.compile(
                "\"" + Pattern.quote(timeKey)
                + "\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\""
        );

        Pattern valuePattern = Pattern.compile(
                "\"" + Pattern.quote(valueKey)
                + "\"\\s*:\\s*(-?(?:[0-9]+(?:\\.[0-9]*)?"
                + "|\\.[0-9]+)(?:[eE][+-]?[0-9]+)?)"
        );

        Matcher objects = objectPattern.matcher(json);

        while (objects.find()) {

            String object = objects.group();

            Matcher timeMatcher =
                    timePattern.matcher(object);

            Matcher valueMatcher =
                    valuePattern.matcher(object);

            if (!timeMatcher.find()
                    || !valueMatcher.find()) {
                continue;
            }

            try {

                String timestamp =
                        unescapeJsonString(timeMatcher.group(1));

                Instant instant =
                        OffsetDateTime.parse(timestamp).toInstant();

                double value =
                        Double.parseDouble(valueMatcher.group(1));

                if (!Double.isFinite(value)) {
                    continue;
                }

                result.add(new Object[]{
                    instant,
                    value
                });

            } catch (RuntimeException ex) {
                // Ignore malformed forecast objects.
            }
        }

        return result;
    }

    /**
     * Extracts a JSON string value.
     */
    public static String extractString(
            String json,
            String key) {

        if (json == null || json.isBlank()) {
            return null;
        }

        validateKey(key);

        Pattern pattern = Pattern.compile(
                "\"" + Pattern.quote(key)
                + "\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\""
        );

        Matcher matcher = pattern.matcher(json);

        if (!matcher.find()) {
            return null;
        }

        try {
            return unescapeJsonString(matcher.group(1));
        } catch (RuntimeException ex) {
            return null;
        }
    }

    /**
     * Extracts a JSON numeric value.
     */
    public static Double extractNumber(
            String json,
            String key) {

        if (json == null || json.isBlank()) {
            return null;
        }

        validateKey(key);

        Pattern pattern = Pattern.compile(
                "\"" + Pattern.quote(key)
                + "\"\\s*:\\s*(-?(?:[0-9]+(?:\\.[0-9]*)?"
                + "|\\.[0-9]+)(?:[eE][+-]?[0-9]+)?)"
        );

        Matcher matcher = pattern.matcher(json);

        if (!matcher.find()) {
            return null;
        }

        try {

            double value =
                    Double.parseDouble(matcher.group(1));

            return Double.isFinite(value)
                    ? value
                    : null;

        } catch (NumberFormatException ex) {
            return null;
        }
    }

    /**
     * Converts timestamped forecast points into hourly averages.
     *
     * Hour zero begins at the current UTC hour.
     *
     * Missing hours remain NaN. No forecast values are invented
     * by forward-filling or backward-filling.
     */
    public static double[] toHourly(
            List<Object[]> points,
            int hours) {

        if (points == null) {
            throw new IllegalArgumentException(
                    "Forecast points cannot be null."
            );
        }

        if (hours <= 0) {
            throw new IllegalArgumentException(
                    "Forecast hours must be greater than zero."
            );
        }

        Instant start = Instant.now()
                .truncatedTo(ChronoUnit.HOURS);

        double[] sums = new double[hours];
        int[] counts = new int[hours];

        for (Object[] point : points) {

            if (point == null || point.length < 2
                    || !(point[0] instanceof Instant)
                    || !(point[1] instanceof Double)) {
                continue;
            }

            Instant timestamp = (Instant) point[0];
            double value = (Double) point[1];

            if (!Double.isFinite(value) || value < 0) {
                continue;
            }

            long difference;

            try {

                difference = Duration.between(
                        start,
                        timestamp
                ).getSeconds();

            } catch (ArithmeticException ex) {
                continue;
            }

            long index = Math.floorDiv(
                    difference,
                    3600L
            );

            if (index < 0 || index >= hours) {
                continue;
            }

            int bucket = (int) index;

            double newSum = sums[bucket] + value;

            if (!Double.isFinite(newSum)) {
                throw new IllegalArgumentException(
                        "Forecast values exceed the supported range."
                );
            }

            sums[bucket] = newSum;
            counts[bucket]++;
        }

        double[] result = new double[hours];

        for (int i = 0; i < hours; i++) {

            if (counts[i] > 0) {

                result[i] = sums[i] / counts[i];

            } else {

                result[i] = Double.NaN;
            }
        }

        boolean hasUsableValue = false;

        for (double value : result) {

            if (Double.isFinite(value)) {
                hasUsableValue = true;
                break;
            }
        }

        if (!hasUsableValue) {
            throw new RuntimeException(
                    "Provider returned no usable forecast points "
                    + "for the requested time range."
            );
        }

        return result;
    }

    /**
     * Validates JSON property names.
     */
    private static void validateKey(String key) {

        if (key == null || key.isBlank()) {
            throw new IllegalArgumentException(
                    "JSON property key cannot be empty."
            );
        }
    }

    /**
     * Decodes common JSON string escape sequences.
     */
    private static String unescapeJsonString(String value) {

        Objects.requireNonNull(value);

        StringBuilder result = new StringBuilder();

        for (int i = 0; i < value.length(); i++) {

            char current = value.charAt(i);

            if (current != '\\') {
                result.append(current);
                continue;
            }

            if (++i >= value.length()) {
                throw new IllegalArgumentException(
                        "Invalid JSON escape sequence."
                );
            }

            char escaped = value.charAt(i);

            switch (escaped) {

                case '"':
                    result.append('"');
                    break;

                case '\\':
                    result.append('\\');
                    break;

                case '/':
                    result.append('/');
                    break;

                case 'b':
                    result.append('\b');
                    break;

                case 'f':
                    result.append('\f');
                    break;

                case 'n':
                    result.append('\n');
                    break;

                case 'r':
                    result.append('\r');
                    break;

                case 't':
                    result.append('\t');
                    break;

                case 'u':

                    if (i + 4 >= value.length()) {
                        throw new IllegalArgumentException(
                                "Invalid Unicode escape sequence."
                        );
                    }

                    String hex = value.substring(i + 1, i + 5);

                    try {
                        result.append(
                                (char) Integer.parseInt(hex, 16)
                        );
                    } catch (NumberFormatException ex) {
                        throw new IllegalArgumentException(
                                "Invalid Unicode escape sequence.", ex
                        );
                    }

                    i += 4;
                    break;

                default:
                    throw new IllegalArgumentException(
                            "Unsupported JSON escape sequence."
                    );
            }
        }

        return result.toString();
    }
}

