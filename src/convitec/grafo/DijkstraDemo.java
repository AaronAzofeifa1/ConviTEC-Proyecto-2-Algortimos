package convitec.grafo;

import java.io.IOException;

public class DijkstraDemo {
    public static void main(String[] args) throws IOException {
        Graph g = GraphLoader.fromJson("rutas.json");

        int start = g.getIndex("Cartago");
        Dijkstra d = new Dijkstra(g, start);

        // Quickest route from "input node" to every other place.
        for (int v = 0; v < g.getNumVertices(); v++) {
            System.out.println(d.describePath(v));
        }
    }
}