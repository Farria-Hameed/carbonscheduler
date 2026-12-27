
package carbonscheduler;

import carbonscheduler.Model.*;

import java.util.*;

public class Simulator {

    public record Row(
            Job job,
            String defNode,
            int defStart,
            double defE,
            String carNode,
            int carStart,
            double carE,
            String reason) {
    }

    private record Baseline(String node, double emissions) {
    }

    public static class Result {

        public List<Row> rows = new ArrayList<>();
        public double totalDefault;
        public double totalCarbon;
        public Map<String, double[]> trace = new LinkedHashMap<>();
        public int groups;
        public int deferredCount;
        public List<String> warnings = new ArrayList<>();

        /**
         * Returns NaN when a reliable comparison is not possible.
         */
        public double reductionPct() {

            if (!Double.isFinite(totalDefault)
                    || !Double.isFinite(totalCarbon)
                    || totalDefault <= 0) {
                return Double.NaN;
            }

            return (totalDefault - totalCarbon)
                    / totalDefault * 100.0;
        }
    }

    /**
     * Generates reproducible synthetic carbon-intensity forecasts.
     */
    public static Map<String, double[]> syntheticTrace(
            int hours, long seed) {

        if (hours < 8) {
            throw new IllegalArgumentException(
                    "At least 8 forecast hours are required."
            );
        }

        Random rnd = new Random(seed);

        String[] zones = {
            "SYN-A (hydro)",
            "SYN-B (mixed)",
            "SYN-C (coal)"
        };

        double[] base = {120, 300, 650};
        double[] amp = {40, 150, 120};
        int[] phase = {0, 8, 16};

        Map<String, double[]> result = new LinkedHashMap<>();

        for (int z = 0; z < zones.length; z++) {

            double[] values = new double[hours];

            for (int h = 0; h < hours; h++) {

                double intensity = base[z]
                        + amp[z] * Math.sin(
                                (h + phase[z]) / 24.0 * 2 * Math.PI
                        )
                        + rnd.nextGaussian() * 15;

                values[h] = Math.max(20, intensity);
            }

            result.put(zones[z], values);
        }

        return result;
    }

