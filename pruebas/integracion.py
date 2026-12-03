"""Requiere RabbitMQ de pruebas vacío, el classpath Maven y Python 3."""
import concurrent.futures
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile
import time

ROOT = Path(__file__).resolve().parents[1]
if len(sys.argv) != 2:
    sys.exit("Uso: python pruebas/integracion.py ARCHIVO_CLASSPATH")
classpath = str((ROOT / "target/classes").resolve()) + os.pathsep + Path(sys.argv[1]).read_text().strip()
java = ["java", "-Dfile.encoding=UTF-8", "-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8", "-XX:ActiveProcessorCount=2", "-cp", classpath,
        "convitec.comunicacion.PruebaReservas"]
env = os.environ.copy()
data = Path(tempfile.mkdtemp(prefix="convitec-test-"))
env["CONVITEC_DATOS"] = str(data)
env["CONVITEC_ESPACIO"] = data.name
servers = {}
checks = []

def check(label, success):
    if not success:
        raise AssertionError(label)
    checks.append(label)
    print("OK", len(checks), label, flush=True)

def run(*args):
    r = subprocess.run(java + list(args), cwd=ROOT, env=env, capture_output=True,
                       encoding="utf-8", errors="replace", timeout=45)
    if r.returncode:
        raise RuntimeError(r.stdout + r.stderr)
    return r.stdout

def error(label, texto, *args):
    r=subprocess.run(java+list(args),cwd=ROOT,env=env,capture_output=True,
                     encoding="utf-8",errors="replace",timeout=30)
    check(label,r.returncode!=0 and texto in r.stderr)

def start(branch):
    log = data / (branch + ".log")
    with log.open("wb") as output:
        servers[branch] = subprocess.Popen(java + ["sede", branch], cwd=ROOT, env=env,
                                            stdout=output, stderr=output)
    for _ in range(150):
        content = log.read_bytes().decode("utf-8", "replace")
        if branch + " lista." in content:
            return
        if servers[branch].poll() is not None:
            break
        time.sleep(.1)
    raise RuntimeError(log.read_text(errors="replace"))

def stop(branch):
    servers[branch].kill()
    servers[branch].wait(timeout=10)

def saved(branch, number):
    return json.loads((data / branch / "pedidos" / (str(number)+".json")).read_text(encoding="utf-8"))

def catalog(branch, contains):
    for _ in range(12):
        if contains in run("catalogo", branch):
            return True
        time.sleep(.15)
    return False

