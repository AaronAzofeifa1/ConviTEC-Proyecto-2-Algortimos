package convitec.grafo;

import java.io.IOException;

public class DeliveryDemo {
    public static void main(String[] args) throws IOException {
        Graph g = GraphLoader.fromJson("rutas.json");

        // The list of orders for one Sede. Only the destination matters.
        Order[] orders = {
                new Order(g.getIndex("Puntarenas")),
                new Order(g.getIndex("Orotina")),
                new Order(g.getIndex("Heredia")),
                new Order(g.getIndex("Puntarenas"))   // second order to the same city: same visit
        };

        int sede = g.getIndex("Alajuela (Sede)");
        DeliveryRoute route = DeliveryPlanner.plan(g, sede, orders);
        System.out.println(route);
    }
}