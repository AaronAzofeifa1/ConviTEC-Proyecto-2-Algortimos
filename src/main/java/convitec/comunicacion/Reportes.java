package convitec.comunicacion;

import com.convitec.order.*;
import com.convitec.structures.AvlTree;
import java.math.BigDecimal;
import java.util.Arrays;

public final class Reportes {
    public static final class Ingreso {
        public final String producto;
        public BigDecimal monto = BigDecimal.ZERO;
        Ingreso(String producto) { this.producto=producto; }
        public String toString() { return producto+" | "+monto+" CRC"; }
    }

    static Order[] ventas(Order[] historial) {
        int n=0;
        for (Order o : historial) if (o.getStatus()==OrderStatus.DELIVERED) historial[n++]=o;
        return Arrays.copyOf(historial,n);
    }

    static Ingreso estrella(Order[] ventas) {
        AvlTree<String,Ingreso> ingresos=new AvlTree<>();
        for (Order venta : ventas) for (OrderLine linea : venta.getLines()) {
            String codigo=linea.getProductCode();
            Ingreso i=ingresos.find(codigo);
            if (i==null) {
                i=new Ingreso(codigo);
                ingresos.insert(codigo,i);
            }
            i.monto=i.monto.add(linea.getSubtotal());
        }
        Ingreso[] mejor={null};
        ingresos.forEachInOrder(i -> {
            if (mejor[0]==null || i.monto.compareTo(mejor[0].monto)>0) mejor[0]=i;
        });
        return mejor[0];
    }

    /** Solo los empatados con el rendimiento mínimo. Compara razones sin redondear. */
    static Order[] peores(Order[] ventas) {
        int n=0;
        Order peor=null;
        Order[] resultado=new Order[ventas.length];
        for (Order o : ventas) {
            if (o.getTravelMinutes()<=0) continue;
            int cmp=peor==null ? -1 : o.getTotal().multiply(BigDecimal.valueOf(peor.getTravelMinutes()))
                    .compareTo(peor.getTotal().multiply(BigDecimal.valueOf(o.getTravelMinutes())));
            if (cmp<0) { peor=o; n=0; }
            if (cmp<=0) resultado[n++]=o;
        }
        return Arrays.copyOf(resultado,n);
    }
}
