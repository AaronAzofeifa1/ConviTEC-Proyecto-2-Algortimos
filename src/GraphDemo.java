public class GraphDemo {
    public static void main(String[] args) {
        int[][] matrix = {
                {0, 65, 0,  0,  0,  0,  0,  0,  0,  0,  0,  0,  0},
                {65, 0, 0,  0,  0,  0,  0,  0,  0,  0,  0,  0,  0},
                {0,  0, 0,  45, 80, 0,  0,  0,  0,  0,  0,  0,  0},
                {0,  0, 45, 0,  55, 0,  0,  0,  0,  0,  0,  0,  0},
                {0,  0, 80, 55, 0,  35, 20, 0,  0,  0,  0,  0,  0},
                {0,  0, 0,  0,  35, 0,  20, 45, 0,  0,  70, 0,  0},
                {0,  0, 0,  0,  20, 20, 0,  0,  0,  0,  0,  0,  0},
                {0,  0, 0,  0,  0,  45, 0,  0,  15, 0,  0,  0,  0},
                {0,  0, 0,  0,  0,  0,  0,  15, 0,  45, 0,  0,  0},
                {0,  0, 0,  0,  0,  0,  0,  0,  45, 0,  80, 0,  75},
                {0,  0, 0,  0,  0,  70, 0,  0,  0,  80, 0,  55, 0},
                {0,  0, 0,  0,  0,  0,  0,  0,  0,  0,  55, 0,  65},
                {0,  0, 0,  0,  0,  0,  0,  0,  0,  75, 0,  65, 0}
        };

        Graph g = new Graph(matrix);

        System.out.println("Vertices: " + g.getNumVertices());   // 13
        System.out.println("Weight 4-6: " + g.getWeight(4, 6));  // 20
        System.out.println("Weight 6-4: " + g.getWeight(6, 4));  // 20
        System.out.println("Edge 0-2? " + g.hasEdge(0, 2));      // false
        System.out.print("Neighbors of 5:");                    // 4 6 7 10
        int[] neighbors = g.getNeighbors(5);
        for (int i = 0; i < neighbors.length; i++) {
            System.out.print(" " + neighbors[i]);
        }
        System.out.println();

        g.addEdge(0, 2, 30);
        System.out.println("After addEdge(0, 2, 30): " + g.getWeight(2, 0)); // 30
        g.removeEdge(0, 2);
        System.out.println("After removeEdge(0, 2): " + g.hasEdge(0, 2));    // false

        System.out.println();
        System.out.println(g);
    }
}