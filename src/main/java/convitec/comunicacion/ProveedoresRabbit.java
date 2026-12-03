package convitec.comunicacion;

import com.convitec.order.SupplierGateway;
import com.rabbitmq.client.Connection;

/** Incluso la reserva local pasa por el consumidor que guarda inventario y deduplica por id. */
final class ProveedoresRabbit implements SupplierGateway {
    private final Connection conexion;
    private final String sede;

    ProveedoresRabbit(Connection conexion, String sede) {
        this.conexion = conexion;
        this.sede = sede;
    }

    public Reply reserve(String proveedor, String pedido, String reserva, String producto, int cantidad) {
        return operar(proveedor, new String[]{pedido, Integer.toString(cantidad), producto, reserva});
    }
    public Reply confirm(String proveedor, String pedido, String reserva) {
        return operar(proveedor, new String[]{pedido, "confirmar", reserva});
    }
    public Reply release(String proveedor, String pedido, String reserva) {
        return operar(proveedor, new String[]{pedido, "liberar", reserva});
    }

    private Reply operar(String proveedor, String[] argumentos) {
        Mensaje m = PruebaReservas.solicitud(sede, proveedor, argumentos);
        try {
            Mensaje r = PruebaReservas.enviar(conexion, m);
            if (!proveedor.equals(r.origen) || !sede.equals(r.destino) || !m.idPedido.equals(r.idPedido)
                    || !("RTA-" + m.idMensaje).equals(r.idMensaje) || r.payload == null
                    || !m.payload.idReserva.equals(r.payload.idReserva))
                return Reply.noResponse("La respuesta corresponde a otra operación.");
            String estado = r.payload.resultado;
            if (("SolicitarReserva".equals(m.tipo) && "aceptada".equals(estado))
                    || ("ConfirmarReserva".equals(m.tipo) && "confirmada".equals(estado))
                    || ("LiberarReserva".equals(m.tipo)
                    && ("liberada".equals(estado) || "cancelada".equals(estado) || "sin_apartado".equals(estado)))) return Reply.accepted();
            return Reply.rejected(r.payload.motivo == null ? estado : r.payload.motivo);
        } catch (Exception ex) {
            return Reply.noResponse(ex.toString());
        }
    }
}
