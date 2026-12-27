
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public final class HttpUtil {

    private static final HttpClient CLIENT =
            HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(10))
                    .followRedirects(HttpClient.Redirect.NORMAL)
                    .build();

    private static final Duration REQUEST_TIMEOUT =
            Duration.ofSeconds(20);

    private HttpUtil() {
        // Utility class.
    }

    // ---------------------------------------------------------
    // HTTP GET
    // ---------------------------------------------------------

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
                        .header("Accept", "application/json")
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

    // ---------------------------------------------------------
    // URL ENCODING
    // ---------------------------------------------------------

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

    // ---------------------------------------------------------
    // JSON POINT EXTRACTION
    // ---------------------------------------------------------

    /**
     * Extracts timestamp and numeric-value pairs from JSON.
     *
     * Supports nested JSON objects and arrays.
     *
     * Each returned Object[] contains:
     * [0] Instant
     * [1] Double
     */
    public static List<Object[]> extractPoints(
            String json,
            String timeKey,
            String valueKey) {

        validateKey(timeKey);
        validateKey(valueKey);

        List<Object[]> result = new ArrayList<>();

        if (json == null || json.isBlank()) {
            return result;
        }

        Object root = parseJson(json);

        collectPoints(
                root,
                timeKey,
                valueKey,
                result
        );

        return result;
    }

    private static void collectPoints(
            Object value,
            String timeKey,
            String valueKey,
            List<Object[]> result) {

        if (value instanceof Map<?, ?>) {

            Map<?, ?> object = (Map<?, ?>) value;

            Object timestampValue = object.get(timeKey);
            Object numericValue = object.get(valueKey);

            if (timestampValue instanceof String
                    && numericValue instanceof Number) {

                try {
                    Instant instant = OffsetDateTime.parse(
                            (String) timestampValue
                    ).toInstant();

                    double number =
                            ((Number) numericValue).doubleValue();

                    if (Double.isFinite(number)) {
                        result.add(new Object[]{
                            instant,
                            number
                        });
                    }

                } catch (RuntimeException ex) {
                    // Ignore an invalid forecast point.
                }
            }

            for (Object child : object.values()) {
                collectPoints(
                        child,
                        timeKey,
                        valueKey,
                        result
                );
            }

        } else if (value instanceof List<?>) {

            for (Object child : (List<?>) value) {
                collectPoints(
                        child,
                        timeKey,
                        valueKey,
                        result
                );
            }
        }
    }

    // ---------------------------------------------------------
    // JSON STRING EXTRACTION
    // ---------------------------------------------------------

    public static String extractString(
            String json,
            String key) {

        validateKey(key);

        if (json == null || json.isBlank()) {
            return null;
        }

        Object root = parseJson(json);
        Object value = findValue(root, key);

        return value instanceof String
                ? (String) value
                : null;
    }

    // ---------------------------------------------------------
    // JSON NUMBER EXTRACTION
    // ---------------------------------------------------------

    public static Double extractNumber(
            String json,
            String key) {

        validateKey(key);

        if (json == null || json.isBlank()) {
            return null;
        }

        Object root = parseJson(json);
        Object value = findValue(root, key);

        if (!(value instanceof Number)) {
            return null;
        }

        double number = ((Number) value).doubleValue();

        return Double.isFinite(number)
                ? number
                : null;
    }

    /**
     * Searches nested objects and arrays for the first matching key.
     */
    private static Object findValue(
            Object value,
            String key) {

        if (value instanceof Map<?, ?>) {

            Map<?, ?> object = (Map<?, ?>) value;

            if (object.containsKey(key)) {
                return object.get(key);
            }

            for (Object child : object.values()) {

                Object result = findValue(child, key);

                if (result != Missing.VALUE) {
                    return result;
                }
            }

        } else if (value instanceof List<?>) {

            for (Object child : (List<?>) value) {

                Object result = findValue(child, key);

                if (result != Missing.VALUE) {
                    return result;
                }
            }
        }

        return Missing.VALUE;
    }

    private enum Missing {
        VALUE
    }

    // ---------------------------------------------------------
    // HOURLY FORECAST CONVERSION
    // ---------------------------------------------------------

    /**
     * Converts timestamped forecast points into hourly averages.
     *
     * Hour zero begins at the current UTC hour.
     * Missing hours remain NaN.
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

            if (point == null
                    || point.length < 2
                    || !(point[0] instanceof Instant)
                    || !(point[1] instanceof Number)) {
                continue;
            }

            Instant timestamp = (Instant) point[0];

            double value =
                    ((Number) point[1]).doubleValue();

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

            if (counts[bucket] == Integer.MAX_VALUE) {
                throw new IllegalArgumentException(
                        "Too many forecast points in one hour."
                );
            }

            sums[bucket] = newSum;
            counts[bucket]++;
        }

        double[] result = new double[hours];

        boolean hasUsableValue = false;

        for (int i = 0; i < hours; i++) {

            if (counts[i] > 0) {

                result[i] = sums[i] / counts[i];

                if (Double.isFinite(result[i])) {
                    hasUsableValue = true;
                }

            } else {
                result[i] = Double.NaN;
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

    // ---------------------------------------------------------
    // JSON VALIDATION
    // ---------------------------------------------------------

    private static void validateKey(String key) {

        if (key == null || key.isBlank()) {
            throw new IllegalArgumentException(
                    "JSON property key cannot be empty."
            );
        }
    }

    private static Object parseJson(String json) {

        JsonParser parser = new JsonParser(json);

        return parser.parse();
    }

    // ---------------------------------------------------------
    // LIGHTWEIGHT JSON PARSER
    // ---------------------------------------------------------

    private static final class JsonParser {

        private final String input;
        private int position;

        JsonParser(String input) {
            this.input = Objects.requireNonNull(input);
        }

        Object parse() {

            skipWhitespace();

            Object result = parseValue();

            skipWhitespace();

            if (position != input.length()) {
                throw error("Unexpected characters after JSON value.");
            }

            return result;
        }

        private Object parseValue() {

            skipWhitespace();

            if (position >= input.length()) {
                throw error("Unexpected end of JSON.");
            }

            char current = input.charAt(position);

            switch (current) {

                case '{':
                    return parseObject();

                case '[':
                    return parseArray();

                case '"':
                    return parseString();

                case 't':
                    readLiteral("true");
                    return Boolean.TRUE;

                case 'f':
                    readLiteral("false");
                    return Boolean.FALSE;

                case 'n':
                    readLiteral("null");
                    return null;

                default:
                    if (current == '-' || isDigit(current)) {
                        return parseNumber();
                    }

                    throw error("Invalid JSON value.");
            }
        }

        private Map<String, Object> parseObject() {

            Map<String, Object> result =
                    new LinkedHashMap<>();

            expect('{');
            skipWhitespace();

            if (consume('}')) {
                return result;
            }

            while (true) {

                skipWhitespace();

                if (position >= input.length()
                        || input.charAt(position) != '"') {
                    throw error("Expected JSON object key.");
                }

                String key = parseString();

                skipWhitespace();
                expect(':');

                Object value = parseValue();

                result.put(key, value);

                skipWhitespace();

                if (consume('}')) {
                    break;
                }

                expect(',');
            }

            return result;
        }

        private List<Object> parseArray() {

            List<Object> result = new ArrayList<>();

            expect('[');
            skipWhitespace();

            if (consume(']')) {
                return result;
            }

            while (true) {

                result.add(parseValue());

                skipWhitespace();

                if (consume(']')) {
                    break;
                }

                expect(',');
            }

            return result;
        }

        private String parseString() {

            expect('"');

            StringBuilder result = new StringBuilder();

            while (position < input.length()) {

                char current = input.charAt(position++);

                if (current == '"') {
                    return result.toString();
                }

                if (current < 0x20) {
                    throw error("Invalid control character in JSON string.");
                }

                if (current != '\\') {
                    result.append(current);
                    continue;
                }

                if (position >= input.length()) {
                    throw error("Incomplete JSON escape sequence.");
                }

                char escaped = input.charAt(position++);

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
                        result.append(parseUnicode());
                        break;

                    default:
                        throw error("Invalid JSON escape sequence.");
                }
            }

            throw error("Unterminated JSON string.");
        }

        private char parseUnicode() {

            if (position + 4 > input.length()) {
                throw error("Incomplete Unicode escape.");
            }

            String hex = input.substring(
                    position,
                    position + 4
            );

            position += 4;

            try {
                return (char) Integer.parseInt(hex, 16);

            } catch (NumberFormatException ex) {
                throw error("Invalid Unicode escape.");
            }
        }

        private Number parseNumber() {

            int start = position;

            consume('-');

            if (consume('0')) {

                if (position < input.length()
                        && isDigit(input.charAt(position))) {
                    throw error("Invalid JSON number.");
                }

            } else {

                readDigits();
            }

            if (consume('.')) {
                readDigits();
            }

            if (position < input.length()
                    && (input.charAt(position) == 'e'
                    || input.charAt(position) == 'E')) {

                position++;

                if (position < input.length()
                        && (input.charAt(position) == '+'
                        || input.charAt(position) == '-')) {
                    position++;
                }

                readDigits();
            }

            String number = input.substring(start, position);

            try {
                return Double.valueOf(number);

            } catch (NumberFormatException ex) {
                throw error("Invalid JSON number.");
            }
        }

        private void readDigits() {

            int start = position;

            while (position < input.length()
                    && isDigit(input.charAt(position))) {
                position++;
            }

            if (start == position) {
                throw error("Expected a digit.");
            }
        }

        private void readLiteral(String literal) {

            if (!input.startsWith(literal, position)) {
                throw error("Invalid JSON literal.");
            }

            position += literal.length();
        }

        private void skipWhitespace() {

            while (position < input.length()) {

                char current = input.charAt(position);

                if (current == ' '
                        || current == '\n'
                        || current == '\r'
                        || current == '\t') {

                    position++;

                } else {
                    break;
                }
            }
        }

        private boolean consume(char expected) {

            if (position < input.length()
                    && input.charAt(position) == expected) {

                position++;
                return true;
            }

            return false;
        }

        private void expect(char expected) {

            if (!consume(expected)) {
                throw error("Expected '" + expected + "'.");
            }
        }

        private boolean isDigit(char value) {
            return value >= '0' && value <= '9';
        }

        private IllegalArgumentException error(String message) {

            return new IllegalArgumentException(
                    message + " Position: " + position
            );
        }
    }
}
