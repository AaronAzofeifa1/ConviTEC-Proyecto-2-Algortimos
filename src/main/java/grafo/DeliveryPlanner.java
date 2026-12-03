package grafo;

/**
 * Plans the delivery journey for one Sede.
 *
 * Rule: start at the Sede and always go to the quickest pending destination
 * (found with Dijkstra from wherever we are now). All orders for that city are
 * delivered in the same visit. Repeat until nothing is left. We don't return
 * to the Sede at the end.
 */
public class DeliveryPlanner {

    /** A Sede is a city whose name is marked "(Sede)" in the data. */
    public static boolean isSede(Graph graph, int vertex) {
        return graph.getName(vertex).contains("(Sede)");
    }

    public static DeliveryRoute plan(Graph graph, int sede, DeliveryOrder[] orders) {
        if (!isSede(graph, sede)) {
            throw new IllegalArgumentException(graph.getName(sede) + " is not a Sede.");
        }

        // Check every order before planning anything.
        Dijkstra fromSede = new Dijkstra(graph, sede);
        for (int i = 0; i < orders.length; i++) {
            if (orders[i] == null) {
                throw new IllegalArgumentException("Order " + i + " is null.");
            }
            int dest = orders[i].getDestination();
            if (isSede(graph, dest)) {
                throw new IllegalArgumentException("Order " + orders[i].getId() + ": " + graph.getName(dest)
                        + " is a Sede and can't receive deliveries.");
            }
            if (!fromSede.isReachable(dest)) {
                throw new IllegalArgumentException("Order " + orders[i].getId() + ": " + graph.getName(dest)
                        + " can't be reached from " + graph.getName(sede) + ".");
            }
        }

        // There can't be more stops than orders, so these arrays are big enough.
        int[] stops = new int[orders.length];
        String[] stopNames = new String[orders.length];
        int[] legMinutes = new int[orders.length];
        String[][] orderIds = new String[orders.length][];
        String[] legDescriptions = new String[orders.length];
        int stopCount = 0;

        boolean[] delivered = new boolean[orders.length];
        int remaining = orders.length;
        int current = sede;

        while (remaining > 0) {
            // Where is everything from our current location?
            Dijkstra d = new Dijkstra(graph, current);

            // Find the pending order with the quickest destination.
            // (If two are equally quick, the one earlier in the list wins.)
            int best = -1;
            for (int i = 0; i < orders.length; i++) {
                if (delivered[i]) {
                    continue;
                }
                if (best == -1 || d.getDistance(orders[i].getDestination())
                        < d.getDistance(orders[best].getDestination())) {
                    best = i;
                }
            }
            int target = orders[best].getDestination();

            // Count the pending orders for that city, then deliver them all in the same visit.
            int count = 0;
            for (int i = 0; i < orders.length; i++) {
                if (!delivered[i] && orders[i].getDestination() == target) {
                    count++;
                }
            }
            String[] ids = new String[count];
            int k = 0;
            for (int i = 0; i < orders.length; i++) {
                if (!delivered[i] && orders[i].getDestination() == target) {
                    delivered[i] = true;
                    ids[k] = orders[i].getId();
                    k++;
                }
            }
            remaining -= count;

            // Record the stop.
            stops[stopCount] = target;
            stopNames[stopCount] = graph.getName(target);
            legMinutes[stopCount] = d.getDistance(target);
            orderIds[stopCount] = ids;
            legDescriptions[stopCount] = d.describePath(target);
            stopCount++;

            current = target; // next round starts from here
        }

        return new DeliveryRoute(graph.getName(sede), stopCount, stops, stopNames,
                legMinutes, orderIds, legDescriptions);
    }
}