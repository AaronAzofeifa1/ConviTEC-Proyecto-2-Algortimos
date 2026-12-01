/**
 * A weighted, undirected graph stored as an adjacency matrix.
 * Vertices are numbered 0 to n-1.
 * matrix[u][v] holds the weight of the edge between u and v,
 * or NO_EDGE (0) if there is no edge.
 */
public class Graph {

    public static final int NO_EDGE = 0; // The value that means "no edge here". Weights must never be 0.

    private final int[][] matrix;

    /**
     * Builds a graph from an adjacency matrix.
     * Checks that the matrix is square and symmetric (required for undirected).
     */
    public Graph(int[][] input) {
        int n = input.length;

        for (int i = 0; i < n; i++) {
            if (input[i].length != n) {
                throw new IllegalArgumentException("Matrix must be square (row " + i + " has the wrong length).");
            }
        }
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                if (input[i][j] != input[j][i]) {
                    throw new IllegalArgumentException("Matrix is not symmetric at (" + i + ", " + j + ").");
                }
            }
        }

        // Copy the matrix so outside code can't change our graph by accident.
        matrix = new int[n][n];
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                matrix[i][j] = input[i][j];
            }
        }
    }

    /** Returns how many vertices the graph has. */
    public int getNumVertices() {
        return matrix.length;
    }

    /** Adds (or updates) an edge between u and v. Sets both directions. */
    public void addEdge(int u, int v, int weight) {
        checkVertex(u);
        checkVertex(v);
        if (weight == NO_EDGE) {
            throw new IllegalArgumentException("Weight can't be " + NO_EDGE + " (that means 'no edge').");
        }
        matrix[u][v] = weight;
        matrix[v][u] = weight;
    }

    /** Removes the edge between u and v (both directions). */
    public void removeEdge(int u, int v) {
        checkVertex(u);
        checkVertex(v);
        matrix[u][v] = NO_EDGE;
        matrix[v][u] = NO_EDGE;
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

    /** Prints the matrix, one row per line. */
    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder();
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