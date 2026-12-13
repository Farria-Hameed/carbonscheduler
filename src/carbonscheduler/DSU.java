
package carbonscheduler;

import java.util.HashMap;
import java.util.Map;

/**
 * Disjoint Set Union (Union-Find).
 * Uses path compression and union by rank.
 */
public class DSU {

    private final Map<String, String> parent = new HashMap<>();
    private final Map<String, Integer> rank = new HashMap<>();

    private int groups = 0;

    private void validate(String name) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException(
                    "Node name cannot be null or blank."
            );
        }
    }

    public void makeSet(String name) {
        validate(name);

        if (!parent.containsKey(name)) {
            parent.put(name, name);
            rank.put(name, 0);
            groups++;
        }
    }

    public String find(String name) {
        makeSet(name);

        String currentParent = parent.get(name);

        if (!currentParent.equals(name)) {
            currentParent = find(currentParent);
            parent.put(name, currentParent);
        }

        return currentParent;
    }

    public void union(String a, String b) {
        String rootA = find(a);
        String rootB = find(b);

        if (rootA.equals(rootB)) {
            return;
        }

        int rankA = rank.get(rootA);
        int rankB = rank.get(rootB);

        if (rankA < rankB) {
            String temp = rootA;
            rootA = rootB;
            rootB = temp;
        }

        parent.put(rootB, rootA);

        if (rankA == rankB) {
            rank.put(rootA, rankA + 1);
        }

        groups--;
    }

    public int groupCount() {
        return groups;
    }
}
