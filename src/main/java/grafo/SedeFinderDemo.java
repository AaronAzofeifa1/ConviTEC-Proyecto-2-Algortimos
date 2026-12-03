package grafo;

import java.io.IOException;

public class SedeFinderDemo {
    public static void main(String[] args) throws IOException {
        Graph g = GraphLoader.fromJson("rutas.json");

        // Nearest Sede for every city that can place orders.
        for (int city = 0; city < g.getNumVertices(); city++) {
            if (DeliveryPlanner.isSede(g, city)) {
                continue; // Sedes can't place orders
            }
            int[] sedes = SedeFinder.nearestSedes(g, city);
            int minutes = SedeFinder.nearestSedeMinutes(g, city);

            System.out.print(g.getName(city) + " -> ");
            for (int i = 0; i < sedes.length; i++) {
                if (i > 0) {
                    System.out.print(" or ");
                }
                System.out.print(g.getName(sedes[i]));
            }
            System.out.println(" (" + minutes + " min)");
        }

        // Putting it together: an order to Turrialba picks its Sede, then that Sede plans the trip.
        int city = g.getIndex("Turrialba");
        int[] sedes = SedeFinder.nearestSedes(g, city);   // one Sede here, so take the first
        DeliveryOrder[] orders = { new DeliveryOrder("demo-1", city), new DeliveryOrder("demo-2", g.getIndex("Siquirres")) };
        System.out.println();
        System.out.println(DeliveryPlanner.plan(g, sedes[0], orders));
    }
}