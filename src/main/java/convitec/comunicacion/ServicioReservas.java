package convitec.comunicacion;

import com.convitec.service.InventoryService;
import com.convitec.service.ProductNotFoundException;
import com.convitec.structures.AvlTree;

/** Una instancia por sede. El inventario es el mismo que usa el backend local. */
public final class ServicioReservas {
    private final InventoryService inventario;
    private final String sede;
    private final AvlTree<String, Reserva> reservas = new AvlTree<>();

    private static final class Reserva {
        final String pedido;
        final String solicitante;
        final String producto;
        final Integer cantidad;
        String estado;
        String motivo;

        Reserva(Mensaje m) {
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