    /**
     * Runs a round-robin baseline and a carbon-aware simulation.
     *
     * The round-robin baseline is a project comparison strategy.
     * It is not the Kubernetes default scheduler.
     */
    public static Result run(
            Map<String, double[]> trace,
            int jobCount,
            int nodesPerZone,
            int maxFlex,
            long seed) {

        validateInputs(trace, jobCount, nodesPerZone, maxFlex);

        Map<String, double[]> safeTrace = copyTrace(trace);

        int hours = safeTrace.values()
                .iterator()
                .next().length;

        Random rnd = new Random(seed);

        Result result = new Result();
        result.trace.putAll(safeTrace);

        // -------------------------------------------------
        // 1. Create nodes and DSU zone groups
        // -------------------------------------------------

        List<SimNode> nodes = new ArrayList<>();
        Map<String, SimNode> byName = new HashMap<>();

        DSU dsu = new DSU();

        int zoneIndex = 0;

        for (String zone : safeTrace.keySet()) {

            String firstNode = null;

            for (int i = 0; i < nodesPerZone; i++) {

                String nodeName = "zone-" + zoneIndex
                        + "-n" + (i + 1);

                SimNode node = new SimNode(
                        nodeName,
                        zone,
                        0.8 + rnd.nextDouble() * 0.5
                );

                nodes.add(node);
                byName.put(nodeName, node);

                dsu.makeSet(nodeName);

                if (firstNode == null) {
                    firstNode = nodeName;
                } else {
                    dsu.union(firstNode, nodeName);
                }
            }

            zoneIndex++;
        }

        result.groups = dsu.groupCount();

        // -------------------------------------------------
        // 2. Build interval trees
        // -------------------------------------------------

        Map<String, IntervalTree> trees = new HashMap<>();

        for (SimNode node : nodes) {

            String root = dsu.find(node.name());

            if (trees.containsKey(root)) {
                continue;
            }

            double[] values = safeTrace.get(node.zone());

            List<Slot> slots = new ArrayList<>();

            for (int h = 0; h < hours; h++) {

                slots.add(new Slot(
                        h,
                        h + 1,
                        values[h]
                ));
            }

            trees.put(root, new IntervalTree(slots));
        }

        Planner planner = new Planner(dsu, trees);

        // -------------------------------------------------
        // 3. Generate jobs
        // -------------------------------------------------

        List<Job> jobs = new ArrayList<>();

        for (int i = 1; i <= jobCount; i++) {

            int runHours = 1 + rnd.nextInt(
                    Math.min(4, hours / 4)
            );

            int arrival = rnd.nextInt(
                    Math.max(1, hours / 3)
            );

            int room = Math.max(
                    0,
                    hours - arrival - runHours - 1
            );

            boolean deferrable = rnd.nextDouble() < 0.7;

            int flexibility = deferrable
                    ? rnd.nextInt(Math.min(maxFlex, room) + 1)
                    : 0;

            jobs.add(new Job(
                    i,
                    0.2 + rnd.nextDouble() * 0.6,
                    runHours,
                    arrival,
                    flexibility
            ));
        }

        // -------------------------------------------------
        // 4. Round-Robin comparison baseline
        // -------------------------------------------------

        Map<Integer, Baseline> baseline = new HashMap<>();

        double defaultTotal = 0;
        boolean baselineComplete = true;

        int roundRobinIndex = 0;

        for (Job job : jobs) {

            SimNode node = nodes.get(
                    roundRobinIndex++ % nodes.size()
            );

            double emissions = planner.projected(
                    job,
                    node,
                    job.arrive()
            );

            baseline.put(
                    job.id(),
                    new Baseline(node.name(), emissions)
            );

            if (Double.isFinite(emissions)) {

                defaultTotal += emissions;

                if (!Double.isFinite(defaultTotal)) {
                    baselineComplete = false;
                }

            } else {

                baselineComplete = false;

                result.warnings.add(
                        "Job " + job.id()
                        + ": baseline carbon data unavailable."
                );
            }
        }

        result.totalDefault = baselineComplete
                ? defaultTotal
                : Double.NaN;

        // -------------------------------------------------
        // 5. Organize jobs by arrival hour
        // -------------------------------------------------

        List<List<Job>> byArrival = new ArrayList<>();

        for (int t = 0; t < hours; t++) {
            byArrival.add(new ArrayList<>());
        }

        for (Job job : jobs) {
            byArrival.get(job.arrive()).add(job);
        }

        DeferralQueue queue = new DeferralQueue();

        Map<Integer, Row> placed = new HashMap<>();

        // -------------------------------------------------
        // 6. Carbon-aware scheduling
        // -------------------------------------------------

        for (int t = 0; t < hours; t++) {

            // Process newly arriving jobs.

            for (Job job : byArrival.get(t)) {

                int latest = job.latestStart();

                Candidate best = planner.plan(
                        job,
                        nodes,
                        t,
                        latest
                );

                if (best == null) {

                    placeBaselineFallback(
                            result,
                            baseline,
                            placed,
                            job,
                            "No valid carbon forecast candidate."
                    );

                } else if (best.start() == t) {

                    place(
                            result,
                            planner,
                            byName,
                            baseline,
                            placed,
                            job,
                            best.node(),
                            t,
                            false
                    );

                } else {

                    queue.push(job);
                }
            }

            // Release jobs whose best start is now.

            List<DeferralQueue.Release> releases =
                    queue.releaseReady(t, planner, nodes);

            for (DeferralQueue.Release release : releases) {

                place(
                        result,
                        planner,
                        byName,
                        baseline,
                        placed,
                        release.job(),
                        release.node(),
                        release.start(),
                        release.forced()
                );
            }
        }

        // -------------------------------------------------
        // 7. Handle jobs that could not be released
        // -------------------------------------------------

        for (Job job : jobs) {

            if (!placed.containsKey(job.id())) {

                placeBaselineFallback(
                        result,
                        baseline,
                        placed,
                        job,
                        "No valid forecast before simulation ended; "
                        + "baseline placement used."
                );
            }
        }

        // -------------------------------------------------
        // 8. Build final results
        // -------------------------------------------------

        result.rows = new ArrayList<>(placed.values());

        result.rows.sort(
                Comparator.comparingInt(
                        row -> row.job().id()
                )
        );

        double carbonTotal = 0;
        boolean carbonComplete = true;

        for (Row row : result.rows) {

            if (Double.isFinite(row.carE())) {

                carbonTotal += row.carE();

                if (!Double.isFinite(carbonTotal)) {
                    carbonComplete = false;
                }

            } else {

                carbonComplete = false;
            }

            if (row.carStart() > row.job().arrive()) {
                result.deferredCount++;
            }
        }

        result.totalCarbon = carbonComplete
                ? carbonTotal
                : Double.NaN;

        return result;
    }

