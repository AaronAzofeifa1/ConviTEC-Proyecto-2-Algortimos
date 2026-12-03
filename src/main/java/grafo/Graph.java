package grafo;

/**
 * A weighted, undirected graph stored as an adjacency matrix.
 * Vertices are numbered 0 to n-1, and each vertex has a name.
 *
 * matrix[u][v]   = weight (minutes) of the edge between u and v, or NO_EDGE if none.
 * routeIds[u][v] = route ID (like "R05") of that edge, or null if none.
 */
public class Graph {

    // The value that means "no edge here". Weights must never be 0.
    public static final int NO_EDGE = 0;

    private final String[] names;
    private final int[][] matrix;
    private final String[][] routeIds;

    /**
     * Creates a graph with the given vertex names and no edges yet.
     * The position of a name in the array is that vertex's number.
     */
    public Graph(String[] vertexNames) {
        int n = vertexNames.length;
        names = new String[n];
        for (int i = 0; i < n; i++) {
            if (vertexNames[i] == null) {
                throw new IllegalArgumentException("Vertex name " + i + " is null.");
            }
            for (int j = 0; j < i; j++) {
                if (vertexNames[j].equalsIgnoreCase(vertexNames[i])) {
                    throw new IllegalArgumentException("Duplicate vertex name: " + vertexNames[i]);
                }
            }
            names[i] = vertexNames[i];
        }
        matrix = new int[n][n];
        routeIds = new String[n][n];
    }

    /** Returns how many vertices the graph has. */
    public int getNumVertices() {
        return matrix.length;
    }

    /** Returns the name of vertex v. */
    public String getName(int v) {
        checkVertex(v);
        return names[v];
    }

    /** Returns the number of the vertex with this name (ignoring upper/lower case), or -1 if there isn't one. */
    public int getIndex(String name) {
        for (int i = 0; i < names.length; i++) {
            if (names[i].equalsIgnoreCase(name)) {
                return i;
            }
        }
        return -1;
    }

    /** Adds (or updates) an edge between u and v. Sets both directions. */
    public void addEdge(int u, int v, int weight, String routeId) {
        checkVertex(u);
        checkVertex(v);
        if (u == v) {
            throw new IllegalArgumentException("An edge can't connect a vertex to itself (" + names[u] + ").");
        }
        if (weight <= 0) {
            throw new IllegalArgumentException("Weight must be greater than 0 (route " + routeId + ").");
        }
        matrix[u][v] = weight;
        matrix[v][u] = weight;
        routeIds[u][v] = routeId;
        routeIds[v][u] = routeId;
    }

    /** Same as above, but using vertex names instead of numbers. */
    public void addEdge(String from, String to, int weight, String routeId) {
        int u = getIndex(from);
        int v = getIndex(to);
        if (u == -1) {
            throw new IllegalArgumentException("Unknown place: " + from);
        }
        if (v == -1) {
            throw new IllegalArgumentException("Unknown place: " + to);
        }
        addEdge(u, v, weight, routeId);
    }

    /** Removes the edge between u and v (both directions). */
    public void removeEdge(int u, int v) {
        checkVertex(u);
        checkVertex(v);
        matrix[u][v] = NO_EDGE;
        matrix[v][u] = NO_EDGE;
        routeIds[u][v] = null;
        routeIds[v][u] = null;
    }

    /** Returns true if there is an edge between u and v. */
    public boolean hasEdge(int u, int v) {
        checkVertex(u);
        checkVertex(v);
        return matrix[u][v] != NO_EDGE;
    }

    /** Returns the weight of the edge between u and v, or NO_EDGE if none. */
    public int getWeight(int u, int v) {
        checkVertex(u);
        checkVertex(v);
        return matrix[u][v];
    }

    /** Returns the route ID of the edge between u and v, or null if none. */
    public String getRouteId(int u, int v) {
        checkVertex(u);
        checkVertex(v);
        return routeIds[u][v];
    }

    /** Returns an array of all vertices directly connected to u. */
    public int[] getNeighbors(int u) {
        checkVertex(u);

        // First pass: count how many neighbors u has.
        int count = 0;
        for (int v = 0; v < matrix.length; v++) {
            if (matrix[u][v] != NO_EDGE) {
                count++;
            }
        }

        // Second pass: create an array of that size and fill it.
        int[] neighbors = new int[count];
        int index = 0;
        for (int v = 0; v < matrix.length; v++) {
            if (matrix[u][v] != NO_EDGE) {
                neighbors[index] = v;
                index++;
            }
        }
        return neighbors;
    }

    /** Lists the vertices, then prints the matrix, one row per line. */
    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < names.length; i++) {
            sb.append(i).append(": ").append(names[i]).append("\n");
        }
        sb.append("\n");
        for (int[] row : matrix) {
            for (int value : row) {
                sb.append(String.format("%4d", value));
            }
            sb.append("\n");
        }
        return sb.toString();
    }

    // Throws an error if v isn't a valid vertex number.
    private void checkVertex(int v) {
        if (v < 0 || v >= matrix.length) {
            throw new IllegalArgumentException("Vertex " + v + " is out of range (0 to " + (matrix.length - 1) + ").");
        }
    }
}