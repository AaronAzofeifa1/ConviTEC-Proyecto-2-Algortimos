package convitec.grafo;

import java.io.IOException;

public class GraphDemo {
    public static void main(String[] args) throws IOException {
        // Path to the JSON file. A relative path starts from the folder the program runs in.
        String path = args.length > 0 ? args[0] : "rutas.json";
        Graph g = GraphLoader.fromJson(path);

        System.out.println("Vertices: " + g.getNumVertices());   // 13
        System.out.println(g);

        int cartago = g.getIndex("Cartago");
        int paraiso = g.getIndex("Paraíso");
        System.out.println("Cartago index: " + cartago);                              // 7
        System.out.println("Cartago-Paraíso: " + g.getWeight(cartago, paraiso)
                + " min, " + g.getRouteId(cartago, paraiso));                         // 15 min, R09
        System.out.println("Paraíso-Cartago: " + g.getWeight(paraiso, cartago));      // 15

        int alajuela = g.getIndex("Alajuela (Sede)");
        System.out.println("Neighbors of " + g.getName(alajuela) + ":");
        int[] neighbors = g.getNeighbors(alajuela);
        for (int i = 0; i < neighbors.length; i++) {
            int v = neighbors[i];
            System.out.println("  " + g.getName(v) + " (" + g.getRouteId(alajuela, v)
                    + ", " + g.getWeight(alajuela, v) + " min)");
        }
    }
}