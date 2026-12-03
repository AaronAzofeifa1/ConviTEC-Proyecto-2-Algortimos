const $ = id => document.getElementById(id);
const sedes = {LIB:"Liberia", ALA:"Alajuela", SJO:"San José", LIM:"Limón"};
const estados = {PENDING_DELIVERY:"Pendiente de entrega", DELIVERED:"Entregado", CANCELLED:"Cancelado", VERIFYING:"Verificando"};
const dinero = n => "₡" + Number(n).toLocaleString("es-CR");
const fechaLocal = iso => new Date(iso).toLocaleString("es-CR");
let sede, productos = [], carrito = [], recorrido;
let cargando = false;
const claves = new Map();
const operaciones = new Set();

async function api(ruta, datos) {
    const r = await fetch("/api/" + ruta, datos ? {method:"POST",headers:{"Content-Type":"application/json"},body:JSON.stringify(datos)} : {});
    const valor = await r.json();
    if (!r.ok) throw new Error(valor.mensaje || "No se pudo completar la operación");
    return valor;
}
function aviso(id,texto,ok) {
    $(id).className = "aviso " + (ok ? "exito":"error");
    $(id).textContent = texto;
}
async function accion(nombre, fn) {
    if (operaciones.has(nombre)) return;
    operaciones.add(nombre);
    try { $("error").textContent=""; await fn(); }
    catch (e) { aviso("error",e.message,false); }
    finally { operaciones.delete(nombre); }
}
// Una respuesta perdida se puede reintentar conservando el identificador.
async function guardar(ruta,datos) {
    const clave = JSON.stringify([ruta,datos]);
    if (!claves.has(clave)) claves.set(clave,crypto.randomUUID());
    const r = await api(ruta,{...datos,id:claves.get(clave)});
    claves.delete(clave);
    return r;
}
function fila(tabla,valores) {
    const tr = $(tabla).insertRow();
    valores.forEach(valor => {tr.insertCell().textContent=valor;});
}
function tabla(id,filas,vacio,columnas) {
    $(id).replaceChildren();
    filas.forEach(valores=>fila(id,valores));
    if (!filas.length) {
        const celda=$(id).insertRow().insertCell();
        celda.colSpan=columnas; celda.textContent=vacio;
    }
}
function opciones(id,pares) {
    const select=$(id), previo=select.value;
    select.replaceChildren(...pares.map(([valor,nombre])=>new Option(nombre,valor)));
    if (pares.some(([valor])=>valor===previo)) select.value=previo;
}
async function inventarios() {
    if (cargando || !sede) return;
    cargando=true;
    try {
        const vistas=await api("catalogo"), global=new Map();
        const local=vistas.find(v=>v.sede===sede)?.productos || [];
        for (const v of vistas) for (const a of v.productos || []) {
            if (!global.has(a.codigo)) global.set(a.codigo,{...a,stock:{}});
            global.get(a.codigo).stock[v.sede]=a.disponible;
        }
        productos=[...global.values()];
        opciones("sel-inventario",local.map(p=>[p.codigo,p.codigo+" — "+p.nombre]));
        opciones("sel-producto",productos.map(p=>[p.codigo,p.nombre+" — "+dinero(p.precio)]));
        tabla("tabla-inventario", local.map(p=>[p.codigo,p.nombre,dinero(p.precio),p.disponible]),"Inventario vacío",4);
        tabla("tabla-catalogo",productos.map(p=>[p.codigo,p.nombre+" · "+p.descripcion,p.categoria,dinero(p.precio),
            ...Object.keys(sedes).map(c=>vistas.some(v=>v.sede===c && v.version!=null)?p.stock[c]||0:"…")]),"Catálogo vacío",8);
    } finally { cargando=false; }
}
function agregarAlPedido() {
    const p=productos.find(p=>p.codigo===$("sel-producto").value), cantidad=Number($("inp-cantidad").value);
    if (!p || !Number.isSafeInteger(cantidad) || cantidad<1) return aviso("resultado-pedido","Elegí un producto y una cantidad entera positiva.",false);
    const linea=carrito.find(l=>l.codigo===p.codigo);
    if (cantidad+(linea?.cantidad||0)>Object.values(p.stock).reduce((a,b)=>a+b,0)) return aviso("resultado-pedido","La cantidad supera la disponibilidad global.",false);
    if (linea) linea.cantidad+=cantidad;
    else carrito.push({codigo:p.codigo,nombre:p.nombre,precio:p.precio,cantidad});
    $("resultado-pedido").textContent=""; dibujarPedido();
}
function dibujarPedido() {
    tabla("tabla-pedido",carrito.map(l=>[l.nombre,l.cantidad,dinero(l.precio*l.cantidad)]),"Carrito vacío",3);
    $("total-pedido").textContent=carrito.reduce((s,l)=>s+l.precio*l.cantidad,0).toLocaleString("es-CR");
}
function confirmarPedido() { return accion("pedido",async()=>{
    if(!carrito.length) return aviso("resultado-pedido","Agregá al menos un producto.",false);
    const r=await guardar("pedidos",{destino:$("sel-destino").value,lineas:carrito.map(({codigo,cantidad})=>({codigo,cantidad}))});
    aviso("resultado-pedido",(r.pedido?r.pedido+" · ":"")+(r.aceptado?"Pedido aceptado y pendiente de entrega.":r.mensaje),r.aceptado);
    if(r.aceptado){carrito=[];dibujarPedido();}
    await inventarios();
});}
function agregarUnidades(){return accion("inventario",async()=>{
    const r=await guardar("reponer",{codigo:$("sel-inventario").value,cantidad:Number($("inp-unidades").value)});
    aviso("resultado-inventario",r.ok?"Unidades agregadas.":r.mensaje,r.ok); await inventarios();
});}
$("alta").onsubmit=e=>{ e.preventDefault();accion("alta",async()=>{
    const d=Object.fromEntries(new FormData($("alta")));
    const r=await guardar("alta",d);aviso("resultado-inventario",r.ok?"Producto registrado.":r.mensaje,r.ok);
    if(r.ok)$("alta").reset(); await inventarios();
});};
const detalle=p=>p.lineas.map(l=>l.quantity+" × "+l.productName+" ("+dinero(l.unitPrice)+")").join(", ");
async function lista(tipo) {
    const pedidos=await api(tipo);
    if(tipo==="ventas"){
        tabla("tabla-ventas",pedidos.map(p=>[p.numero,fechaLocal(p.entrega),detalle(p),dinero(p.total)]),"Todavía no hay ventas",4);
        $("ingresos").textContent=pedidos.reduce((s,p)=>s+p.total,0).toLocaleString("es-CR");return;
    }
    tabla("tabla-"+tipo,pedidos.map(p=>{const fila=[p.numero,fechaLocal(p.fecha),detalle(p),p.destino,dinero(p.total)];
        if(tipo==="historial") fila.push((estados[p.estado]||p.estado)+(p.motivo?" · "+p.motivo:""));return fila;
    }),"Sin pedidos",tipo==="historial"?6:5);
}
function cargarPendientes(){return accion("pendientes",()=>lista("pendientes"));}
function cargarHistorial(){return accion("historial",()=>lista("historial"));}
function cargarVentas(){return accion("ventas",()=>lista("ventas"));}
function cargarEstadisticas(){return accion("estadisticas",async()=>{
    const r=await api("estadisticas");
    $("producto-estrella").textContent=r.estrella?r.estrella.producto+" · "+dinero(r.estrella.monto)+" en ventas":"Todavía no hay ventas.";
    tabla("tabla-peores",r.peores.map(p=>[p.numero,fechaLocal(p.entrega),dinero(p.total),p.minutos+" min",dinero(p.total/p.minutos)+" / min"]),"Sin pedidos entregados",5);
});}
function mostrarRecorrido(r) {
    recorrido=r;
    $("ruta").textContent=r?"Salida "+r.hora+" · "+r.minutosTotales+" min en total":"";
    $("paradas").replaceChildren();
    for(const [i,p] of (r?.paradas||[]).entries()){
        const li=document.createElement("li");li.textContent=p.destino+" · "+p.minutos+" min · "+p.camino+" · "+p.pedidos.join(", ")+(i<r.siguiente?" · entregada":"");
        $("paradas").append(li);
    }
    $("entregar").hidden=!r || r.siguiente>=r.paradas.length;
}
$("hora").onchange=$("fecha").onchange=()=>mostrarRecorrido(null);
function iniciarSalida(){return accion("ruta",async()=>mostrarRecorrido(await api("salida",{fecha:$("fecha").value,hora:$("hora").value})));}
function confirmarParada(){return accion("ruta",async()=>{
    if(!recorrido)return;
    mostrarRecorrido(await api("entregar",{fecha:recorrido.fecha,hora:recorrido.hora,numero:recorrido.siguiente+1}));
    await lista("pendientes");
});}
const secciones={inventario:inventarios,catalogo:inventarios,pedido:inventarios,pendientes:cargarPendientes,historial:cargarHistorial,ventas:cargarVentas,estadisticas:cargarEstadisticas};
document.querySelectorAll(".menu nav a").forEach(a=>a.onclick=e=>{
    e.preventDefault();
    document.querySelector(".menu nav .activo").classList.remove("activo");
    document.querySelector(".seccion.visible").classList.remove("visible");
    a.classList.add("activo");$(a.dataset.seccion).classList.add("visible");
    accion("navegar",secciones[a.dataset.seccion]);
});
accion("inicio",async()=>{
    const s=await api("sede");sede=s.codigo;
    $("nombre-sede").textContent="Sede "+sedes[sede];document.title="ConviTEC · "+sedes[sede];
    opciones("sel-destino",s.destinos.map(d=>[d,d]));
    const hoy=new Date();hoy.setMinutes(hoy.getMinutes()-hoy.getTimezoneOffset());$("fecha").value=hoy.toISOString().slice(0,10);
    dibujarPedido();await inventarios();
});
setInterval(()=>{if(!document.hidden && ["catalogo","inventario","pedido"].includes(document.querySelector(".seccion.visible").id)) accion("refrescar",inventarios);},4000);
