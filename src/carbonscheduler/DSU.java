
package carbonscheduler;

import java.util.HashMap;
import java.util.Map;

/**
 * Disjoint Set Union (Union-Find).
 *
 * Features:
 * - Path compression
 * - Union by rank
 * - Automatic set creation through find()
 * - Strict lookup through findExisting()
 */
public class DSU {

    private final Map<String, String> parent =
            new HashMap<>();

    private final Map<String, Integer> rank =
            new HashMap<>();

    private int groups = 0;

    // ---------------------------------------------------------
    // VALIDATION
    // ---------------------------------------------------------

    private void validate(String name) {

        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException(
                    "Node name cannot be null or blank."
            );
        }
    }

    // ---------------------------------------------------------
    // CREATE SET
    // ---------------------------------------------------------

    /**
     * Creates a new independent set.
     *
     * If the node already exists, nothing changes.
     */
    public void makeSet(String name) {

        validate(name);

        if (parent.containsKey(name)) {
            return;
        }

        parent.put(name, name);
        rank.put(name, 0);

        groups++;
    }

    // ---------------------------------------------------------
    // FIND WITH AUTOMATIC CREATION
    // ---------------------------------------------------------

    /**
     * Finds the representative of a node.
     *
     * Creates the node automatically if it does not exist.
     */
    public String find(String name) {

        validate(name);

        makeSet(name);

        String currentParent = parent.get(name);

        if (!currentParent.equals(name)) {

            currentParent = findRoot(currentParent);

            parent.put(name, currentParent);
        }

        return currentParent;
    }

    // ---------------------------------------------------------
    // STRICT FIND
    // ---------------------------------------------------------

    /**
     * Finds an existing node without creating a new one.
     *
     * Useful for detecting invalid node names.
     */
    public String findExisting(String name) {

        validate(name);

        if (!parent.containsKey(name)) {

            throw new IllegalArgumentException(
                    "Unknown DSU node: " + name
            );
        }

        String root = findRoot(name);

        parent.put(name, root);

        return root;
    }

    /**
     * Internal iterative root search with path compression.
     */
    private String findRoot(String name) {

        String root = name;

        // First pass: find the root.
        while (!parent.get(root).equals(root)) {
            root = parent.get(root);
        }

        // Second pass: compress the path.
        String current = name;

        while (!current.equals(root)) {

            String next = parent.get(current);

            parent.put(current, root);

            current = next;
        }

        return root;
    }

    // ---------------------------------------------------------
    // UNION
    // ---------------------------------------------------------

    /**
     * Merges the sets containing a and b.
     */
    public void union(
            String a,
            String b) {

        String rootA = find(a);
        String rootB = find(b);

        if (rootA.equals(rootB)) {
            return;
        }

        int rankA = rank.get(rootA);
        int rankB = rank.get(rootB);

        // Attach the smaller-rank tree under the larger one.
        if (rankA < rankB) {

            String temp = rootA;
            rootA = rootB;
            rootB = temp;

        } else if (rankA == rankB) {

            rank.put(rootA, rankA + 1);
        }

        parent.put(rootB, rootA);

        groups--;
    }

    // ---------------------------------------------------------
    // GROUP COUNT
    // ---------------------------------------------------------

    /**
     * Returns the number of disjoint sets.
     */
    public int groupCount() {
        return groups;
    }

    // ---------------------------------------------------------
    // NODE COUNT
    // ---------------------------------------------------------

    /**
     * Returns the total number of registered nodes.
     */
    public int size() {
        return parent.size();
    }

    // ---------------------------------------------------------
    // NODE EXISTENCE
    // ---------------------------------------------------------

    /**
     * Checks whether a node has already been registered.
     */
    public boolean contains(String name) {

        validate(name);

        return parent.containsKey(name);
    }
}
