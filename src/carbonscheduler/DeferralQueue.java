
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
 *
 * Jobs are released when:
 * - Their best carbon-aware start is the current time.
 * - Their latest permitted start time has been reached.
 */
public class DeferralQueue {

    // ---------------------------------------------------------
    // RELEASE RESULT
    // ---------------------------------------------------------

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

    // ---------------------------------------------------------
    // QUEUE STORAGE
    // ---------------------------------------------------------

    private static final Comparator<Job> JOB_ORDER =
            Comparator.comparingInt(Job::latestStart)
                    .thenComparingInt(Job::id);

    private final PriorityQueue<Job> byLatestStart =
            new PriorityQueue<>(JOB_ORDER);

    private final Set<Integer> jobIds =
            new HashSet<>();

    // ---------------------------------------------------------
    // ADD JOB
    // ---------------------------------------------------------

    /**
     * Adds a deferred job.
     *
     * Duplicate job IDs are not allowed.
     */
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

    // ---------------------------------------------------------
    // QUEUE SIZE
    // ---------------------------------------------------------

    public int size() {
        return byLatestStart.size();
    }

    // ---------------------------------------------------------
    // RELEASE READY JOBS
    // ---------------------------------------------------------

    /**
     * Releases jobs whose best carbon-aware start is now.
     *
     * At or after the latest permitted start, a job is
     * forced to start if a valid candidate exists.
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

        if (nodes.isEmpty() || byLatestStart.isEmpty()) {
            return released;
        }

        // Create a snapshot so the original queue is not
        // modified while jobs are being evaluated.
        List<Job> ordered = new ArrayList<>(
                byLatestStart
        );

        // Preserve latest-start and job-ID ordering.
        ordered.sort(JOB_ORDER);

        Set<Integer> releasedIds = new HashSet<>();

        // -----------------------------------------------------
        // EVALUATE JOBS
        // -----------------------------------------------------

        for (Job job : ordered) {

            // Job has not arrived yet.
            if (now < job.arrive()) {
                continue;
            }

            // Check whether the permitted start deadline
            // has been reached or passed.
            boolean forced = now >= job.latestStart();

            // When the deadline is reached, only the current
            // time is considered as a possible start.
            int latest = forced
                    ? now
                    : job.latestStart();

            Candidate best = planner.plan(
                    job,
                    nodes,
                    now,
                    latest
            );

            // No valid forecast candidate is available.
            // Keep the job in the queue.
            if (best == null) {
                continue;
            }

            // Release immediately if the best start is now,
            // or force the job when its deadline is reached.
            if (forced || best.start() == now) {

                released.add(new Release(
                        job,
                        best.node(),
                        best.start(),
                        forced
                ));

                releasedIds.add(job.id());
            }
        }

        // -----------------------------------------------------
        // REMOVE RELEASED JOBS
        // -----------------------------------------------------

        if (!releasedIds.isEmpty()) {

            byLatestStart.removeIf(
                    job -> releasedIds.contains(job.id())
            );

            jobIds.removeAll(releasedIds);
        }

        return released;
    }
}
