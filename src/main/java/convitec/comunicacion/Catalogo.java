package convitec.comunicacion;

import java.math.BigDecimal;
import com.rabbitmq.client.Connection;

public final class Catalogo {
    public static InventarioGlobal.Vista[] consultar(String sede) throws Exception {
        try (Connection conexion=PruebaReservas.fabrica().newConnection()) {
            return PruebaReservas.enviar(conexion,PruebaReservas.mensaje("ConsultarCatalogo",sede,sede)).catalogo;
        }
    }

    public static InventarioGlobal.Articulo[] listarLocal(String sede) throws Exception {
        for (InventarioGlobal.Vista vista : consultar(sede)) if (sede.equals(vista.sede)) return vista.productos;
        throw new IllegalStateException("El catálogo carece de la sede solicitada");
    }

    public static Mensaje alta(String sede,String id,String codigo,int cantidad,String nombre,
                               String descripcion,String categoria,BigDecimal precio) throws Exception {
        Mensaje m=entrada("AltaProducto",sede,id,codigo,cantidad);
        m.payload.nombre=nombre;
        m.payload.descripcion=descripcion;
        m.payload.categoria=categoria;
        m.payload.precio=precio;
        return enviar(m);
    }

    public static Mensaje reponer(String sede,String id,String codigo,int cantidad) throws Exception {
        return enviar(entrada("Reponer",sede,id,codigo,cantidad));
    }

    private static Mensaje entrada(String tipo,String sede,String id,String codigo,int cantidad) {
        if (id==null || id.isBlank()) throw new IllegalArgumentException("Se requiere ID de entrada");
        Mensaje m=PruebaReservas.mensaje(tipo,sede,sede);
        m.idMensaje="ENT-"+id;
        m.payload=new Mensaje.Datos();
        m.payload.codigoProducto=codigo;
        m.payload.cantidad=cantidad;
        return m;
    }
    private static Mensaje enviar(Mensaje m) throws Exception {
        try (Connection c=PruebaReservas.fabrica().newConnection()) { return PruebaReservas.enviar(c,m); }
    }
}
