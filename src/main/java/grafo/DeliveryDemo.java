package grafo;

import java.io.IOException;

public class DeliveryDemo {
    public static void main(String[] args) throws IOException {
        Graph g = GraphLoader.fromJson("rutas.json");

        // The list of orders for one Sede. Only the destination matters.
        DeliveryOrder[] orders = {
                new DeliveryOrder("demo-1", g.getIndex("Puntarenas")),
                new DeliveryOrder("demo-2", g.getIndex("Orotina")),
                new DeliveryOrder("demo-3", g.getIndex("Heredia")),
                new DeliveryOrder("demo-4", g.getIndex("Puntarenas"))   // second order to the same city: same visit
        };

        int sede = g.getIndex("Alajuela (Sede)");
        DeliveryRoute route = DeliveryPlanner.plan(g, sede, orders);
        System.out.println(route);
    }
}