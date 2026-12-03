package grafo;

/**
 * A delivery order. For routing we only care about where it's going,
 * so that's all it stores for now. Other details (customer, items, etc.)
 * can be added as more fields later without changing the routing code.
 */
public class DeliveryOrder {

    private final int destination; // vertex number of the destination city

    public DeliveryOrder(int destination) {
        this.destination = destination;
    }

    public int getDestination() {
        return destination;
    }
}