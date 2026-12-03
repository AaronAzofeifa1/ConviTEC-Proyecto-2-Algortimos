package grafo;

/**
 * A delivery order as the delivery planner sees it: which order it is
 * (its id in the order system) and where it goes. Everything else about the
 * order stays in the order system.
 */
public class DeliveryOrder {

    private final String id;       // id of the order in the order system, e.g. "ALA-3"
    private final int destination; // vertex number of the destination city

    public DeliveryOrder(String id, int destination) {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("A delivery order needs an id.");
        }
        this.id = id;
        this.destination = destination;
    }

    public String getId() {
        return id;
    }

    public int getDestination() {
        return destination;
    }
}