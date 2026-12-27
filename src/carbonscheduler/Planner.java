
package carbonscheduler;

import carbonscheduler.Model.*;

import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Spatio-temporal carbon-aware planner.
 *
 * Selects the lowest-emission candidate across
 * available nodes and permitted execution times.
 *
 * Uses single-pass minimum selection to avoid
 * storing every candidate in a PriorityQueue.
 */
public class Planner {

    private final DSU groups;
    private final Map<String, IntervalTree> treeByRoot;

    // ---------------------------------------------------------
    // CONSTRUCTOR
    // ---------------------------------------------------------

    public Planner(
            DSU groups,
            Map<String, IntervalTree> treeByRoot) {

        this.groups = Objects.requireNonNull(
                groups,
                "DSU groups cannot be null."
        );

        this.treeByRoot = Map.copyOf(
                Objects.requireNonNull(
                        treeByRoot,
                        "Interval tree map cannot be null."
                )
        );
    }

    // ---------------------------------------------------------
    // EMISSIONS CALCULATION
    // ---------------------------------------------------------

    /**
     * Estimates emissions in grams of CO2.
     *
     * Formula:
     * kW x power factor x runtime x carbon intensity
     */
    public static double emissions(
            double kw,
            double factor,
            int runHours,
            double intensity) {

        if (!Double.isFinite(kw) || kw <= 0
                || !Double.isFinite(factor) || factor <= 0
                || runHours <= 0
                || !Double.isFinite(intensity)
                || intensity < 0) {

            return Double.NaN;
        }

        double result =
                kw * factor * runHours * intensity;

        return Double.isFinite(result) && result >= 0
                ? result
                : Double.NaN;
    }

    // ---------------------------------------------------------
    // MEAN CARBON INTENSITY
    // ---------------------------------------------------------

    /**
     * Returns the mean carbon intensity for the complete
     * execution window on the specified node.
     *
     * Returns NaN if the node has no valid forecast mapping
     * or forecast coverage is incomplete.
     */
    public double meanIntensity(
            SimNode node,
            int start,
            int runHours) {

        if (node == null
                || node.name() == null
                || node.name().isBlank()
                || start < 0
                || runHours <= 0) {

            return Double.NaN;
        }

        final int end;

        try {
            end = Math.addExact(
                    start,
                    runHours
            );

        } catch (ArithmeticException ex) {
            return Double.NaN;
        }

        // Do not automatically create an unknown DSU node.
        if (!groups.contains(node.name())) {
            return Double.NaN;
        }

        String root = groups.findExisting(
                node.name()
        );

        IntervalTree tree = treeByRoot.get(root);

        if (tree == null) {
            return Double.NaN;
        }

        return tree.meanIntensity(
                start,
                end
        );
    }

    // ---------------------------------------------------------
    // PROJECTED EMISSIONS
    // ---------------------------------------------------------

    /**
     * Calculates projected emissions for one node
     * and one possible execution start time.
     */
    public double projected(
            Job job,
            SimNode node,
            int start) {

        if (job == null || node == null) {
            return Double.NaN;
        }

        double intensity = meanIntensity(
                node,
                start,
                job.runHours()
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

    // ---------------------------------------------------------
    // BEST CANDIDATE PLANNING
    // ---------------------------------------------------------

    /**
     * Finds the lowest-emission candidate.
     *
     * Execution may start anywhere between from and to,
     * inclusive.
     *
     * Returns null if no valid candidate exists.
     *
     * Memory usage is constant with respect to the
     * number of candidate combinations.
     */
    public Candidate plan(
            Job job,
            List<SimNode> nodes,
            int from,
            int to) {

        if (job == null
                || nodes == null
                || nodes.isEmpty()
                || from < 0
                || to < from) {

            return null;
        }

        Candidate bestCandidate = null;

        for (SimNode node : nodes) {

            if (node == null) {
                continue;
            }

            for (int start = from; ; start++) {

                double projectedEmissions = projected(
                        job,
                        node,
                        start
                );

                if (Double.isFinite(projectedEmissions)
                        && projectedEmissions >= 0) {

                    Candidate candidate = new Candidate(
                            node.name(),
                            start,
                            projectedEmissions
                    );

                    // Use Candidate's existing natural ordering
                    // to preserve the previous priority comparison.
                    if (bestCandidate == null
                            || candidate.compareTo(bestCandidate) < 0) {

                        bestCandidate = candidate;
                    }
                }

                // Avoid integer overflow when to == Integer.MAX_VALUE.
                if (start == to) {
                    break;
                }
            }
        }

        return bestCandidate;
    }
}
