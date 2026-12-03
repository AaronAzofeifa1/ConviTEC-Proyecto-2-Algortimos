package grafo;

/**
 * The result of planning a delivery journey from one Sede:
 * the stops in the order they are visited, with times and the ids of the
 * orders delivered at each stop, plus the total journey time.
 */
public class DeliveryRoute {

    private final String sedeName;
    private final int[] stops;              // vertex number of each stop, in order
    private final String[] stopNames;       // name of each stop
    private final int[] legMinutes;         // minutes from the previous location to this stop
    private final String[][] orderIds;      // ids of the orders delivered at each stop
    private final String[] legDescriptions; // the quickest route for each leg, with route IDs
    private final int totalMinutes;

    /** The arrays may be bigger than needed; only the first stopCount entries are used. */
    public DeliveryRoute(String sedeName, int stopCount, int[] stops, String[] stopNames,
                         int[] legMinutes, String[][] orderIds, String[] legDescriptions) {
        this.sedeName = sedeName;
        this.stops = new int[stopCount];
        this.stopNames = new String[stopCount];
        this.legMinutes = new int[stopCount];
        this.orderIds = new String[stopCount][];
        this.legDescriptions = new String[stopCount];

        int total = 0;
        for (int i = 0; i < stopCount; i++) {
            this.stops[i] = stops[i];
            this.stopNames[i] = stopNames[i];
            this.legMinutes[i] = legMinutes[i];
            this.orderIds[i] = orderIds[i].clone();
            this.legDescriptions[i] = legDescriptions[i];
            total += legMinutes[i];
        }
        this.totalMinutes = total;
    }

    public String getSedeName() {
        return sedeName;
    }

    public int getNumStops() {
        return stops.length;
    }

    /** Vertex number of stop i (0 is the first stop after leaving the Sede). */
    public int getStop(int i) {
        return stops[i];
    }

    public String getStopName(int i) {
        return stopNames[i];
    }

    public int getLegMinutes(int i) {
        return legMinutes[i];
    }

    /** How many orders are delivered at stop i. */
    public int getOrdersAtStop(int i) {
        return orderIds[i].length;
    }

    /** The ids of the orders delivered at stop i. */
    public String[] getOrderIdsAtStop(int i) {
        return orderIds[i].clone();
    }

    /** Total time of the whole journey in minutes (no return to the Sede). */
    public String getLegDescription(int stop) { return legDescriptions[stop]; }

    public int getTotalMinutes() {
        return totalMinutes;
    }

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder("Deliveries from " + sedeName + "\n");
        if (stops.length == 0) {
            sb.append("  (no orders)\n");
        }
        for (int i = 0; i < stops.length; i++) {
            sb.append("Stop ").append(i + 1).append(": ").append(stopNames[i])
                    .append(" - ").append(orderIds[i].length)
                    .append(orderIds[i].length == 1 ? " order (" : " orders (");
            for (int k = 0; k < orderIds[i].length; k++) {
                if (k > 0) {
                    sb.append(", ");
                }
                sb.append(orderIds[i][k]);
            }
            sb.append("), ").append(legMinutes[i]).append(" min\n");
            sb.append("  ").append(legDescriptions[i]).append("\n");
        }
        sb.append("Total journey time: ").append(totalMinutes).append(" min");
        return sb.toString();
    }
}