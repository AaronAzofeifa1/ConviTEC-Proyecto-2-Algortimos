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