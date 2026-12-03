package convitec.comunicacion;

/** Formato JSON compartido por el cliente y la sede proveedora. */
public final class Mensaje {
    public String idMensaje;
    public String tipo;
    public String origen;
    public String destino;
    public String idPedido;
    public Datos payload;
    InventarioGlobal.Vista inventario;
    InventarioGlobal.Vista[] catalogo;

    public static final class Datos {
        public String idReserva;
        public String codigoProducto;
        public Integer cantidad;
        public String nombre, descripcion, categoria;
        public java.math.BigDecimal precio;
        public String resultado;
        public String motivo;
    }
}
