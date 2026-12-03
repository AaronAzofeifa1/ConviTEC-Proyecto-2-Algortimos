package convitec.comunicacion;

import com.convitec.order.RouteChecker;
import grafo.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.Properties;

/** Mapea códigos de sedes a los nombres exactos que aparecen en el grafo. */
public final class Rutas implements RouteChecker {
    final Graph grafo;
    private final Properties ubicaciones = new Properties();

    public Rutas() throws IOException {
        String archivo = System.getenv("CONVITEC_RUTAS");
        grafo = GraphLoader.fromJson(archivo == null ? "rutas.json" : archivo);
        String mapa = System.getenv("CONVITEC_UBICACIONES");
        try (InputStream datos = mapa == null ? Rutas.class.getResourceAsStream("/ubicaciones.properties")
                : Files.newInputStream(Path.of(mapa))) {
            if (datos == null) throw new IOException("Falta ubicaciones.properties");
            ubicaciones.load(new InputStreamReader(datos, StandardCharsets.UTF_8));
        }
        Properties sedes = PruebaReservas.cargarSedes();
        if (!sedes.stringPropertyNames().equals(ubicaciones.stringPropertyNames()))
            throw new IOException("Los códigos de sedes y ubicaciones deben coincidir.");
        for (String codigo : ubicaciones.stringPropertyNames()) {
            int v = vertice(ubicacion(codigo));
            if (!DeliveryPlanner.isSede(grafo,v)) throw new IOException("Falta (Sede) en " + codigo);
        }
        for (int v=0; v<grafo.getNumVertices(); v++) {
            if (DeliveryPlanner.isSede(grafo,v)) codigo(v);
        }
    }

    String ubicacion(String sede) {
        String nombre = ubicaciones.getProperty(sede);
        if (nombre == null) throw new IllegalArgumentException("Sede desconocida: " + sede);
        return nombre;
    }

    int vertice(String nombre) {
        int v = grafo.getIndex(nombre);
        if (v < 0) throw new IllegalArgumentException("Lugar desconocido: " + nombre);
        return v;
    }

    private String codigo(int v) {
        String resultado = null;
        for (String sede : ubicaciones.stringPropertyNames()) {
            if (ubicacion(sede).equals(grafo.getName(v))) {
                if (resultado != null) throw new IllegalArgumentException("Ubicación repetida: " + grafo.getName(v));
                resultado = sede;
            }
        }
        if (resultado == null) throw new IllegalArgumentException("Falta el código de " + grafo.getName(v));
        return resultado;
    }

    public String[] sedesCercanas(String destino) {
        int[] vertices = SedeFinder.nearestSedes(grafo,vertice(destino));
        String[] codigos = new String[vertices.length];
        for (int i=0; i<vertices.length; i++) codigos[i]=codigo(vertices[i]);
        return codigos;
    }

    /** Antes del registro: asigna la única sede más cercana o exige resolver el empate. */
    public String seleccionarSede(String destino,String preferida) {
        String[] candidatas = sedesCercanas(destino);
        if (preferida == null || preferida.isBlank()) {
            if (candidatas.length == 1) return candidatas[0];
            throw new IllegalArgumentException("Elegí entre: " + String.join(" / ",candidatas));
        }
        for (String codigo : candidatas) if (codigo.equals(preferida)) return codigo;
        throw new IllegalArgumentException("Registrar en: " + String.join(" / ",candidatas));
    }

    public boolean routeExists(String origen,String destino) {
        return new GraphRouteChecker(grafo).routeExists(origen,destino);
    }

    public String[] destinosDe(String sede) {
        String[] nombres = new String[grafo.getNumVertices()];
        int cantidad = 0;
        for (int i = 0; i < grafo.getNumVertices(); i++) {
            if (DeliveryPlanner.isSede(grafo, i) || !routeExists(ubicacion(sede), grafo.getName(i))) continue;
            for (String candidata : sedesCercanas(grafo.getName(i))) {
                if (sede.equals(candidata)) nombres[cantidad++] = grafo.getName(i);
            }
        }
        return java.util.Arrays.copyOf(nombres, cantidad);
    }
}
