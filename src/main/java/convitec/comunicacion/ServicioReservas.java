package convitec.comunicacion;

import com.convitec.service.InventoryService;
import com.convitec.model.InventoryItem;
import com.convitec.model.Product;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Path;
import com.convitec.service.ProductNotFoundException;
import com.convitec.structures.AvlTree;

/** Una instancia por sede. El inventario es el mismo que usa el backend local. */
public final class ServicioReservas {
    private final InventoryService inventario;
    private final String sede;
    private final AvlTree<String, Reserva> reservas = new AvlTree<>();

    private static final class Reserva {
        final String idReserva;
        final String pedido;
        final String solicitante;
        final String producto;
        final Integer cantidad;
        String estado;
        String motivo;

        Reserva(Mensaje m) {
            idReserva = m.payload.idReserva;
            pedido = m.idPedido;
            solicitante = m.origen;
            producto = m.payload.codigoProducto;
            cantidad = m.payload.cantidad;
        }
    }

    public ServicioReservas(String sede, InventoryService inventario) {
        this.sede = sede;
        this.inventario = inventario;
    }

    private static final class Estado {
        Integer formato;
        String sede;
        Existencias[] productos;
        Reserva[] reservas;
    }

    private static final class Existencias {
        String codigo, nombre, descripcion, categoria;
        BigDecimal precio;
        Integer existencia, apartada;

        Existencias(InventoryItem item) {
            Product p = item.getProduct();
            codigo = p.getCode();
            nombre = p.getName();
            descripcion = p.getDescription();
            categoria = p.getCategory();
            precio = p.getSalePrice();
            existencia = item.getQuantity();
            apartada = item.getReservedQuantity();
        }
    }

    synchronized void guardar(Path archivo) throws IOException {
        Estado e = new Estado();
        e.formato = 1;
        e.sede = sede;
        InventoryItem[] items = inventario.listItems();
        e.productos = new Existencias[items.length];
        for (int i = 0; i < items.length; i++) e.productos[i] = new Existencias(items[i]);
        e.reservas = new Reserva[reservas.size()];
        int[] indice = {0};
        reservas.forEachInOrder(r -> e.reservas[indice[0]++] = r);
        ArchivoJson.guardar(archivo, e);
    }

    static ServicioReservas recuperar(Path archivo, String sede, InventoryService inventario) throws IOException {
        Estado e = ArchivoJson.leer(archivo, Estado.class);
        try {
            verificar(Integer.valueOf(1).equals(e.formato) && sede.equals(e.sede)
                    && e.productos != null && e.reservas != null);
            ServicioReservas servicio = new ServicioReservas(sede, inventario);
            for (Existencias p : e.productos) {
                verificar(p.existencia != null && p.apartada != null && p.apartada >= 0
                        && p.apartada <= p.existencia);
                Product producto = new Product(p.codigo, p.nombre, p.descripcion, p.categoria, p.precio);
                verificar(inventario.registerProduct(producto, p.existencia));
            }
            for (Reserva r : e.reservas) {
                verificar(!vacio(r.idReserva) && !vacio(r.pedido) && !vacio(r.solicitante)
                        && !vacio(r.estado) && servicio.reservas.insert(r.idReserva, r));
                if ("cancelada".equals(r.estado)) continue; // Liberación anterior a la solicitud.
                verificar(!vacio(r.producto) && r.cantidad != null && r.cantidad > 0);
                switch (r.estado) {
                    case "apartada": verificar(inventario.reserve(r.producto, r.cantidad)); break;
                    case "rechazada": case "liberada": case "confirmada": break;
                    default: throw new IllegalArgumentException("Estado de reserva desconocido");
                }
            }
            for (Existencias p : e.productos) {
                verificar(inventario.getItem(p.codigo).getReservedQuantity() == p.apartada);
            }
            return servicio;
        } catch (RuntimeException ex) {
            throw new IOException("Estado inconsistente en " + archivo, ex);
        }
    }

