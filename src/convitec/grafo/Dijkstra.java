package convitec.grafo;

public class Dijkstra {

    // Distance used for vertices we can't reach.
    public static final int INFINITY = Integer.MAX_VALUE;

    private final Graph graph;
    private final int source;
    private final int[] dist;   // dist[v] = quickest known time from source to v
    private final int[] prev;   // prev[v] = the vertex just before v on that route (-1 if none)

    public Dijkstra(Graph graph, int source) {
        this.graph = graph;
        this.source = source;
        graph.getName(source); // throws a clear error if source isn't a valid vertex

        int n = graph.getNumVertices();
        dist = new int[n];
        prev = new int[n];
        boolean[] visited = new boolean[n];

        // Start: everything is unreachable, except the source itself.
        for (int i = 0; i < n; i++) {
            dist[i] = INFINITY;
            prev[i] = -1;
        }
        dist[source] = 0;

        for (int round = 0; round < n; round++) {
            // Step 1: pick the unvisited vertex with the smallest distance so far.
            int u = -1;
            for (int v = 0; v < n; v++) {
                if (!visited[v] && dist[v] != INFINITY && (u == -1 || dist[v] < dist[u])) {
                    u = v;
                }
            }
            if (u == -1) {
                break; // everything left is unreachable
            }
            visited[u] = true;

            // Step 2: see if going through u gives a quicker route to any neighbor.
            int[] neighbors = graph.getNeighbors(u);
            for (int i = 0; i < neighbors.length; i++) {
                int v = neighbors[i];
                if (visited[v]) {
                    continue;
                }
                int candidate = dist[u] + graph.getWeight(u, v);
                if (candidate < dist[v]) {
                    dist[v] = candidate;
                    prev[v] = u;
                }
            }
        }
    }

    /** Returns the source vertex this was run from. */
    public int getSource() {
        return source;
    }

    /** Returns true if there is any route from the source to v. */
    public boolean isReachable(int v) {
        graph.getName(v); // range check
        return dist[v] != INFINITY;
    }

    /** Returns the quickest time in minutes from the source to v, or INFINITY if unreachable. */
    public int getDistance(int v) {
        graph.getName(v); // range check
        return dist[v];
    }

    /** Returns the vertices on the quickest route from the source to v (including both), or null if unreachable. */
    public int[] getPath(int v) {
        if (!isReachable(v)) {
            return null;
        }

        // Count how many vertices are on the path by walking backwards.
        int length = 1;
        for (int x = v; x != source; x = prev[x]) {
            length++;
        }

        // Fill the array from the end back to the start.
        int[] path = new int[length];
        int x = v;
        for (int i = length - 1; i >= 0; i--) {
            path[i] = x;
            x = prev[x];
        }
        return path;
    }

    /** Returns a readable description of the quickest route to v, with route IDs. */
    public String describePath(int v) {
        int[] path = getPath(v);
        if (path == null) {
            return "No route from " + graph.getName(source) + " to " + graph.getName(v);
        }

        StringBuilder sb = new StringBuilder(graph.getName(path[0]));
        for (int i = 1; i < path.length; i++) {
            sb.append(" --").append(graph.getRouteId(path[i - 1], path[i])).append("--> ");
            sb.append(graph.getName(path[i]));
        }
        sb.append(" (").append(dist[v]).append(" min)");
        return sb.toString();
    }
}