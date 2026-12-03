package grafo;

/**
 * Finds the nearest Sede(s) to a city, using Dijkstra.
 *
 * Because the graph is undirected, the time from a city to a Sede is the same
 * as from the Sede to the city, so we only need to run Dijkstra once, from the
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

    /**
     * Enforces the rule "an order is placed at the nearest Sede".
     * Throws if the Sede at sedeLocation is not among the nearest Sedes to the destination.
     * If the destination is unknown or is itself a Sede, it does nothing: the order system
     * already rejects those and records the reason.
     */
    public static void requireNearest(Graph graph, String sedeLocation, String destination) {
        int city = graph.getIndex(destination == null ? "" : destination.trim());
        if (city == -1 || DeliveryPlanner.isSede(graph, city)) {
            return;
        }
        int sede = graph.getIndex(sedeLocation == null ? "" : sedeLocation.trim());
        int[] nearest = nearestSedes(graph, city);
        StringBuilder names = new StringBuilder();
        for (int i = 0; i < nearest.length; i++) {
            if (nearest[i] == sede) {
                return;
            }
            if (i > 0) {
                names.append(" or ");
            }
            names.append(graph.getName(nearest[i]));
        }
        throw new IllegalArgumentException("Orders to " + graph.getName(city)
                + " must be placed at the nearest Sede: " + names + ".");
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