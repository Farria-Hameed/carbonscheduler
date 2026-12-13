
package carbonscheduler;

/**
 * Represents a carbon-intensity forecast interval.
 *
 * Interval format: [start, end)
 * Unit: grams of CO2 per kilowatt-hour (gCO2/kWh).
 */
public record Slot(int start, int end, double intensity) {

    public Slot {
        if (end <= start) {
            throw new IllegalArgumentException(
                    "Slot end must be greater than slot start."
            );
        }

        if (!Double.isFinite(intensity) || intensity < 0) {
            throw new IllegalArgumentException(
                    "Carbon intensity must be finite and non-negative."
            );
        }
    }
}
