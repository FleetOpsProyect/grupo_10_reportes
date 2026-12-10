#!/bin/bash
# Comprueba que la demo esta lista: salud de la API, mocks y reporte completo.
# Sale con error si algo falta (para usarlo antes de la expo).
set -euo pipefail
cd "$(dirname "$0")/.."
export COMPOSE_FILE="${COMPOSE_FILE:-docker-compose.yml:docker-compose.local.yml:demo/docker-compose.demo.yml}"

API=${API:-http://localhost:4297}
rojo='\033[31m'; verde='\033[32m'; amarillo='\033[33m'; reset='\033[0m'

ok()   { printf "${verde}OK  ${reset} %s\n" "$1"; }
mal()  { printf "${rojo}FALLA${reset} %s\n" "$1"; fallos=$((fallos+1)); }
fallos=0

# 1. Contenedores (los servicios base usan el prefijo del proyecto; los mocks, nombre fijo)
echo "== Contenedores =="
for svc in reporting-api localstack postgres; do
  id=$(docker compose ps -q "$svc" 2>/dev/null | head -1)
  if [[ -n "$id" ]] && [[ "$(docker inspect -f '{{.State.Status}}' "$id")" == "running" ]]; then
    ok "$svc"
  else
    mal "$svc (no corriendo)"
  fi
done
for c in g10-mock-vehiculos g10-mock-asignaciones g10-mock-mantenimiento \
         g10-mock-telemetria g10-mock-notificaciones g10-mock-incidentes g10-mock-combustible; do
  estado=$(docker inspect -f '{{.State.Status}}' "$c" 2>/dev/null || echo ausente)
  if [[ "$estado" == "running" ]]; then ok "$c"; else mal "$c ($estado)"; fi
done

# 2. Salud de la API
echo "== API =="
if curl -sf -m 10 "$API/readyz" >/dev/null; then ok "GET /readyz"; else mal "GET /readyz"; fi

# 2b. Front (tablero visual de la demo)
FRONT=${FRONT:-http://localhost:4298}
if curl -sf -m 10 "$FRONT/" >/dev/null; then ok "front (tablero) en $FRONT"; else mal "front no responde en $FRONT"; fi

# 3. Reporte completo
echo "== Reporte =="
respuesta=$(curl -sf -m 20 "$API/reportes/disponibilidad?rango=MES_ACTUAL" || true)
if [[ -z "$respuesta" ]]; then
  mal "GET /reportes/disponibilidad"
else
  fuentes=$(printf '%s' "$respuesta" | python3 -c 'import json,sys; print(json.load(sys.stdin)["fuentes_no_disponibles"])')
  if [[ "$fuentes" == "[]" ]]; then
    ok "reporte completo (sin fuentes caidas)"
  else
    mal "fuentes_no_disponibles = $fuentes"
  fi
  printf '%s' "$respuesta" | python3 -c '
import json, sys
r = json.load(sys.stdin)
campos = ["total_flota", "porcentaje_disponibilidad_flota", "ordenes_abiertas",
          "costo_total_combustible", "incidentes_total", "alertas_criticas_pendientes",
          "documentos_por_vencer_30d", "km_recorridos_periodo"]
print("     KPIs de muestra:")
for c in campos:
    print(f"       {c} = {r.get(c)}")
'
fi

# 4. Colas: nada pendiente ni en las DLQ (los eventos ya se aplicaron)
echo "== Colas SQS =="
for cola in reporting_queue reporting_notifications_queue.fifo; do
  pendientes=$(docker compose exec -T localstack awslocal sqs get-queue-attributes \
    --queue-url "http://localhost:4566/000000000000/$cola" \
    --attribute-names ApproximateNumberOfMessages \
    --query 'Attributes.ApproximateNumberOfMessages' --output text 2>/dev/null || echo "?")
  if [[ "$pendientes" == "0" ]]; then ok "$cola vacia"; else mal "$cola con $pendientes mensajes"; fi
done

echo
if [[ $fallos -eq 0 ]]; then
  printf "${verde}Demo lista.${reset}\n"
else
  printf "${amarillo}%d problemas. Revisa: docker compose logs reporting-api${reset}\n" "$fallos"
  exit 1
fi
