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
    private final AvlTree<String, Mensaje> entradas = new AvlTree<>();
    private final InventoryService inventario;
    private final String sede;
    private long version = 1;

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
        inventario.setAvailabilityListener(cambio -> version++);
    }

    private static final class Estado {
        Integer formato;
        Long version;
        String sede;
        Existencias[] productos;
        Reserva[] reservas;
        Mensaje[] entradas;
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

    synchronized long version() { return version; }

    synchronized InventarioGlobal.Vista vistaLocal() {
        InventarioGlobal.Vista v = new InventarioGlobal.Vista();
        v.sede = sede;
        v.version = version;
        InventoryItem[] items = inventario.listItems();
        v.productos = new InventarioGlobal.Articulo[items.length];
        for (int i = 0; i < items.length; i++) v.productos[i] = new InventarioGlobal.Articulo(items[i]);
        return v;
    }

    synchronized void guardar(Path archivo) throws IOException {
        Estado e = new Estado();
        e.formato = 1;
        e.version = version;
        e.sede = sede;
        InventoryItem[] items = inventario.listItems();
        e.productos = new Existencias[items.length];
        for (int i = 0; i < items.length; i++) e.productos[i] = new Existencias(items[i]);
        e.reservas = new Reserva[reservas.size()];
        int[] indice = {0};
        reservas.forEachInOrder(r -> e.reservas[indice[0]++] = r);
        e.entradas = new Mensaje[entradas.size()];
        indice[0] = 0;
        entradas.forEachInOrder(m -> e.entradas[indice[0]++] = m);
        ArchivoJson.guardar(archivo, e);
    }

    static ServicioReservas recuperar(Path archivo, String sede, InventoryService inventario) throws IOException {
        Estado e = ArchivoJson.leer(archivo, Estado.class);
        try {
            verificar(Integer.valueOf(1).equals(e.formato) && sede.equals(e.sede)
                    && e.productos != null && e.reservas != null);
            ServicioReservas servicio = new ServicioReservas(sede, inventario);
            long versionGuardada = e.version == null ? 1 : e.version;
            verificar(versionGuardada >= 1);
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
            if (e.entradas != null) {
                for (Mensaje m : e.entradas) verificar(servicio.entradas.insert(m.idMensaje, m));
            }
            servicio.version = versionGuardada;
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
                } else if ("rechazada".equals(r.estado)) {
                    return responder(m, "sin_apartado", r.motivo);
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

    synchronized Mensaje entrada(Mensaje m) {
        if (!sede.equals(m.origen) || !sede.equals(m.destino) || vacio(m.idMensaje)
                || m.payload == null || vacio(m.payload.codigoProducto)
                || m.payload.cantidad == null || m.payload.cantidad <= 0)
            throw new IllegalArgumentException("Entrada de inventario incompleta.");
        Mensaje anterior = entradas.find(m.idMensaje);
        if (anterior != null) {
            if (!PruebaReservas.json(anterior).equals(PruebaReservas.json(m)))
                throw new IllegalArgumentException("Identificador de entrada reutilizado con otros datos.");
        } else {
            if ("AltaProducto".equals(m.tipo)) {
                Product p = new Product(m.payload.codigoProducto, m.payload.nombre, m.payload.descripcion,
                        m.payload.categoria, m.payload.precio);
                if (!inventario.registerProduct(p, m.payload.cantidad))
                    throw new IllegalArgumentException("Ya existe el producto. Usá reponer.");
            } else {
                if (!inventario.hasProduct(m.payload.codigoProducto))
                    throw new IllegalArgumentException("Producto desconocido. Usá alta.");
                inventario.addStock(m.payload.codigoProducto, m.payload.cantidad);
            }
            entradas.insert(m.idMensaje, m);
        }
        Mensaje respuesta = responder(m, "registrada", null);
        respuesta.tipo = "EntradaRegistrada";
        return respuesta;
    }

    private static boolean vacio(String valor) {
        return valor == null || valor.isBlank();
    }
}
