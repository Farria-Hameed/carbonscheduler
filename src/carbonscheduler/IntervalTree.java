
package carbonscheduler;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Balanced interval tree for carbon-intensity forecast slots.
 * Each interval uses the half-open format [start, end).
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

    public IntervalTree(List<Slot> slots) {
        if (slots == null) {
            throw new IllegalArgumentException(
                    "Forecast slots cannot be null."
            );
        }

        List<Slot> sorted = new ArrayList<>(slots);

        if (sorted.contains(null)) {
            throw new IllegalArgumentException(
                    "Forecast slots cannot contain null values."
            );
        }

        sorted.sort(Comparator.comparingInt(Slot::start));

        for (int i = 1; i < sorted.size(); i++) {
            if (sorted.get(i).start() < sorted.get(i - 1).end()) {
                throw new IllegalArgumentException(
                        "Forecast slots must not overlap."
                );
            }
        }

        root = build(sorted, 0, sorted.size() - 1);
    }

    private Node build(List<Slot> slots, int low, int high) {
        if (low > high) {
            return null;
        }

        int mid = low + (high - low) / 2;

        Node node = new Node(slots.get(mid));

        node.left = build(slots, low, mid - 1);
        node.right = build(slots, mid + 1, high);

        if (node.left != null) {
            node.maxEnd = Math.max(node.maxEnd, node.left.maxEnd);
        }

        if (node.right != null) {
            node.maxEnd = Math.max(node.maxEnd, node.right.maxEnd);
        }

        return node;
    }

    public List<Slot> query(int low, int high) {
        List<Slot> result = new ArrayList<>();

        if (low >= high) {
            return result;
        }

        query(root, low, high, result);

        return result;
    }

    private void query(Node node, int low, int high,
                       List<Slot> result) {

        if (node == null || node.maxEnd <= low) {
            return;
        }

        query(node.left, low, high, result);

        if (node.slot.start() < high && node.slot.end() > low) {
            result.add(node.slot);
        }

        if (node.slot.start() < high) {
            query(node.right, low, high, result);
        }
    }

    /**
     * Calculates time-weighted mean intensity.
     * Returns NaN if the requested interval is not fully covered.
     */
    public double meanIntensity(int low, int high) {

        if (low >= high) {
            return Double.NaN;
        }

        List<Slot> matching = query(low, high);

        long covered = 0;
        double weightedSum = 0;

        for (Slot slot : matching) {

            int start = Math.max(low, slot.start());
            int end = Math.min(high, slot.end());

            long duration = (long) end - start;

            covered += duration;
            weightedSum += duration * slot.intensity();
        }

        long required = (long) high - low;

        if (covered != required) {
            return Double.NaN;
        }

        double average = weightedSum / required;

        return Double.isFinite(average) ? average : Double.NaN;
    }
}
