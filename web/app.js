async function saludar() {
    const respuesta = await fetch("/api/hola");
    const datos = await respuesta.json();
    document.getElementById("mensaje").textContent = datos.mensaje;
}
document.querySelectorAll(".menu nav a").forEach(enlace => {
    enlace.addEventListener("click", evento => {
        evento.preventDefault();
        document.querySelectorAll(".menu nav a").forEach(a => a.classList.remove("activo"));
        document.querySelectorAll(".seccion").forEach(s => s.classList.remove("visible"));
        enlace.classList.add("activo");
        document.getElementById(enlace.dataset.seccion).classList.add("visible");
    });
});
async function cargarInventario() {
    const respuesta = await fetch("/api/inventario");
    const productos = await respuesta.json();
    const tbody = document.getElementById("tabla-inventario");
    tbody.innerHTML = "";
    productos.forEach(p => {
        tbody.innerHTML += `<tr>
      <td>${p.codigo}</td>
      <td>${p.nombre}</td>
      <td>₡${p.precio}</td>
      <td>${p.cantidad}</td>
    </tr>`;
    });
}

cargarInventario();

async function cargarSede() {
    const r = await fetch("/api/sede");
    const datos = await r.json();
    document.getElementById("nombre-sede").textContent = "Sede " + datos.nombre;
}
cargarSede();

async function cargarCatalogo() {
    const r = await fetch("/api/catalogo");
    const productos = await r.json();
    const tbody = document.getElementById("tabla-catalogo");
    tbody.innerHTML = "";
    productos.forEach(p => {
        let celdasSedes = "";
        p.sedes.forEach(cant => {
            const clase = cant === 0 ? "agotado" : "";
            celdasSedes += `<td class="${clase}">${cant}</td>`;
        });
        tbody.innerHTML += `<tr>
  <td>${p.codigo}</td>
  <td>${p.nombre}<br><small class="desc">${p.descripcion}</small></td>
  <td>${p.categoria}</td>
  <td>₡${p.precio}</td>
  ${celdasSedes}
</tr>`;
    });
}
cargarCatalogo();

let catalogo = [];
let pedido = [];

async function llenarProductos() {
    const r = await fetch("/api/catalogo");
    catalogo = await r.json();
    const sel = document.getElementById("sel-producto");
    catalogo.forEach((p, i) => {
        sel.innerHTML += `<option value="${i}">${p.nombre} — ₡${p.precio}</option>`;
    });
}

function agregarAlPedido() {
    const i = document.getElementById("sel-producto").value;
    const cant = parseInt(document.getElementById("inp-cantidad").value);
    const producto = catalogo[i];
    const aviso = document.getElementById("resultado-pedido");

    if (!cant || cant < 1) {
        aviso.className = "aviso error";
        aviso.textContent = "⚠️ La cantidad debe ser mayor a 0.";
        return;
    }

    // Stock total = suma de las 4 sedes
    let stockTotal = 0;
    producto.sedes.forEach(c => stockTotal += c);

    // Lo que ya está en el carrito de este mismo producto
    let enCarrito = 0;
    pedido.forEach(item => {
        if (item.producto.codigo === producto.codigo) enCarrito += item.cantidad;
    });

    if (enCarrito + cant > stockTotal) {
        aviso.className = "aviso error";
        aviso.textContent = `⚠️ Solo hay ${stockTotal} unidades de ${producto.nombre} entre todas las sedes` +
            (enCarrito > 0 ? ` y ya tenés ${enCarrito} en el carrito.` : ".");
        return;
    }

    aviso.className = "";
    aviso.textContent = "";
    // Si ya está en el carrito, solo suma la cantidad
    let encontrado = false;
    pedido.forEach(item => {
        if (item.producto.codigo === producto.codigo) {
            item.cantidad += cant;
            encontrado = true;
        }
    });
    if (!encontrado) pedido.push({ producto: producto, cantidad: cant });
    dibujarPedido();
}

function dibujarPedido() {
    const tbody = document.getElementById("tabla-pedido");
    tbody.innerHTML = "";
    let total = 0;
    pedido.forEach(item => {
        const sub = item.producto.precio * item.cantidad;
        total += sub;
        tbody.innerHTML += `<tr><td>${item.producto.nombre}</td><td>${item.cantidad}</td><td>₡${sub}</td></tr>`;
    });
    document.getElementById("total-pedido").textContent = total;
}

async function confirmarPedido() {
    const aviso = document.getElementById("resultado-pedido");

    if (pedido.length === 0) {
        aviso.className = "aviso error";
        aviso.textContent = "⚠️ Agregá al menos un producto antes de confirmar.";
        return;
    }

    const destino = document.getElementById("sel-destino").value;
    // Armamos el detalle y el total para que el servidor los guarde
    let detalle = "";
    let total = 0;
    pedido.forEach(item => {
        detalle += `${item.cantidad} × ${item.producto.nombre}, `;
        total += item.producto.precio * item.cantidad;
    });
    detalle = detalle.slice(0, -2);

    const r = await fetch("/api/pedidos", {
        method: "POST",
        body: new URLSearchParams({ destino: destino, detalle: detalle, total: total })
    });
    const res = await r.json();

    aviso.className = res.aceptado ? "aviso exito" : "aviso error";
    aviso.textContent = (res.aceptado ? "✅ " : "❌ ") + res.mensaje;

    if (res.aceptado) {
        aviso.textContent += " Pediste: " + detalle + ".";
        pedido = [];
        dibujarPedido();
        cargarPendientes();
    }
}
llenarProductos();

// ===== Pedidos pendientes =====
async function cargarPendientes() {
    const respuesta = await fetch("/api/pendientes");
    const pendientes = await respuesta.json();
    const tabla = document.getElementById("tabla-pendientes");
    tabla.innerHTML = "";
    if (pendientes.length === 0) {
        tabla.innerHTML = "<tr><td colspan='5'>No hay pedidos pendientes</td></tr>";
        return;
    }
    pendientes.forEach(p => {
        tabla.innerHTML += `<tr><td>${p.numero}</td><td>${p.fecha}</td><td>${p.detalle}</td><td>${p.destino}</td><td>₡${p.total}</td></tr>`;
    });
}
cargarPendientes();
