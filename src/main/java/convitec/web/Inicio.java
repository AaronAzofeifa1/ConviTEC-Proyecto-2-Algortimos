package convitec.web;

import java.awt.Desktop;
import java.net.URI;
import java.net.http.*;
import java.nio.file.Path;
import java.time.Duration;
import com.google.gson.*;

/** Inicia cuatro JVM independientes y espera la sincronización de sus cuatro catálogos. */
public final class Inicio {
    public static void main(String[] args) throws Exception {
        String[] sedes={"SJO","ALA","LIB","LIM"};
        Process[] procesos=new Process[4];
        Runtime.getRuntime().addShutdownHook(new Thread(()->{
            for(Process p:procesos) if(p!=null)p.destroy();
        }));
        String java=Path.of(System.getProperty("java.home"),"bin",
                System.getProperty("os.name").startsWith("Windows")?"java.exe":"java").toString();
        for(int i=0;i<4;i++) {
            procesos[i]=new ProcessBuilder(java,"-XX:ActiveProcessorCount=2","-cp",System.getProperty("java.class.path"),
                    Servidor.class.getName(),sedes[i],String.valueOf(8080+i)).inheritIO().start();
        }
        HttpClient cliente=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
        for(int i=0;i<4;i++) {
            URI base=URI.create("http://127.0.0.1:"+(8080+i));
            boolean lista=false;
            for(int intento=0; intento<45 && !lista; intento++) {
                for(Process p:procesos) if(!p.isAlive())throw new IllegalStateException("Una sede se detuvo. Revisá el error de arriba y los puertos 8080 a 8083.");
                try {
                    HttpRequest req=HttpRequest.newBuilder(base.resolve("/api/catalogo")).timeout(Duration.ofSeconds(2)).build();
                    HttpResponse<String> res=cliente.send(req,HttpResponse.BodyHandlers.ofString());
                    if(res.statusCode()==200) {
                        JsonArray vistas=JsonParser.parseString(res.body()).getAsJsonArray();
                        lista=vistas.size()==4;
                        for(JsonElement v:vistas)lista &= !v.getAsJsonObject().get("version").isJsonNull();
                    }
                } catch(java.io.IOException ex) { /* El servidor todavía está iniciando. */ }
                if(!lista)Thread.sleep(700);
            }
            if(!lista)throw new IllegalStateException("No se conectaron las cuatro sedes. Verificá el servicio RabbitMQ.");
        }
        for(int i=0;i<4;i++){
            URI direccion=URI.create("http://localhost:"+(8080+i)+"/");
            System.out.println(sedes[i]+"  "+direccion);
            if(Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                try {Desktop.getDesktop().browse(direccion);} catch(java.io.IOException ex){System.out.println("Abrí la dirección en el navegador.");}
            }
        }
        System.out.println("Cuatro sedes listas. Ctrl+C para cerrar.");
        while(true){for(Process p:procesos)if(!p.isAlive())throw new IllegalStateException("Una sede se cerró.");Thread.sleep(1000);}
    }
}
