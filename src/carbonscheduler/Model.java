
package carbonscheduler;

import java.util.Objects;

public class Model {

    public record SimNode(String name, String zone, double powerFactor) {

        public SimNode {
            if (name == null || name.isBlank()) {
                throw new IllegalArgumentException(
                        "Node name cannot be null or blank."
                );
            }

            if (zone == null || zone.isBlank()) {
                throw new IllegalArgumentException(
                        "Node zone cannot be null or blank."
                );
            }

            if (!Double.isFinite(powerFactor) || powerFactor <= 0) {
                throw new IllegalArgumentException(
                        "Node power factor must be finite and greater than zero."
                );
            }
        }
    }

    public record Job(int id, double kw, int runHours,
                      int arrive, int flexHours) {

        public Job {
            if (id < 0) {
                throw new IllegalArgumentException(
                        "Job ID cannot be negative."
                );
            }

            if (!Double.isFinite(kw) || kw <= 0) {
                throw new IllegalArgumentException(
                        "Job power must be finite and greater than zero."
                );
            }

            if (runHours <= 0) {
                throw new IllegalArgumentException(
                        "Job run hours must be greater than zero."
                );
            }

            if (arrive < 0 || flexHours < 0) {
                throw new IllegalArgumentException(
                        "Arrival and flexibility hours cannot be negative."
                );
            }

            try {
                Math.addExact(arrive, flexHours);
            } catch (ArithmeticException ex) {
                throw new IllegalArgumentException(
                        "Job latest start time exceeds the supported range."
                );
            }
        }

        public int latestStart() {
            return Math.addExact(arrive, flexHours);
        }
    }

    public record Candidate(String node, int start,
                            double emissions)
            implements Comparable<Candidate> {

        public Candidate {
            if (node == null || node.isBlank()) {
                throw new IllegalArgumentException(
                        "Candidate node cannot be null or blank."
                );
            }

            if (start < 0) {
                throw new IllegalArgumentException(
                        "Candidate start time cannot be negative."
                );
            }

            if (!Double.isFinite(emissions) || emissions < 0) {
                throw new IllegalArgumentException(
                        "Candidate emissions must be finite and non-negative."
                );
            }
        }

        @Override
        public int compareTo(Candidate other) {

            Objects.requireNonNull(
                    other,
                    "Candidate to compare cannot be null."
            );

            int result = Double.compare(
                    emissions,
                    other.emissions
            );

            if (result != 0) {
                return result;
            }

            result = Integer.compare(start, other.start);

            if (result != 0) {
                return result;
            }

            return node.compareTo(other.node);
        }
    }
}
