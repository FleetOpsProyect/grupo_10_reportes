#!/bin/bash
# Publica UN evento en vivo mientras el publico mira, para mostrar el pipeline
# SNS -> SQS -> proyeccion -> reporte cambiar en segundos.
#
# Uso: ./demo/evento-vivo.sh [combustible|vehiculo|incidente]
set -euo pipefail
cd "$(dirname "$0")/.."
export COMPOSE_FILE="${COMPOSE_FILE:-docker-compose.yml:docker-compose.local.yml:demo/docker-compose.demo.yml}"

tipo=${1:-combustible}
AHORA=$(date --iso-8601=seconds)
ID="vivo-$(date +%s)"

awslocal() { docker compose exec -T localstack awslocal "$@"; }

publicar() {
  awslocal sns publish \
    --topic-arn "arn:aws:sns:us-east-1:000000000000:$1" \
    --message "$2" \
    --message-attributes "event_type={DataType=String,StringValue=$3}" >/dev/null
}

case "$tipo" in
  combustible)
    echo "Publicando fuel_record_registered_event (tanqueo de 150.00 USD)..."
    publicar fleetops_fuel_events \
      "{\"event_id\":\"$ID\",\"event_type\":\"fuel_record_registered_event\",\"occurred_at\":\"$AHORA\",\"source\":\"combustible\",\"data\":{\"fuel_record_id\":\"FR-$ID\",\"vehicle_id\":\"VH-002\",\"total_cost\":150.00,\"gallons_purchased\":37.5,\"efficiency_km_per_gallon\":7.2,\"anomalous_consumption\":false,\"recorded_at\":\"$AHORA\"}}" \
      fuel_record_registered_event
    echo "Antes/despues: compara costo_total_combustible y galones_totales en el reporte."
    ;;
  vehiculo)
    echo "Publicando vehicle_status_changed_event (VH-002 pasa a BLOQUEADO)..."
    # version 999: siempre mayora la ultima sembrada, el evento se aplica
    publicar fleetops_vehicle_events \
      "{\"event_id\":\"$ID\",\"event_type\":\"vehicle_status_changed_event\",\"occurred_at\":\"$AHORA\",\"source\":\"vehiculos\",\"data\":{\"vehicle_id\":\"VH-002\",\"status\":\"BLOQUEADO\",\"is_assignable\":false,\"version_number\":999}}" \
      vehicle_status_changed_event
    echo "Antes/despues: compara porcentaje_tiempo_disponible_periodo y top_vehiculos_fuera_de_servicio."
    ;;
  incidente)
    echo "Publicando severe_incident_reported_event..."
    publicar fleetops_incident_events \
      "{\"event_id\":\"$ID\",\"event_type\":\"severe_incident_reported_event\",\"occurred_at\":\"$AHORA\",\"source\":\"incidentes\",\"data\":{\"incident_id\":\"INC-$ID\",\"vehicle_id\":\"VH-005\",\"severity\":\"severe\",\"reported_at\":\"$AHORA\"}}" \
      severe_incident_reported_event
    echo "Antes/despues: compara incidentes_total e incidentes_graves."
    ;;
  *)
    echo "Uso: $0 [combustible|vehiculo|incidente]" >&2
    exit 2
    ;;
esac

echo "Esperando a que el consumidor lo aplique..."
sleep 4
echo "Listo. Vuelve a pedir el reporte (ver demo/DEMO.md, paso 3)."