    private static void verificar(boolean valido) {
        if (!valido) throw new IllegalArgumentException("Datos ausentes, duplicados o incompatibles");
    }

    public synchronized Mensaje procesar(Mensaje m) {
        if (m == null || m.payload == null || vacio(m.idMensaje) || vacio(m.tipo)
                || vacio(m.idPedido) || vacio(m.origen) || vacio(m.payload.idReserva)
                || !sede.equals(m.destino)) {
            throw new IllegalArgumentException("Mensaje incompleto o dirigido a otra sede.");
        }

        Reserva r = reservas.find(m.payload.idReserva);
        if (r != null && (!r.pedido.equals(m.idPedido) || !r.solicitante.equals(m.origen))) {
            return responder(m, "rechazada", "El identificador pertenece a otra reserva.");
        }

        switch (m.tipo) {
            case "SolicitarReserva":
                return solicitar(m, r);
            case "ConfirmarReserva":
                if (r == null) {
                    return responder(m, "desconocida", "La reserva no existe.");
                }
                if ("apartada".equals(r.estado)) {
                    inventario.confirmReservation(r.producto, r.cantidad);
                    r.estado = "confirmada";
                }
                break;
            case "LiberarReserva":
                if (r == null) {
                    // Una liberación puede llegar antes de la solicitud original.
                    r = new Reserva(m);
                    r.estado = "cancelada";
                    reservas.insert(m.payload.idReserva, r);
                } else if ("apartada".equals(r.estado)) {
                    inventario.release(r.producto, r.cantidad);
                    r.estado = "liberada";
                }
                break;
            default:
                throw new IllegalArgumentException("Operación desconocida: " + m.tipo);
        }
        return responder(m, r.estado, r.motivo);
    }

    private Mensaje solicitar(Mensaje m, Reserva r) {
        if (r != null && "cancelada".equals(r.estado)) {
            return responder(m, "cancelada", "La liberación llegó antes que la solicitud.");
        }
        if (vacio(m.payload.codigoProducto) || m.payload.cantidad == null || m.payload.cantidad <= 0) {
            return responder(m, "rechazada", "Se requiere un producto y una cantidad positiva.");
        }
        if (r != null && (!r.producto.equals(m.payload.codigoProducto)
                || !r.cantidad.equals(m.payload.cantidad))) {
            return responder(m, "rechazada", "El identificador ya se usó con otros datos.");
        }
        if (r == null) {
            r = new Reserva(m);
            try {
                if (inventario.reserve(r.producto, r.cantidad)) {
                    r.estado = "apartada";
                } else {
                    r.estado = "rechazada";
                    r.motivo = "Existencias insuficientes.";
                }
            } catch (ProductNotFoundException e) {
                r.estado = "rechazada";
                r.motivo = "Producto desconocido.";
            }
            reservas.insert(m.payload.idReserva, r);
        }
        String resultado = "apartada".equals(r.estado) ? "aceptada" : r.estado;
        if ("liberada".equals(resultado)) {
            resultado = "cancelada";
        } else if ("confirmada".equals(resultado)) {
            resultado = "aceptada";
        }
        return responder(m, resultado, r.motivo);
    }

    private Mensaje responder(Mensaje m, String resultado, String motivo) {
        Mensaje respuesta = new Mensaje();
        respuesta.idMensaje = "RTA-" + m.idMensaje;
        respuesta.tipo = "SolicitarReserva".equals(m.tipo) ? "ResponderReserva" : "InformarEstadoReserva";
        respuesta.origen = sede;
        respuesta.destino = m.origen;
        respuesta.idPedido = m.idPedido;
        respuesta.payload = new Mensaje.Datos();
        respuesta.payload.idReserva = m.payload.idReserva;
        respuesta.payload.resultado = resultado;
        respuesta.payload.motivo = motivo;
        return respuesta;
    }

    private static boolean vacio(String valor) {
        return valor == null || valor.isBlank();
    }
}
