#!/usr/bin/env python3
"""Microservicio mock para la demo del Grupo 10.

Sirve el JSON que el MS Reportes espera de cada fuente (ver CatalogoConsultasHttp y
LectorResumen en el codigo fuente). Un contenedor por fuente, para poder apagar una
sola y mostrar el Circuit Breaker en vivo.

Variables de entorno:
  FUENTE   una de: vehiculos, asignaciones, mantenimiento, telemetria,
           notificaciones, incidentes, combustible
  PUERTO   puerto HTTP (por defecto 8080)
"""
import json
import os
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import urlparse, parse_qs

FUENTE = os.environ.get("FUENTE", "")
PUERTO = int(os.environ.get("PUERTO", "8080"))

# ---------------------------------------------------------------------------
# Respuestas de ejemplo. Los nombres siguen los alias de reporting.resumen.fuentes
# y los contratos que ya usan los KPIs (estado actual por HTTP).
# ---------------------------------------------------------------------------
VEHICULOS = {
    "summary": {
        "total": 48,
        "por_estado": {
            "ACTIVO": 36,
            "BLOQUEADO": 4,
            "EN_MANTENIMIENTO": 5,
            "INACTIVO_DOCUMENTOS": 2,
            "DADO_DE_BAJA": 1,
        },
    }
}

ASIGNACIONES = {
    "summary": {"por_estado": {"EN_CURSO": 12, "PENDIENTE": 5}}
}

MANTENIMIENTO = {
    "summary": {
        "by_status": {"PROGRAMADO_PENDIENTE": 6, "EN_PROCESO": 2},
        "by_type": {"PREVENTIVO": 9, "CORRECTIVO": 4},
        "avg_repair_hours": 5.4,
    }
}

# GET /route se consulta dos veces (resumen y estado=EN_CURSO): el mismo cuerpo
# sirve para las dos (summary para la una, total numerico para la otra).
TELEMETRIA = {
    "summary": {"distancia_total_km": 1284.5, "rutas_en_curso": 3},
    "total": 3,
    "contenido": [],
}

NOTIFICACIONES_ESTADO = {
    "critical_alerts_pending": 3,
    "by_severity": {"INFO": 14, "WARNING": 7, "CRITICAL": 3},
    "deliveries": {"SENT": 19, "FAILED": 2, "PENDING": 4},
}

# Respaldo del periodo (solo cuando el rango empieza antes de REPORTES_EVENTOS_DESDE)
INCIDENTES = {"total": 12, "summary": {"by_severity": {"minor": 9, "severe": 3}}}
COMBUSTIBLE = {"summary": {"total_cost": 1540.75, "total_gallons": 412.3, "anomalous_records": 4}}
NOTIFICACIONES_PERIODO = {
    "summary": {
        "by_severity": {"INFO": 30, "WARNING": 12, "CRITICAL": 5},
        "by_delivery_status": {"SENT": 40, "FAILED": 3, "PENDING": 4},
    }
}

RUTAS: dict[str, dict[str, dict]] = {
    # Contrato real del API Gateway: la ruta es /vehicles (el /vehiculos viejo
    # queda como alias por si alguna fuente todavia publica la ruta anterior).
    "vehiculos": {"/vehicles": VEHICULOS, "/vehiculos": VEHICULOS},
    "asignaciones": {"/assignment/active": ASIGNACIONES},
    "mantenimiento": {"/maintenance": MANTENIMIENTO},
    "telemetria": {"/route": TELEMETRIA},
    "notificaciones": {
        "/notifications/status": NOTIFICACIONES_ESTADO,
        "/notifications": NOTIFICACIONES_PERIODO,
    },
    "incidentes": {"/incidents": INCIDENTES},
    "combustible": {"/fuel_records": COMBUSTIBLE},
}


class Manejador(BaseHTTPRequestHandler):
    def do_GET(self):  # noqa: N802 (naming de http.server)
        ruta = urlparse(self.path).path.rstrip("/") or "/"
        # /notifications/status no debe convertirse en /notifications
        if not ruta.startswith("/notifications"):
            ruta = ruta.rstrip("/")
        cuerpo = RUTAS.get(FUENTE, {}).get(ruta)
        if cuerpo is None:
            self.responder(404, {"error": f"ruta {ruta} no existe en el mock de {FUENTE}"})
            return
        # Un punto de enganche para el paso "resiliencia": si la variable existe,
        # el mock responde 500 para simular una fuente rota sin apagarla.
        if os.environ.get("MOCK_ROTURA") == "1":
            self.responder(500, {"error": "fuente rota (MOCK_ROTURA=1)"})
            return
        self.responder(200, cuerpo)

    def responder(self, estado: int, datos: dict) -> None:
        cuerpo = json.dumps(datos).encode("utf-8")
        self.send_response(estado)
        self.send_response_header = None
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(cuerpo)))
        self.end_headers()
        self.wfile.write(cuerpo)

    def log_message(self, fmt, *args):  # log breve y sincronico para la demo
        print(f"[mock-{FUENTE}] {self.address_string()} {fmt % args}", flush=True)


if __name__ == "__main__":
    if FUENTE not in RUTAS:
        raise SystemExit(f"FUENTE invalida: {FUENTE!r}. Opciones: {', '.join(RUTAS)}")
    print(f"Mock de {FUENTE} escuchando en :{PUERTO} ({len(RUTAS[FUENTE])} rutas)", flush=True)
    ThreadingHTTPServer(("0.0.0.0", PUERTO), Manejador).serve_forever()
