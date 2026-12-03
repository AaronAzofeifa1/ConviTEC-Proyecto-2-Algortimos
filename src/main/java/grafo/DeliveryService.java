package grafo;

import com.convitec.order.Order;

/**
 * The bridge between the order system and the delivery planner.
 *
 * Give it the Sede's location (Branch.getLocation()) and its pending orders
 * (OrderService.getPendingOrders()) and it returns the delivery journey.
 *
 * Marking orders as delivered is left to the caller, so it can happen when
 * each stop is really completed: for every stop, call
 * orderService.markDelivered(id) for each id in route.getOrderIdsAtStop(stop).
 */
public class DeliveryService {

    private final Graph graph;

    public DeliveryService(Graph graph) {
        if (graph == null) {
            throw new IllegalArgumentException("The graph must not be null.");
        }
        this.graph = graph;
    }

    public DeliveryRoute planDeliveries(String sedeLocation, Order[] pendingOrders) {
        int sede = graph.getIndex(sedeLocation == null ? "" : sedeLocation.trim());
        if (sede == -1) {
            throw new IllegalArgumentException("Unknown Sede location: " + sedeLocation);
        }

        DeliveryOrder[] converted = new DeliveryOrder[pendingOrders.length];
        for (int i = 0; i < pendingOrders.length; i++) {
            Order order = pendingOrders[i];
            int destination = graph.getIndex(order.getDestination());
            if (destination == -1) {
                throw new IllegalArgumentException("Order " + order.getId()
                        + " has a destination that isn't in the graph: " + order.getDestination());
            }
            converted[i] = new DeliveryOrder(order.getId(), destination);
        }
        return DeliveryPlanner.plan(graph, sede, converted);
    }
}