package convitec.grafo;

/**
 * Finds the nearest Sede(s) to a city, using convitec.grafo.Dijkstra.
 *
 * Because the graph is undirected, the time from a city to a Sede is the same
 * as from the Sede to the city, so we only need to run convitec.grafo.Dijkstra once, from the
 * customer's city. Usually there is one nearest Sede, but if two or more are
 * equally close (like Heredia), all of them are returned so the caller can
 * let the customer choose.
 */
public class SedeFinder {

    /** Returns the vertex numbers of all Sedes tied for the shortest time to this city. */
    public static int[] nearestSedes(Graph graph, int city) {
        checkCity(graph, city);
        Dijkstra d = new Dijkstra(graph, city);
        int best = shortestTimeToSede(graph, d);

        // First pass: count the Sedes that are tied for the shortest time.
        int count = 0;
        for (int v = 0; v < graph.getNumVertices(); v++) {
            if (DeliveryPlanner.isSede(graph, v) && d.getDistance(v) == best) {
                count++;
            }
        }

        // Second pass: fill an array of exactly that size.
        int[] result = new int[count];
        int index = 0;
        for (int v = 0; v < graph.getNumVertices(); v++) {
            if (DeliveryPlanner.isSede(graph, v) && d.getDistance(v) == best) {
                result[index] = v;
                index++;
            }
        }
        return result;
    }

    /** Returns the shortest time in minutes from this city to its nearest Sede. */
    public static int nearestSedeMinutes(Graph graph, int city) {
        checkCity(graph, city);
        return shortestTimeToSede(graph, new Dijkstra(graph, city));
    }

    // Smallest distance to any reachable Sede. Throws if no Sede can be reached.
    private static int shortestTimeToSede(Graph graph, Dijkstra d) {
        int best = Dijkstra.INFINITY;
        for (int v = 0; v < graph.getNumVertices(); v++) {
            if (DeliveryPlanner.isSede(graph, v) && d.getDistance(v) < best) {
                best = d.getDistance(v);
            }
        }
        if (best == Dijkstra.INFINITY) {
            throw new IllegalArgumentException("No Sede can be reached from "
                    + graph.getName(d.getSource()) + ".");
        }
        return best;
    }

    // Sede cities can't place orders to be delivered to themselves.
    private static void checkCity(Graph graph, int city) {
        if (DeliveryPlanner.isSede(graph, city)) {
            throw new IllegalArgumentException(graph.getName(city)
                    + " is a Sede and can't receive deliveries.");
        }
    }
}