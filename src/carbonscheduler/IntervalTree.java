
package carbonscheduler;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Balanced interval tree for carbon-intensity forecast slots.
 *
 * Each interval uses the half-open format [start, end).
 * Forecast slots must be valid and non-overlapping.
 */
public class IntervalTree {

    private static class Node {

        final Slot slot;

        int maxEnd;

        Node left;
        Node right;

        Node(Slot slot) {

            this.slot = slot;
            this.maxEnd = slot.end();
        }
    }

    private final Node root;

    // ---------------------------------------------------------
    // CONSTRUCTOR
    // ---------------------------------------------------------

    public IntervalTree(List<Slot> slots) {

        if (slots == null) {
            throw new IllegalArgumentException(
                    "Forecast slots cannot be null."
            );
        }

        List<Slot> sorted = new ArrayList<>(slots);

        for (Slot slot : sorted) {

            if (slot == null) {
                throw new IllegalArgumentException(
                        "Forecast slots cannot contain null values."
                );
            }

            if (slot.start() >= slot.end()) {
                throw new IllegalArgumentException(
                        "Each forecast slot must have a valid duration."
                );
            }

            if (!Double.isFinite(slot.intensity())
                    || slot.intensity() < 0) {

                throw new IllegalArgumentException(
                        "Forecast intensity must be finite and non-negative."
                );
            }
        }

        sorted.sort(
                Comparator.comparingInt(Slot::start)
        );

        validateNonOverlapping(sorted);

        root = build(
                sorted,
                0,
                sorted.size() - 1
        );
    }

    // ---------------------------------------------------------
    // VALIDATION
    // ---------------------------------------------------------

    private void validateNonOverlapping(
            List<Slot> slots) {

        for (int i = 1; i < slots.size(); i++) {

            Slot previous = slots.get(i - 1);
            Slot current = slots.get(i);

            if (current.start() < previous.end()) {

                throw new IllegalArgumentException(
                        "Forecast slots must not overlap."
                );
            }
        }
    }

    // ---------------------------------------------------------
    // BALANCED TREE CONSTRUCTION
    // ---------------------------------------------------------

    private Node build(
            List<Slot> slots,
            int low,
            int high) {

        if (low > high) {
            return null;
        }

        int mid = low + (high - low) / 2;

        Node node = new Node(slots.get(mid));

        node.left = build(
                slots,
                low,
                mid - 1
        );

        node.right = build(
                slots,
                mid + 1,
                high
        );

        updateMaxEnd(node);

        return node;
    }

    /**
     * Updates the maximum end boundary in a subtree.
     */
    private void updateMaxEnd(Node node) {

        if (node == null) {
            return;
        }

        int max = node.slot.end();

        if (node.left != null) {
            max = Math.max(
                    max,
                    node.left.maxEnd
            );
        }

        if (node.right != null) {
            max = Math.max(
                    max,
                    node.right.maxEnd
            );
        }

        node.maxEnd = max;
    }

    // ---------------------------------------------------------
    // INTERVAL QUERY
    // ---------------------------------------------------------

    /**
     * Returns all slots overlapping [low, high).
     */
    public List<Slot> query(
            int low,
            int high) {

        List<Slot> result = new ArrayList<>();

        if (low >= high) {
            return result;
        }

        query(
                root,
                low,
                high,
                result
        );

        return result;
    }

    private void query(
            Node node,
            int low,
            int high,
            List<Slot> result) {

        if (node == null || node.maxEnd <= low) {
            return;
        }

        // Search left subtree.
        query(
                node.left,
                low,
                high,
                result
        );

        // Check current interval.
        if (node.slot.start() < high
                && node.slot.end() > low) {

            result.add(node.slot);
        }

        // Right subtree cannot overlap if its starting
        // boundary is already beyond the requested range.
        if (node.slot.start() < high) {

            query(
                    node.right,
                    low,
                    high,
                    result
            );
        }
    }

    // ---------------------------------------------------------
    // TIME-WEIGHTED MEAN INTENSITY
    // ---------------------------------------------------------

    /**
     * Calculates time-weighted average carbon intensity.
     *
     * Returns NaN when:
     * - The requested interval is invalid.
     * - Forecast coverage is incomplete.
     * - The calculation produces an invalid result.
     *
     * The requested interval is [low, high).
     */
    public double meanIntensity(
            int low,
            int high) {

        if (low >= high) {
            return Double.NaN;
        }

        List<Slot> matching = query(
                low,
                high
        );

        long required = (long) high - low;

        long covered = 0;

        double weightedSum = 0;
        double compensation = 0;

        for (Slot slot : matching) {

            int start = Math.max(
                    low,
                    slot.start()
            );

            int end = Math.min(
                    high,
                    slot.end()
            );

            long duration = (long) end - start;

            if (duration <= 0) {
                continue;
            }

            covered += duration;

            // Kahan summation reduces floating-point
            // precision errors during accumulation.
            double contribution =
                    duration * slot.intensity();

            double adjusted =
                    contribution - compensation;

            double nextSum =
                    weightedSum + adjusted;

            compensation =
                    (nextSum - weightedSum) - adjusted;

            weightedSum = nextSum;
        }

        // Never calculate an average from incomplete coverage.
        if (covered != required) {
            return Double.NaN;
        }

        double average = weightedSum / required;

        return Double.isFinite(average)
                ? average
                : Double.NaN;
    }
}
