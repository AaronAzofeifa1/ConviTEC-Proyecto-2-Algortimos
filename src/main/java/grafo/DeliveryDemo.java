package grafo;

import java.io.IOException;

public class DeliveryDemo {
    public static void main(String[] args) throws IOException {
        Graph g = GraphLoader.fromJson("rutas.json");

        // The list of orders for one Sede. Only the destination matters.
        DeliveryOrder[] orders = {
                new DeliveryOrder(g.getIndex("Puntarenas")),
                new DeliveryOrder(g.getIndex("Orotina")),
                new DeliveryOrder(g.getIndex("Heredia")),
                new DeliveryOrder(g.getIndex("Puntarenas"))   // second order to the same city: same visit
        };

        int sede = g.getIndex("Alajuela (Sede)");
        DeliveryRoute route = DeliveryPlanner.plan(g, sede, orders);
        System.out.println(route);
    }
}