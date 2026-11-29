async function saludar() {
    const respuesta = await fetch("/api/hola");
    const datos = await respuesta.json();
    document.getElementById("mensaje").textContent = datos.mensaje;
}