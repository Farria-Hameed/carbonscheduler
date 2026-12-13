
package carbonscheduler;

import carbonscheduler.Model.*;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.PriorityQueue;
import java.util.Set;

/**
 * Holds deferred jobs ordered by their latest permitted start time.
 */
public class DeferralQueue {

    public record Release(
            Job job,
            String node,
            int start,
            boolean forced) {

        public Release {
            if (job == null) {
                throw new IllegalArgumentException(
                        "Release job cannot be null."
                );
            }

            if (node == null || node.isBlank()) {
                throw new IllegalArgumentException(
                        "Release node cannot be null or blank."
                );
            }

            if (start < 0) {
                throw new IllegalArgumentException(
                        "Release start cannot be negative."
                );
            }
        }
    }

    private final PriorityQueue<Job> byLatestStart =
            new PriorityQueue<>(
                    Comparator.comparingInt(Job::latestStart)
                            .thenComparingInt(Job::id)
            );

    private final Set<Integer> jobIds = new HashSet<>();

    public void push(Job job) {

        if (job == null) {
            throw new IllegalArgumentException(
                    "Job cannot be null."
            );
        }

        if (!jobIds.add(job.id())) {
            throw new IllegalArgumentException(
                    "Duplicate job ID: " + job.id()
            );
        }

        byLatestStart.add(job);
    }

    public int size() {
        return byLatestStart.size();
    }

    /**
     * Releases jobs whose best carbon-aware start is now.
     *
     * At the latest permitted start, a job is forced to start
     * if a valid carbon-aware candidate exists.
     *
     * Jobs without valid forecast data remain queued.
     */
    public List<Release> releaseReady(
            int now,
            Planner planner,
            List<SimNode> nodes) {

        if (now < 0) {
            throw new IllegalArgumentException(
                    "Current time cannot be negative."
            );
        }

        if (planner == null || nodes == null) {
            throw new IllegalArgumentException(
                    "Planner and node list cannot be null."
            );
        }

        List<Release> released = new ArrayList<>();

        if (nodes.isEmpty()) {
            return released;
        }

        PriorityQueue<Job> ordered =
                new PriorityQueue<>(byLatestStart);

        while (!ordered.isEmpty()) {

            Job job = ordered.poll();

            if (now < job.arrive()) {
                continue;
            }

            boolean forced = now >= job.latestStart();

            int latest = forced
                    ? now
                    : job.latestStart();

            Candidate best = planner.plan(
                    job, nodes, now, latest
            );

            if (best == null) {
                continue;
            }

            if (forced || best.start() == now) {

                released.add(new Release(
                        job,
                        best.node(),
                        now,
                        forced
                ));

                byLatestStart.remove(job);
                jobIds.remove(job.id());
            }
        }

        return released;
    }
}
