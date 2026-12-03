package convitec.grafo;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/**
 * Builds a convitec.grafo.Graph from a JSON file like rutas.json.
 * Each route in the file looks like:
 *   { "origen": "A", "destino": "B", "ruta": "R01", "tiempo_min": 65 }
 * The JSON is read by hand (no JSON library), which works because
 * the file has a simple, regular structure.
 */
public class GraphLoader {

    public static Graph fromJson(String path) throws IOException {
        // Read the whole file as one String (UTF-8 so accents like ñ and í survive).
        String text = new String(Files.readAllBytes(Paths.get(path)), StandardCharsets.UTF_8);

        // Pass 0: count the routes, i.e. the { ... } objects.
        int count = 0;
        int pos = 0;
        while (true) {
            int open = text.indexOf('{', pos);
            if (open == -1) {
                break;
            }
            int close = text.indexOf('}', open);
            if (close == -1) {
                throw new IllegalArgumentException("Malformed JSON: a '{' has no matching '}'.");
            }
            count++;
            pos = close + 1;
        }
        if (count == 0) {
            throw new IllegalArgumentException("No routes found in " + path);
        }

        // Pass 1: read every route into plain arrays.
        String[] origins = new String[count];
        String[] destinations = new String[count];
        String[] routeIds = new String[count];
        int[] minutes = new int[count];

        pos = 0;
        for (int i = 0; i < count; i++) {
            int open = text.indexOf('{', pos);
            int close = text.indexOf('}', open);
            String obj = text.substring(open + 1, close);

            origins[i] = getString(obj, "origen");
            destinations[i] = getString(obj, "destino");
            routeIds[i] = getString(obj, "ruta");
            minutes[i] = getInt(obj, "tiempo_min");

            pos = close + 1;
        }

        // Collect the unique place names, in order of first appearance.
        String[] temp = new String[count * 2];
        int n = 0;
        for (int i = 0; i < count; i++) {
            if (indexOf(temp, n, origins[i]) == -1) {
                temp[n] = origins[i];
                n++;
            }
            if (indexOf(temp, n, destinations[i]) == -1) {
                temp[n] = destinations[i];
                n++;
            }
        }
        String[] names = new String[n];
        for (int i = 0; i < n; i++) {
            names[i] = temp[i];
        }

        // Pass 2: build the graph and add every route as an edge.
        Graph g = new Graph(names);
        for (int i = 0; i < count; i++) {
            int u = g.getIndex(origins[i]);
            int v = g.getIndex(destinations[i]);
            if (g.hasEdge(u, v)) {
                throw new IllegalArgumentException("Duplicate route between " + origins[i]
                        + " and " + destinations[i] + " (" + routeIds[i] + ").");
            }
            g.addEdge(u, v, minutes[i], routeIds[i]);
        }
        return g;
    }

    // Finds "key": "value" inside one route object and returns the value.
    private static String getString(String obj, String key) {
        int keyPos = obj.indexOf("\"" + key + "\"");
        if (keyPos == -1) {
            throw new IllegalArgumentException("Missing field: " + key);
        }
        int colon = obj.indexOf(':', keyPos);
        int start = obj.indexOf('"', colon + 1);
        int end = obj.indexOf('"', start + 1);
        if (colon == -1 || start == -1 || end == -1) {
            throw new IllegalArgumentException("Bad value for field: " + key);
        }
        return obj.substring(start + 1, end).trim();
    }

    // Finds "key": 123 inside one route object and returns the number.
    private static int getInt(String obj, String key) {
        int keyPos = obj.indexOf("\"" + key + "\"");
        if (keyPos == -1) {
            throw new IllegalArgumentException("Missing field: " + key);
        }
        int colon = obj.indexOf(':', keyPos);
        int end = obj.indexOf(',', colon);
        if (end == -1) {
            end = obj.length();
        }
        String raw = obj.substring(colon + 1, end).trim();
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Field " + key + " is not a whole number: " + raw);
        }
    }

    // Looks for value in the first 'used' slots of arr. Returns its position or -1.
    private static int indexOf(String[] arr, int used, String value) {
        for (int i = 0; i < used; i++) {
            if (arr[i].equals(value)) {
                return i;
            }
        }
        return -1;
    }
}