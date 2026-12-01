package convitec.comunicacion;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Objects;

/** En la CLI secuencial hay a lo sumo un envío sin respuesta por sede. */
final class SalidaPendiente {
    interface Envio { Mensaje enviar(Mensaje solicitud) throws Exception; }

    private static final class Estado {
        Mensaje solicitud;
        Mensaje respuesta;
    }

    static void tramitar(Path carpeta, Mensaje nueva, Envio envio) throws Exception {
        Path archivo = carpeta.resolve("salida.json");
        if (nueva == null && Files.notExists(archivo)) return;
        try (FileChannel bloqueo = FileChannel.open(carpeta.resolve("salida.lock"),
                     StandardOpenOption.CREATE, StandardOpenOption.WRITE);
             FileLock turno = nueva == null ? bloqueo.tryLock() : bloqueo.lock()) {
            if (turno == null) return;
            Estado estado = Files.notExists(archivo) ? new Estado() : ArchivoJson.leer(archivo, Estado.class);
            if (estado.solicitud != null) {
                Mensaje anterior = estado.solicitud;
                completar(archivo, estado, envio);
                System.out.println("Envío recuperado: " + anterior.idMensaje + " -> " + estado.respuesta.payload.resultado);
                if (nueva != null && anterior.idMensaje.equals(nueva.idMensaje)
                        && anterior.destino.equals(nueva.destino)
                        && anterior.idPedido.equals(nueva.idPedido)
                        && Objects.equals(anterior.payload.cantidad, nueva.payload.cantidad)
                        && Objects.equals(anterior.payload.codigoProducto, nueva.payload.codigoProducto)) return;
            }
            if (nueva == null) return;
            estado.solicitud = nueva;
            estado.respuesta = null;
            ArchivoJson.guardar(archivo, estado);
            completar(archivo, estado, envio);
            System.out.println(PruebaReservas.json(estado.respuesta));
        }
    }

    private static void completar(Path archivo, Estado estado, Envio envio) throws Exception {
        Mensaje m = estado.solicitud;
        Mensaje r = envio.enviar(m);
        if (r == null || r.payload == null || !m.destino.equals(r.origen) || !m.origen.equals(r.destino)
                || !m.idPedido.equals(r.idPedido) || !m.payload.idReserva.equals(r.payload.idReserva)
                || !("RTA-" + m.idMensaje).equals(r.idMensaje)) {
            throw new IOException("Respuesta no relacionada con el envío pendiente.");
        }
        estado.respuesta = r;
        estado.solicitud = null;
        ArchivoJson.guardar(archivo, estado);
    }
}
