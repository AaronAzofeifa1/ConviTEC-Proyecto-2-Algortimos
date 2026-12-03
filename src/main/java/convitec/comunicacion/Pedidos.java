package convitec.comunicacion;

import com.convitec.model.Availability;
import com.convitec.model.Branch;
import com.convitec.model.Product;
import com.convitec.order.*;
import com.convitec.service.GlobalInventory;
import com.convitec.service.InventoryService;
import com.rabbitmq.client.Connection;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;

/** Fachada para el backend web. Ejecutar en la máquina y carpeta de datos de la sede del pedido. */
public final class Pedidos {
    private final String sede;
    private final RouteChecker rutas;
    private final String ubicacion;

    public Pedidos(String sede, Rutas mapa) {
        this(sede, mapa.ubicacion(sede), mapa);
    }

    public Pedidos(String sede, String ubicacion, RouteChecker rutas) {
        this.sede = sede;
        this.ubicacion = ubicacion;
        this.rutas = rutas;
    }

    public OrderResult registrarPedido(String[] productos, int[] cantidades, String destino) throws Exception {
        return registrarPedido(null,productos,cantidades,destino);
    }

    public OrderResult registrarPedido(String idSolicitud, String[] productos, int[] cantidades, String destino) throws Exception {
        if (rutas instanceof Rutas) {
            Rutas mapa = (Rutas) rutas;
            try { mapa.seleccionarSede(destino == null ? "" : destino.trim(),sede); }
            catch (IllegalArgumentException ex) { return OrderResult.invalid(ex.getMessage()); }
        }
        try (Connection conexion = PruebaReservas.fabrica().newConnection()) {
            return operar(conexion, true, servicio -> servicio.registerOrder(idSolicitud, productos, cantidades, destino));
        }
    }

    public Order[] listarPendientes() throws Exception {
        return operar(null, false, OrderService::getPendingOrders);
    }

    public Order[] listarHistorialPedidos() throws Exception {
        return operar(null, false, OrderService::getOrderHistory);
    }

    public Reparto iniciarSalida(String fecha,String hora) throws Exception {
        if (!(rutas instanceof Rutas)) throw new IllegalStateException("Se necesita el grafo real");
        return operar(null,false,servicio -> Reparto.iniciar(ArchivoJson.carpeta(sede),(Rutas)rutas,sede,fecha,hora,servicio));
    }

    public Reparto confirmarParada(String fecha,String hora,int numero) throws Exception {
        return operar(null,false,servicio -> Reparto.confirmar(ArchivoJson.carpeta(sede),fecha,hora,numero,servicio));
    }

    public Order[] listarVentas() throws Exception { return Reportes.ventas(listarHistorialPedidos()); }
    public Reportes.Ingreso productoEstrella() throws Exception { return Reportes.estrella(listarVentas()); }
    public Order[] peoresPedidos() throws Exception { return Reportes.peores(listarVentas()); }

    private interface Accion<T> { T aplicar(OrderService servicio) throws Exception; }

    private <T> T operar(Connection conexion, boolean consultarCatalogo, Accion<T> accion) throws Exception {
        Path carpeta = ArchivoJson.carpeta(sede);
        synchronized (Pedidos.class) {
            try (FileChannel canal = abrirBloqueo(carpeta); FileLock bloqueo = canal.lock()) {
                return accion.aplicar(servicio(conexion, carpeta, consultarCatalogo));
            }
        }
    }

