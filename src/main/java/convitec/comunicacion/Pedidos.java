package convitec.comunicacion;

import com.convitec.model.Availability;
import com.convitec.model.Branch;
import com.convitec.model.Product;
import com.convitec.order.*;
import grafo.DeliveryRoute;
import grafo.DeliveryService;
import grafo.Graph;
import grafo.GraphLoader;
import grafo.GraphRouteChecker;
import grafo.SedeFinder;
import grafo.SedeLocations;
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

    public Pedidos(String sede, String ubicacion, RouteChecker rutas) {
        this.sede = sede;
        this.ubicacion = ubicacion;
        this.rutas = rutas;
    }

    public OrderResult registrarPedido(String[] productos, int[] cantidades, String destino) throws Exception {
        try (Connection conexion = PruebaReservas.fabrica().newConnection()) {
            return operar(conexion, true, servicio -> servicio.registerOrder(productos, cantidades, destino));
        }
    }

    public Order[] listarPendientes() throws Exception {
        return operar(null, false, OrderService::getPendingOrders);
    }

    public Order[] listarHistorialPedidos() throws Exception {
        return operar(null, false, OrderService::getOrderHistory);
    }

    /** Marca un pedido aceptado como entregado (todas sus unidades deben estar confirmadas). */
    public void marcarEntregado(String idPedido) throws Exception {
        operar(null, false, servicio -> {
            servicio.markDelivered(idPedido);
            return null;
        });
    }

    private interface Accion<T> { T aplicar(OrderService servicio); }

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
        return comando.equals("pedido") || comando.equals("pendientes") || comando.equals("historial")
                || comando.equals("entregas") || comando.equals("entregado");
    }

    static void ejecutar(String sede, String[] args) throws Exception {
        Graph grafo = GraphLoader.fromJson("rutas.json");
        String ubicacion = SedeLocations.locationOf(sede);
        Pedidos pedidos = new Pedidos(sede, ubicacion, new GraphRouteChecker(grafo));
        if (args[0].equals("pedido")) {
            if (args.length < 5 || (args.length - 3) % 2 != 0)
                throw new IllegalArgumentException("pedido SEDE DESTINO PRODUCTO CANTIDAD [PRODUCTO CANTIDAD ...]");
            int n = (args.length - 3) / 2;
            String[] productos = new String[n];
            int[] cantidades = new int[n];
            for (int i = 0; i < n; i++) {
                productos[i] = args[3 + 2*i];
                cantidades[i] = Integer.parseInt(args[4 + 2*i]);
            }
            SedeFinder.requireNearest(grafo, ubicacion, args[2]);
            OrderResult r = pedidos.registrarPedido(productos, cantidades, args[2]);
            System.out.println(r.getMessage());
            if (r.getOrder() != null) imprimir(r.getOrder());
        } else if (args[0].equals("entregado")) {
            if (args.length != 3)
                throw new IllegalArgumentException("entregado SEDE ID_PEDIDO");
            pedidos.marcarEntregado(args[2]);
            System.out.println("Pedido " + args[2] + " marcado como entregado.");
        } else if (args[0].equals("entregas")) {
            DeliveryRoute ruta = new DeliveryService(grafo).planDeliveries(ubicacion, pedidos.listarPendientes());
            System.out.println(ruta);
        } else {
            Order[] lista = args[0].equals("historial") ? pedidos.listarHistorialPedidos() : pedidos.listarPendientes();
            for (Order o : lista) imprimir(o);
            if (lista.length == 0) System.out.println("Sin pedidos.");
        }
    }

    private static void imprimir(Order o) {
        System.out.println(o + " | " + o.getTotal() + " CRC");
        if (o.getCancelReason() != null) System.out.println(o.getCancelReason());
        for (OrderReservation r : o.getReservations())
            System.out.printf("  %s | %s | %s x %d | %s%n", r.getReservationId(),
                    r.getBranchCode(), r.getProductCode(), r.getQuantity(), r.getStatus());
    }
}