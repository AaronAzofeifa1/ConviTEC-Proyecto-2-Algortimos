package convitec.comunicacion;

import com.convitec.order.Order;
import com.convitec.order.OrderStore;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

/** Cada archivo contiene el pedido y todas sus reservas en el mismo reemplazo atómico. */
final class AlmacenPedidos implements OrderStore {
    private final Path directorio;

    AlmacenPedidos(Path carpeta) throws IOException {
        directorio = Files.createDirectories(carpeta.resolve("pedidos"));
    }

    public void save(Order order) {
        try {
            ArchivoJson.guardar(directorio.resolve(order.getSequence() + ".json"), order);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public Order[] load() {
        try (Stream<Path> archivos = Files.list(directorio)) {
            return archivos.filter(p -> p.getFileName().toString().endsWith(".json"))
                    .map(this::leer).toArray(Order[]::new);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private Order leer(Path archivo) {
        try {
            Order order = ArchivoJson.leer(archivo, Order.class);
            if (!archivo.getFileName().toString().equals(order.getSequence() + ".json")
                    || !order.getId().equals(order.getBranchCode() + "-" + order.getSequence())
                    || order.getStatus() == null || order.getCreatedAt() == null) {
                throw new IOException("Pedido inconsistente en " + archivo);
            }
            return order;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
