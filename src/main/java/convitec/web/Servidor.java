package convitec.web;

import com.google.gson.*;
import com.sun.net.httpserver.*;
import com.convitec.order.*;
import convitec.comunicacion.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.Executors;

public final class Servidor {
    private static final Gson JSON = new GsonBuilder().serializeNulls().create();
    private final String sede;
    private final Rutas rutas;
    private final Pedidos pedidos;

    private Servidor(String sede) throws IOException {
        this.sede = sede;
        rutas = new Rutas();
        pedidos = new Pedidos(sede, rutas);
    }

    public static void main(String[] args) throws Exception {
        String codigo = args[0];
        Servidor web = new Servidor(codigo);
        HttpServer http = HttpServer.create(new InetSocketAddress("127.0.0.1", Integer.parseInt(args[1])), 0);
        http.createContext("/", web::atender);
        http.setExecutor(Executors.newFixedThreadPool(5));
        http.start();
        try {
            PruebaReservas.main(new String[]{"sede", codigo});
        } finally {
            http.stop(0);
            System.exit(1);
        }
    }

    private void atender(HttpExchange x) throws IOException {
        try {
            String ruta = x.getRequestURI().getPath();
            if (!ruta.startsWith("/api/")) {
                String archivo;
                switch (ruta) {
                    case "/": archivo="index.html"; break;
                    case "/estilos.css": archivo="estilos.css"; break;
                    case "/app.js": archivo="app.js"; break;
                    default: responder(x, 404, "text/plain", new byte[0]); return;
                }
                try (InputStream in = Servidor.class.getResourceAsStream("/web/" + archivo)) {
                    String tipo=archivo.endsWith(".css")?"text/css":archivo.endsWith(".js")?"text/javascript":"text/html";
                    responder(x,200,tipo,in.readAllBytes());
                }
                return;
            }
            boolean escritura = ruta.equals("/api/pedidos") || ruta.equals("/api/reponer") ||
                    ruta.equals("/api/alta") || ruta.equals("/api/salida") || ruta.equals("/api/entregar");
            if (!(escritura ? "POST" : "GET").equals(x.getRequestMethod())) {
                json(x,405,Map.of("mensaje","Método incorrecto")); return;
            }
            JsonObject datos = new JsonObject();
            if (escritura) {
                if (!"application/json".equalsIgnoreCase(x.getRequestHeaders().getFirst("Content-Type"))) {
                    json(x,415,Map.of("mensaje","Se requiere JSON")); return;
                }
                byte[] body=x.getRequestBody().readNBytes(65537);
                if (body.length>65536) {json(x,413,Map.of("mensaje","Solicitud demasiado larga"));return;}
                datos=JsonParser.parseString(new String(body,StandardCharsets.UTF_8)).getAsJsonObject();
            }
            json(x,200,operacion(ruta,datos));
        } catch (IllegalArgumentException | IllegalStateException | JsonParseException ex) {
            json(x,400,Map.of("mensaje",String.valueOf(ex.getMessage())));
        } catch (Exception ex) {
            ex.printStackTrace();
            json(x,503,Map.of("mensaje","No se pudo completar la operación. Verificá que la sede y RabbitMQ estén activos."));
        } finally { x.close(); }
    }

    private Object operacion(String ruta,JsonObject d) throws Exception {
        switch (ruta) {
            case "/api/sede": return Map.of("codigo",sede,"destinos",rutas.destinosDe(sede));
            case "/api/catalogo": return Catalogo.consultar(sede);
            case "/api/reponer": case "/api/alta": {
                String id=texto(d,"id"), codigo=texto(d,"codigo");
                int cantidad=d.get("cantidad").getAsBigDecimal().intValueExact();
                Mensaje r=ruta.endsWith("alta") ? Catalogo.alta(sede,id,codigo,cantidad,texto(d,"nombre"),
                        texto(d,"descripcion"),texto(d,"categoria"),d.get("precio").getAsBigDecimal())
                        : Catalogo.reponer(sede,id,codigo,cantidad);
                return Map.of("ok","registrada".equals(r.payload.resultado),"mensaje",
                        r.payload.motivo==null?r.payload.resultado:r.payload.motivo);
            }
            case "/api/pedidos": {
                JsonArray lineas=d.getAsJsonArray("lineas");
                String[] codigos=new String[lineas.size()];
                int[] cantidades=new int[codigos.length];
                for(int i=0;i<codigos.length;i++){
                    JsonObject linea=lineas.get(i).getAsJsonObject();
                    codigos[i]=texto(linea,"codigo");
                    cantidades[i]=linea.get("cantidad").getAsBigDecimal().intValueExact();
                }
                OrderResult r=pedidos.registrarPedido(texto(d,"id"),codigos,cantidades,texto(d,"destino"));
                return Map.of("aceptado",r.isAccepted(),"mensaje",r.getMessage(),
                        "pedido",r.getOrder()==null?"":r.getOrder().getId());
            }
            case "/api/pendientes": return filas(pedidos.listarPendientes());
            case "/api/historial": return filas(pedidos.listarHistorialPedidos());
            case "/api/ventas": return filas(pedidos.listarVentas());
            case "/api/estadisticas": {
                JsonObject r=new JsonObject();
                r.add("estrella",JSON.toJsonTree(pedidos.productoEstrella()));
                r.add("peores",filas(pedidos.peoresPedidos())); return r;
            }
            case "/api/salida": return pedidos.iniciarSalida(texto(d,"fecha"),texto(d,"hora"));
            case "/api/entregar": return pedidos.confirmarParada(texto(d,"fecha"),texto(d,"hora"),d.get("numero").getAsInt());
            default: throw new IllegalArgumentException("Operación desconocida");
        }
    }

    private static String texto(JsonObject d,String campo) {
        if (!d.has(campo) || !d.get(campo).isJsonPrimitive() || d.get(campo).getAsString().isBlank())
            throw new IllegalArgumentException("Falta "+campo);
        return d.get(campo).getAsString().trim();
    }

    private static JsonArray filas(Order[] ordenes) {
        JsonArray lista=new JsonArray();
        for (Order o:ordenes) {
            JsonObject fila=new JsonObject();
            fila.addProperty("numero",o.getId());
            fila.addProperty("fecha",o.getCreatedAt().toString());
            fila.addProperty("entrega",o.getDeliveredAt()==null?null:o.getDeliveredAt().toString());
            fila.addProperty("minutos",o.getTravelMinutes());
            fila.addProperty("destino",o.getDestination());
            fila.addProperty("estado",o.getStatus().name());
            fila.addProperty("motivo",o.getCancelReason());
            fila.addProperty("total",o.getTotal());
            fila.add("lineas",JSON.toJsonTree(o.getLines()));
            lista.add(fila);
        }
        return lista;
    }

    private static void json(HttpExchange x,int estado,Object valor) throws IOException {
        responder(x,estado,"application/json",JSON.toJson(valor).getBytes(StandardCharsets.UTF_8));
    }

    private static void responder(HttpExchange x,int estado,String tipo,byte[] bytes) throws IOException {
        x.getResponseHeaders().set("Content-Type",tipo+"; charset=utf-8");
        x.getResponseHeaders().set("Cache-Control","no-store");
        x.sendResponseHeaders(estado,bytes.length);
        x.getResponseBody().write(bytes);
    }
}