    /**
     * Records a valid carbon-aware placement.
     */
    private static void place(
            Result result,
            Planner planner,
            Map<String, SimNode> byName,
            Map<Integer, Baseline> baseline,
            Map<Integer, Row> placed,
            Job job,
            String nodeName,
            int start,
            boolean forced) {

        SimNode node = byName.get(nodeName);

        if (node == null) {

            placeBaselineFallback(
                    result,
                    baseline,
                    placed,
                    job,
                    "Selected node was unavailable."
            );

            return;
        }

        double emissions = planner.projected(
                job,
                node,
                start
        );

        if (!Double.isFinite(emissions)) {

            placeBaselineFallback(
                    result,
                    baseline,
                    placed,
                    job,
                    "Carbon forecast became unavailable."
            );

            return;
        }

        Baseline baselinePlacement = baseline.get(job.id());

        if (baselinePlacement == null) {
            throw new IllegalStateException(
                    "Baseline placement missing for job " + job.id()
            );
        }

        double selectedIntensity = planner.meanIntensity(
                node,
                start,
                job.runHours()
        );

        String reason;

        if (start == job.arrive()) {

            reason = String.format(
                    Locale.ROOT,
                    "Ran at arrival on %s: %.1f gCO2/kWh",
                    nodeName,
                    selectedIntensity
            );

        } else if (forced) {

            reason = String.format(
                    Locale.ROOT,
                    "Forced at latest start after %d h on %s",
                    start - job.arrive(),
                    nodeName
            );

        } else {

            reason = String.format(
                    Locale.ROOT,
                    "Deferred %d h to selected forecast window on %s",
                    start - job.arrive(),
                    nodeName
            );
        }

        placed.put(
                job.id(),
                new Row(
                        job,
                        baselinePlacement.node(),
                        job.arrive(),
                        baselinePlacement.emissions(),
                        nodeName,
                        start,
                        emissions,
                        reason
                )
        );
    }

    /**
     * Uses the round-robin placement as a fallback.
     * Missing emissions remain NaN rather than being reported as zero.
     */
    private static void placeBaselineFallback(
            Result result,
            Map<Integer, Baseline> baseline,
            Map<Integer, Row> placed,
            Job job,
            String reason) {

        Baseline b = baseline.get(job.id());

        if (b == null) {
            throw new IllegalStateException(
                    "Baseline placement missing for job " + job.id()
            );
        }

        result.warnings.add(
                "Job " + job.id() + ": " + reason
        );

        placed.put(
                job.id(),
                new Row(
                        job,
                        b.node(),
                        job.arrive(),
                        b.emissions(),
                        b.node(),
                        job.arrive(),
                        b.emissions(),
                        reason
                )
        );
    }

    // -------------------------------------------------
    // Input validation and defensive copying
    // -------------------------------------------------

    private static void validateInputs(
            Map<String, double[]> trace,
            int jobCount,
            int nodesPerZone,
            int maxFlex) {

        if (trace == null || trace.isEmpty()) {
            throw new IllegalArgumentException(
                    "Forecast trace cannot be null or empty."
            );
        }

        if (jobCount < 0) {
            throw new IllegalArgumentException(
                    "Job count cannot be negative."
            );
        }

        if (nodesPerZone <= 0) {
            throw new IllegalArgumentException(
                    "Nodes per zone must be greater than zero."
            );
        }

        if (maxFlex < 0) {
            throw new IllegalArgumentException(
                    "Maximum flexibility cannot be negative."
            );
        }

        int expectedHours = -1;

        for (Map.Entry<String, double[]> entry : trace.entrySet()) {

            String zone = entry.getKey();
            double[] values = entry.getValue();

            if (zone == null || zone.isBlank()) {
                throw new IllegalArgumentException(
                        "Zone name cannot be null or blank."
                );
            }

            if (values == null) {
                throw new IllegalArgumentException(
                        "Forecast values cannot be null for " + zone
                );
            }

            if (expectedHours == -1) {
                expectedHours = values.length;
            } else if (values.length != expectedHours) {
                throw new IllegalArgumentException(
                        "All zones must have the same forecast length."
                );
            }

            for (double value : values) {

                if (!Double.isFinite(value) || value < 0) {
                    throw new IllegalArgumentException(
                            "Invalid carbon intensity in zone " + zone
                    );
                }
            }
        }

        if (expectedHours < 8) {
            throw new IllegalArgumentException(
                    "At least 8 forecast hours are required."
            );
        }
    }

    private static Map<String, double[]> copyTrace(
            Map<String, double[]> source) {

        Map<String, double[]> copy = new LinkedHashMap<>();

        for (Map.Entry<String, double[]> entry : source.entrySet()) {

            copy.put(
                    entry.getKey(),
                    entry.getValue().clone()
            );
        }

        return copy;
    }
}
