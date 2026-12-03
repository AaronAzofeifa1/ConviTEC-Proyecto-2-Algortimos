package grafo;

/**
 * Translates between the Sede codes used by the order system (LIB, SJO, ...)
 * and the city names used in the graph ("Liberia (Sede)", ...).
 * Branch.getLocation() must be one of these graph names.
 */
public class SedeLocations {

    private static final String[] CODES = {"LIB", "SJO", "ALA", "LIM"};
    private static final String[] LOCATIONS = {
            "Liberia (Sede)", "San José (Sede)", "Alajuela (Sede)", "Limón (Sede)"
    };

    /** Graph name of the Sede with this code, e.g. "ALA" gives "Alajuela (Sede)". */
    public static String locationOf(String code) {
        String wanted = code == null ? "" : code.trim();
        for (int i = 0; i < CODES.length; i++) {
            if (CODES[i].equalsIgnoreCase(wanted)) {
                return LOCATIONS[i];
            }
        }
        throw new IllegalArgumentException("Unknown Sede code: " + code);
    }

    /** Code of the Sede with this graph name, e.g. "Alajuela (Sede)" gives "ALA". */
    public static String codeOf(String location) {
        String wanted = location == null ? "" : location.trim();
        for (int i = 0; i < LOCATIONS.length; i++) {
            if (LOCATIONS[i].equalsIgnoreCase(wanted)) {
                return CODES[i];
            }
        }
        throw new IllegalArgumentException("Unknown Sede location: " + location);
    }
}