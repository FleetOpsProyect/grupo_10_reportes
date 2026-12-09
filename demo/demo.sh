#!/bin/bash
# Demo guiada del MS Reportes Operativos (Grupo 10). Muestra, en orden:
#   1. Salud y contrato OpenAPI
#   2. Reporte completo (modelo hibrido: HTTP + eventos)
#   3. Evento en vivo: publicar -> proyeccion -> reporte cambia
#   4. Resiliencia: apagar una fuente -> Circuit Breaker -> KPIs en null
#   5. Error de contrato: rango invalido -> 400 RANGO_INVALIDO
#
# Uso: ./demo/demo.sh          (requiere el stack y la siembra: ver DEMO.md)
set -euo pipefail
cd "$(dirname "$0")/.."
export COMPOSE_FILE="${COMPOSE_FILE:-docker-compose.yml:docker-compose.local.yml:demo/docker-compose.demo.yml}"

API=${API:-http://localhost:4297}
PAUSA=${PAUSA:-1}

paso()   { printf '\n\033[1;36m══ %s \033[0m\n' "$1"; }
espera() { [[ "$PAUSA" == "1" ]] && { printf '  [Enter para continuar] '; read -r; } || true; }
json()   { python3 -m json.tool; }

paso "PASO 1 · Salud y contrato"
echo "GET $API/readyz"
curl -s -m 10 "$API/readyz" | json || echo "(la API no responde: levanta el stack, ver DEMO.md)"
echo
echo "Contrato OpenAPI en $API/docs (abrir en el navegador)"
espera

paso "PASO 2 · Reporte completo: GET /reportes/disponibilidad?rango=MES_ACTUAL"
echo "estado actual por HTTP (7 microservicios en paralelo) + periodo por eventos (base de lectura)"
curl -s -m 20 "$API/reportes/disponibilidad?rango=MES_ACTUAL" | python3 -c '
import json, sys
r = json.load(sys.stdin)
print("periodo:", json.dumps(r["periodo"]))
print("fuentes_no_disponibles:", r["fuentes_no_disponibles"])
print()
for k, v in r.items():
    if k in ("periodo", "fuentes_no_disponibles", "fecha_generacion"):
        continue
    print(f"  {k:42} {v}")
'
espera

paso "PASO 3 · Evento en vivo: SNS -> SQS -> proyeccion -> reporte"
echo "Se publica un tanqueo de 150.00 USD con occurred_at = ahora:"
./demo/evento-vivo.sh combustible
echo
echo "KPIs de combustible DESPUES del evento:"
curl -s -m 20 "$API/reportes/disponibilidad?rango=MES_ACTUAL" | python3 -c '
import json, sys
r = json.load(sys.stdin)
for k in ("costo_total_combustible", "galones_totales", "registros_consumo_anomalo", "top_vehiculos_costo"):
    print(f"  {k:34} {r.get(k)}")
'
echo
echo "Tip: ./demo/evento-vivo.sh vehiculo  |  ./demo/evento-vivo.sh incidente"
espera

paso "PASO 4 · Resiliencia: se cae UNA fuente (Telemetria)"
echo "Antes: rutas_en_curso = $(curl -s -m 20 "$API/reportes/disponibilidad?rango=MES_ACTUAL" | python3 -c 'import json,sys; print(json.load(sys.stdin).get("rutas_en_curso"))')"
echo "Apagando el mock de Telemetria (simula el microservicio caido)..."
docker stop g10-mock-telemetria >/dev/null
sleep 1
curl -s -m 20 "$API/reportes/disponibilidad?rango=MES_ACTUAL" | python3 -c '
import json, sys
r = json.load(sys.stdin)
print("  fuentes_no_disponibles:", r["fuentes_no_disponibles"])
print("  KPIs de Telemetria (quedan en null, nunca en 0):")
for k in ("distancia_total_recorrida_km", "rutas_en_curso", "km_recorridos_periodo"):
    print(f"    {k:32} {r.get(k)}")
print("  El resto del reporte sigue completo:", "si" if not r["fuentes_no_disponibles"] or r["fuentes_no_disponibles"] == ["telemetria"] else "revisa")
'
echo "Si TODAS las fuentes fallaran, la respuesta seria 503 FUENTES_NO_DISPONIBLES."
echo "Levantando de nuevo el mock..."
docker start g10-mock-telemetria >/dev/null
espera

paso "PASO 5 · Contrato de errores: rango invalido"
echo "GET $API/reportes/disponibilidad?rango=TRIMESTRE"
curl -s -m 10 -w "\n  HTTP %{http_code}\n" "$API/reportes/disponibilidad?rango=TRIMESTRE"

paso "FIN"
echo "Resumen: modelo hibrido (HTTP + eventos), resiliencia por fuente y contrato"
echo "de errores, todo sobre GET /reportes/disponibilidad."
