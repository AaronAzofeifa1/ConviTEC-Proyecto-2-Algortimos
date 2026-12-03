package convitec.comunicacion;

import com.convitec.order.*;
import grafo.*;
import java.io.IOException;
import java.nio.file.*;
import java.time.LocalDate;
import java.util.Arrays;

/** Un recorrido congelado al iniciar la salida. Los pedidos posteriores esperan otra salida. */
public final class Reparto {
    public String fecha, hora, sede;
    public Parada[] paradas;
    public int siguiente;
    public int minutosTotales;

    public static final class Parada {
        public String destino, camino;
        public String[] pedidos;
        public int minutos;
    }

    private static Path archivo(Path carpeta, String fecha, String hora) {
        LocalDate.parse(fecha);
        if (!"11:00".equals(hora) && !"15:00".equals(hora))
            throw new IllegalArgumentException("Salidas válidas: 11:00 o 15:00");
        return carpeta.resolve("recorrido-" + fecha + "-" + hora.substring(0,2) + ".json");
    }

    static Reparto iniciar(Path carpeta, Rutas rutas, String sede, String fecha, String hora,
                           OrderService servicio) throws IOException {
        Path archivo = archivo(carpeta, fecha, hora);
        if (Files.exists(archivo)) return ArchivoJson.leer(archivo, Reparto.class);
        try (DirectoryStream<Path> previos = Files.newDirectoryStream(carpeta,"recorrido-*.json")) {
            for (Path previo : previos) {
                Reparto r = ArchivoJson.leer(previo,Reparto.class);
                if (r.siguiente < r.paradas.length)
                    throw new IllegalStateException("Terminá primero la salida " + r.fecha + " " + r.hora);
                if (previo.getFileName().compareTo(archivo.getFileName()) > 0)
                    throw new IllegalArgumentException("Ya existe una salida posterior");
            }
        }
        Order[] listos = servicio.getPendingOrders();
        int n = 0;
        for (Order o : listos) {
            boolean listo = true;
            for (OrderReservation reserva : o.getReservations())
                if (reserva.getStatus() != ReservationStatus.CONFIRMED) listo = false;
            if (listo) listos[n++] = o;
        }
        if (n == 0) throw new IllegalStateException("Sin pedidos confirmados para repartir");
        listos = Arrays.copyOf(listos,n);
        DeliveryRoute plan = new DeliveryService(rutas.grafo).planDeliveries(rutas.ubicacion(sede), listos);
        Reparto r = new Reparto();
        r.fecha = fecha;
        r.hora = hora;
        r.sede = sede;
        r.paradas = new Parada[plan.getNumStops()];
        r.minutosTotales = plan.getTotalMinutes();
        for (int i=0; i<r.paradas.length; i++) {
            Parada p = new Parada();
            p.destino = plan.getStopName(i);
            p.minutos = plan.getLegMinutes(i);
            p.camino = plan.getLegDescription(i);
            p.pedidos = plan.getOrderIdsAtStop(i);
            r.paradas[i] = p;
        }
        ArchivoJson.guardar(archivo,r);
        return r;
    }

    static Reparto confirmar(Path carpeta, String fecha, String hora, int numero, OrderService servicio)
            throws IOException {
        Path archivo = archivo(carpeta,fecha,hora);
        Reparto r = ArchivoJson.leer(archivo,Reparto.class);
        if (numero < 1 || numero > r.paradas.length || numero > r.siguiente+1)
            throw new IllegalArgumentException("Número de parada fuera de orden");
        if (numero <= r.siguiente) return r;
        Parada p = r.paradas[numero-1];
        for (String id : p.pedidos) servicio.deliver(id,p.minutos);
        r.siguiente++;
        ArchivoJson.guardar(archivo,r);
        return r;
    }

    public String toString() {
        StringBuilder s = new StringBuilder(fecha+" "+hora+" | "+sede+" | "+minutosTotales+" min");
        for (int i=0; i<paradas.length; i++) {
            Parada p=paradas[i];
            s.append(String.format("%n%d | %s | %d min | %s | %s | %s", i+1,p.destino,p.minutos,
                    String.join(", ",p.pedidos), i<siguiente?"entregada":"pendiente",p.camino));
        }
        return s.toString();
    }
}
