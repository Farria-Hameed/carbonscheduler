
package carbonscheduler;

import carbonscheduler.Model.*;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.PriorityQueue;

/**
 * Spatio-temporal carbon-aware planner.
 * Uses a Min-Heap to select the lowest-emission candidate.
 */
public class Planner {

    private final DSU groups;
    private final Map<String, IntervalTree> treeByRoot;

    public Planner(DSU groups, Map<String, IntervalTree> treeByRoot) {
        this.groups = Objects.requireNonNull(
                groups, "DSU groups cannot be null."
        );

        this.treeByRoot = Map.copyOf(
                Objects.requireNonNull(
                        treeByRoot, "Interval tree map cannot be null."
                )
        );
    }

    /**
     * Estimates emissions in grams of CO2.
     */
    public static double emissions(
            double kw,
            double factor,
            int runHours,
            double intensity) {

        if (!Double.isFinite(kw) || kw <= 0
                || !Double.isFinite(factor) || factor <= 0
                || runHours <= 0
                || !Double.isFinite(intensity) || intensity < 0) {

            return Double.NaN;
        }

        double result = kw * factor * runHours * intensity;

        return Double.isFinite(result) && result >= 0
                ? result
                : Double.NaN;
    }

    /**
     * Returns the mean carbon intensity for the complete execution window.
     * Returns NaN when forecast coverage is incomplete.
     */
    public double meanIntensity(SimNode node, int start, int runHours) {

        if (node == null || start < 0 || runHours <= 0) {
            return Double.NaN;
        }

        final int end;

        try {
            end = Math.addExact(start, runHours);
        } catch (ArithmeticException ex) {
            return Double.NaN;
        }

        String root = groups.find(node.name());

        IntervalTree tree = treeByRoot.get(root);

        if (tree == null) {
            return Double.NaN;
        }

        return tree.meanIntensity(start, end);
    }

    /**
     * Calculates projected emissions for one node and start time.
     */
    public double projected(Job job, SimNode node, int start) {

        if (job == null || node == null) {
            return Double.NaN;
        }

        double intensity = meanIntensity(
                node, start, job.runHours()
        );

        if (!Double.isFinite(intensity)) {
            return Double.NaN;
        }

        return emissions(
                job.kw(),
                node.powerFactor(),
                job.runHours(),
                intensity
        );
    }

    /**
     * Finds the lowest-emission candidate using a Min-Heap.
     *
     * The execution must start between from and to, inclusive.
     * Returns null if no valid candidate exists.
     */
    public Candidate plan(
            Job job,
            List<SimNode> nodes,
            int from,
            int to) {

        if (job == null || nodes == null || nodes.isEmpty()
                || from < 0 || to < from) {
            return null;
        }

        PriorityQueue<Candidate> heap = new PriorityQueue<>();

        for (SimNode node : nodes) {

            if (node == null) {
                continue;
            }

            for (int start = from; ; start++) {

                double projectedEmissions = projected(
                        job, node, start
                );

                if (Double.isFinite(projectedEmissions)
                        && projectedEmissions >= 0) {

                    heap.add(new Candidate(
                            node.name(),
                            start,
                            projectedEmissions
                    ));
                }

                if (start == to) {
                    break;
                }
            }
        }

        return heap.poll();
    }
}