    private static FileChannel abrirBloqueo(Path carpeta) throws IOException {
        return FileChannel.open(carpeta.resolve("pedidos.lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE);
    }

    private OrderService servicio(Connection conexion, Path carpeta, boolean consultarCatalogo) throws Exception {
        InventoryService local = new InventoryService();
        GlobalInventory global = new GlobalInventory(sede, local);
        if (consultarCatalogo) {
            Mensaje m = PruebaReservas.mensaje("ConsultarCatalogo", sede, sede);
            for (InventarioGlobal.Vista vista : PruebaReservas.enviar(conexion, m).catalogo) {
                if (vista.version == null) continue;
                for (InventarioGlobal.Articulo a : vista.productos) {
                    Product p = new Product(a.codigo, a.nombre, a.descripcion, a.categoria, a.precio);
                    if (sede.equals(vista.sede)) local.registerProduct(p, a.disponible, vista.version);
                    else global.applyUpdate(vista.sede, new Availability(p, a.disponible, vista.version));
                }
            }
        }
        return new OrderService(new Branch(sede, sede, ubicacion), local, global, rutas,
                new ProveedoresRabbit(conexion, sede), new AlmacenPedidos(carpeta));
    }

    static synchronized void recuperar(Connection conexion, String sede, Path carpeta) throws Exception {
        if (!Files.isDirectory(carpeta.resolve("pedidos"))) return;
        try (FileChannel canal = abrirBloqueo(carpeta); FileLock bloqueo = canal.tryLock()) {
            if (bloqueo == null) return;
            Pedidos pedidos = new Pedidos(sede, sede, (origen, destino) -> false);
            pedidos.servicio(conexion, carpeta, false).resumeUnfinishedOrders();
        }
    }

    static boolean esComando(String comando) {
        switch (comando) {
            case "pedido": case "pedido-id": case "pendientes": case "historial": case "salida":
            case "entregar": case "ventas": case "estrella": case "peores": return true;
            default: return false;
        }
    }

    static void ejecutar(String sede, String[] args) throws Exception {
        Pedidos pedidos = new Pedidos(sede,new Rutas());
        switch (args[0]) {
            case "salida":
                if (args.length != 4) throw new IllegalArgumentException("salida SEDE FECHA HORA");
                System.out.println(pedidos.iniciarSalida(args[2],args[3])); return;
            case "entregar":
                if (args.length != 5) throw new IllegalArgumentException("entregar SEDE FECHA HORA PARADA");
                System.out.println(pedidos.confirmarParada(args[2],args[3],Integer.parseInt(args[4]))); return;
            case "estrella":
                Reportes.Ingreso e=pedidos.productoEstrella();
                System.out.println(e==null?"Sin ventas.":e); return;
            case "peores": case "ventas":
                Order[] ventas=args[0].equals("ventas")?pedidos.listarVentas():pedidos.peoresPedidos();
                for (Order o : ventas) imprimir(o);
                if (ventas.length==0) System.out.println("Sin ventas.");
                return;
            default: break;
        }
        if (args[0].equals("pedido") || args[0].equals("pedido-id")) {
            String clave=null;
            if (args[0].equals("pedido-id") && args.length>=3) {
                clave=args[2];
                args=Arrays.copyOfRange(args,1,args.length);
            }
            if (args.length<5 || (args.length-3)%2!=0)
                throw new IllegalArgumentException("pedido SEDE DESTINO PRODUCTO CANTIDAD ... | pedido-id SEDE ID DESTINO PRODUCTO CANTIDAD ...");
            int n = (args.length - 3) / 2;
            String[] productos = new String[n];
            int[] cantidades = new int[n];
            for (int i = 0; i < n; i++) {
                productos[i] = args[3 + 2*i];
                cantidades[i] = Integer.parseInt(args[4 + 2*i]);
            }
            OrderResult r = pedidos.registrarPedido(clave,productos, cantidades, args[2]);
            System.out.println(r.getMessage());
            if (r.getOrder() != null) imprimir(r.getOrder());
        } else {
            Order[] lista = args[0].equals("historial") ? pedidos.listarHistorialPedidos() : pedidos.listarPendientes();
            for (Order o : lista) imprimir(o);
            if (lista.length == 0) System.out.println("Sin pedidos.");
        }
    }

    private static void imprimir(Order o) {
        System.out.println(o + " | " + o.getTotal() + " CRC");
        if (o.getDeliveredAt() != null) {
            System.out.println("Venta " + o.getDeliveredAt() + " | " + o.getTravelMinutes()+" min");
            for (OrderLine linea : o.getLines()) {
                System.out.printf("  %s x %d a %s CRC = %s CRC%n", linea.getProductCode(),linea.getQuantity(),
                        linea.getUnitPrice(),linea.getSubtotal());
            }
            if (o.getTravelMinutes()>0) {
                System.out.println("Rendimiento: " + o.getTotal().divide(
                        java.math.BigDecimal.valueOf(o.getTravelMinutes()),2,java.math.RoundingMode.HALF_UP)+" CRC/min");
            }
        }
        if (o.getCancelReason() != null) System.out.println(o.getCancelReason());
        for (OrderReservation r : o.getReservations())
            System.out.printf("  %s | %s | %s x %d | %s%n", r.getReservationId(),
                    r.getBranchCode(), r.getProductCode(), r.getQuantity(), r.getStatus());
    }
}
