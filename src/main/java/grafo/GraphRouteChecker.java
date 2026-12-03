package grafo;

import com.convitec.order.RouteChecker;

/**
 * Plugs the route graph into the order system.
 * OrderService asks routeExists(...) before accepting an order; we answer with Dijkstra.
 *
 * The answer is false when:
 *  - the origin or the destination isn't a city in the graph,
 *  - the destination is a Sede (Sedes can't receive deliveries),
 *  - there is no road connection between the two (like Cañas from the other Sedes).
 */
public class GraphRouteChecker implements RouteChecker {

    private final Graph graph;

    public GraphRouteChecker(Graph graph) {
        if (graph == null) {
            throw new IllegalArgumentException("The graph must not be null.");
        }
        this.graph = graph;
    }

    @Override
    public boolean routeExists(String originLocation, String destination) {
        if (originLocation == null || destination == null) {
            return false;
        }
        int origin = graph.getIndex(originLocation.trim());
        int dest = graph.getIndex(destination.trim());
        if (origin == -1 || dest == -1) {
            return false;
        }
        if (DeliveryPlanner.isSede(graph, dest)) {
            return false;
        }
        return new Dijkstra(graph, origin).isReachable(dest);
    }
}