def run_suite():
    for name in ["LIB","SJO","ALA","LIM"]:
        start(name)
    for dest, origins in [("Heredia","ALA / SJO"),("Cañas","LIB"),("Cartago","SJO"),
                          ("Turrialba","LIM"),("Orotina","ALA")]:
        check("Origen para "+dest, run("origen",dest).strip()==origins)
    check("Cuatro catálogos iniciales",run("catalogo","LIB").count("disponibles=5")==4)
    check("Destino desconocido", "desconocido" in run("pedido","ALA","XYZ","CAFE-01","1"))
    check("Otra sede no puede apropiarse de Heredia","ALA / SJO" in run("pedido","LIB","Heredia","CAFE-01","1"))
    check("Cantidad inválida","greater than zero" in run("pedido","LIB","Cañas","CAFE-01","0"))
    check("Stock insuficiente","CANCELLED" in run("pedido","LIB","Cañas","CAFE-01","51"))
    check("No hay ventas antes de entregar","Sin ventas" in run("ventas","LIB"))
    args=["pedido-id","LIB","WEB-001","Cañas","CAFE-01","6"]
    check("Pedido entre dos sedes",run(*args).count("CONFIRMED")==2)
    check("Reintento de compra devuelve el mismo pedido","Pedido existente LIB-2" in run(*args))
    check("ID reutilizado con otras cantidades","otro pedido" in run(*(args[:-1]+["1"])))
    check("Total de seis cafés","15000 CRC" in run("pendientes","LIB"))
    check("Alta remota","registrada" in run("alta","LIM","A1","PAN","2","Pan","Bollos","Alimentos","800"))
    check("Reposición","registrada" in run("reponer","LIM","R1","PAN","1"))
    run("reponer","LIM","R1","PAN","1")
    check("Reposición repetida cuenta una vez",catalog("LIB","PAN | Pan | 800 CRC | disponibles=3"))
    check("Pedido con dos productos","PENDING_DELIVERY" in run("pedido","ALA","Heredia","PAN","1","CAFE-01","1"))
    check("Segundo pedido a Heredia","PENDING_DELIVERY" in run("pedido","ALA","Heredia","PAN","1"))
    check("Otro destino de la sede","PENDING_DELIVERY" in run("pedido","ALA","Orotina","CAFE-01","1"))
    slot=["ALA","2026-12-03","11:00"]
    trip=run("salida",*slot)
    check("Dos pedidos en parada Heredia","Heredia | 20 min | ALA-1, ALA-2" in trip)
    check("Dijkstra recalcula desde Heredia","Orotina | 75 min" in trip and "95 min" in trip)
    check("Mismo despacho se recupera",trip==run("salida",*slot))
    error("Rechaza saltar la primera parada","fuera de orden","entregar",*slot,"2")
    error("Rechaza horario ajeno","Salidas válidas","salida","ALA","2026-12-03","12:00")
    error("Evita dos recorridos activos","Terminá primero","salida","ALA","2026-12-03","15:00")
    run("entregar",*slot,"1")
    check("Parada confirmada sale de pendientes","ALA-1" not in run("pendientes","ALA"))
    stop("ALA");start("ALA")
    check("Progreso de ruta persiste","ALA-1, ALA-2 | entregada" in run("salida",*slot))
    run("entregar",*slot,"1")
    check("Parada repetida no duplica ventas",run("ventas","ALA").count("[DELIVERED]")==2)
    run("entregar",*slot,"2")
    check("Ruta completada sin pendientes","Sin pedidos" in run("pendientes","ALA"))
    check("Reporte por ingreso total","CAFE-01 | 5000 CRC" in run("estrella","ALA"))
    check("Peor rendimiento por tramo","ALA-3" in run("peores","ALA") and "ALA-2" not in run("peores","ALA"))
    check("Venta mantiene fecha, minutos e importe","75 min" in run("ventas","ALA"))
    check("Sin doble descuento","ALA | CAFE-01 | Café | 2500 CRC | disponibles=2" in run("catalogo","ALA"))
    with concurrent.futures.ThreadPoolExecutor(2) as pool:
        runs=[pool.submit(run,"pedido",branch,"Heredia","PAN","1") for branch in ["ALA","SJO"]]
        outputs=[f.result() for f in runs]
    check("Solo un comprador para la última unidad",sum("PENDING_DELIVERY" in x for x in outputs)==1)
    check("Última unidad ya no disponible",catalog("LIB","PAN | Pan | 800 CRC | disponibles=0"))
    run("alta","LIM","A2","SOLO","3","Otro","Local","Clase","50")
    check("Catálogo previo al cierre",catalog("SJO","SOLO | Otro | 50 CRC | disponibles=3"))
    stop("LIM")
    check("Proveedor desconectado cancela el pedido","CANCELLED" in run("pedido","SJO","Cartago","CAFE-01","1","SOLO","2"))
    stop("SJO");start("LIM");start("SJO")
    for _ in range(180):
        order=saved("SJO",2)
        if all(r["status"]=="RELEASED" for r in order["reservations"]):
            break
        time.sleep(.1)
    check("Reservas locales y remotas liberadas al reiniciar",all(r["status"]=="RELEASED" for r in order["reservations"]))
    check("Disponible recuperado",catalog("SJO","SOLO | Otro | 50 CRC | disponibles=3"))
    check("ID de entrada con otros datos se rechaza","rechazada" in run("reponer","LIM","R1","PAN","4"))
    check("Stock desconocido se rechaza","rechazada" in run("reponer","LIM","R5","XXXX","1"))
    check("Fecha y precio de venta visibles","a 800 CRC" in run("ventas","ALA"))
    run("salida","LIB","2026-12-03","15:00")
    run("entregar","LIB","2026-12-03","15:00","1")
    stop("LIB");start("LIB")
    check("Venta de seis cafés persiste","15000 CRC" in run("ventas","LIB") and "65 min" in run("ventas","LIB"))
    check("Historial conserva el pedido cancelado","LIB-1" in run("historial","LIB"))
    # Interrumpir el cliente mientras espera a un proveedor, tras guardar una reserva local.
    run("alta","LIM","CR1","EXCLUSIVO","2","Prueba","Paquete","Otros","100")
    check("Producto remoto para la prueba de caída",catalog("ALA","EXCLUSIVO | Prueba | 100 CRC | disponibles=2"))
    stop("LIM")
    path=data/"ALA"/"pedidos"
    numeracion=max(int(f.stem) for f in path.glob("*.json"))+1
    comprador=subprocess.Popen(java+["pedido-id","ALA","CORTE","Heredia","CAFE-01","1","EXCLUSIVO","1"],
                              cwd=ROOT,env=env,stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL)
    try:
        for _ in range(150):
            try:
                parcial=saved("ALA",numeracion)
                if parcial["status"]=="VERIFYING" and parcial["reservations"][0]["status"]=="RESERVED":
                    break
            except FileNotFoundError:
                pass
            time.sleep(.025)
        else:
            raise AssertionError("El cliente no llegó a la ventana de interrupción")
        stop("ALA")
    finally:
        comprador.kill()
        comprador.wait()
    start("LIM")
    start("ALA")
    for _ in range(180):
        parcial=saved("ALA",numeracion)
        if parcial["status"]=="CANCELLED" and all(r["status"]=="RELEASED" for r in parcial["reservations"]):
            break
        time.sleep(.1)
    check("Pedido interrumpido se cancela tras reiniciar",parcial["status"]=="CANCELLED")
    check("Caída a mitad del pedido libera ambas reservas",all(r["status"]=="RELEASED" for r in parcial["reservations"]))
    check("Reintento tras caída recupera el mismo pedido","CANCELLED" in run("pedido-id","ALA","CORTE","Heredia","CAFE-01","1","EXCLUSIVO","1")
          and not (path/(str(numeracion+1)+".json")).exists())
    # Reconstruir el punto de caída entre la escritura de ventas y el avance de parada.
    stop("LIB")
    archivo=data/"LIB"/"recorrido-2026-12-03-15.json"
    estado=json.loads(archivo.read_text(encoding="utf-8"))
    estado["siguiente"]=0
    archivo.write_text(json.dumps(estado),encoding="utf-8")
    start("LIB")
    run("entregar","LIB","2026-12-03","15:00","1")
    check("Recuperación tras venta guardada y parada pendiente",run("ventas","LIB").count("[DELIVERED]")==1)
    check("La reparación conserva el total",run("estrella","LIB").strip()=="CAFE-01 | 15000 CRC")
    print("TOTAL:",len(checks),"comprobaciones. Datos de la prueba:",data)
try:
    run_suite()
finally:
    for proc in servers.values():
        if proc.poll() is None:
            proc.kill()
        proc.wait()
