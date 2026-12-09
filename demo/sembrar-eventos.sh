#!/bin/bash
# Siembra los eventos de ejemplo de la demo en LocalStack (SNS -> SQS).
# Idempotente: los event_id son fijos, si se repite el proceso los eventos ya
# aplicados se ignoran (idempotencia por eventos_procesados).
#
# Uso: ./demo/sembrar-eventos.sh   (requiere el stack levantado con demo/docker-compose.demo.yml)
set -euo pipefail
cd "$(dirname "$0")/.."
export COMPOSE_FILE="${COMPOSE_FILE:-docker-compose.yml:docker-compose.local.yml:demo/docker-compose.demo.yml}"

# Mensajes con timestamps relativos a "ahora": siempre caen dentro de las
# ultimas ~100 horas, asi el rango MES_ACTUAL de la demo los ve casi siempre.
T2=$(date -d '2 hours ago' --iso-8601=seconds)
T24=$(date -d '24 hours ago' --iso-8601=seconds)
T25=$(date -d '25 hours ago' --iso-8601=seconds)
T26=$(date -d '26 hours ago' --iso-8601=seconds)
T48=$(date -d '48 hours ago' --iso-8601=seconds)
T49=$(date -d '49 hours ago' --iso-8601=seconds)
T50=$(date -d '50 hours ago' --iso-8601=seconds)
T72=$(date -d '72 hours ago' --iso-8601=seconds)
T73=$(date -d '73 hours ago' --iso-8601=seconds)
T74=$(date -d '74 hours ago' --iso-8601=seconds)
T98=$(date -d '98 hours ago' --iso-8601=seconds)
HOY=$(date +%F)
FUTURO15=$(date -d '+15 days' +%F)
FUTURO25=$(date -d '+25 days' +%F)
FUTURO5=$(date -d '+5 days' +%F)
PASADO10=$(date -d '-10 days' +%F)
PASADO20=$(date -d '-20 days' +%F)

awslocal() { docker compose exec -T localstack awslocal "$@"; }

# publicar <topic> <event_type> <cuerpo_json> [message_group_id]
publicar() {
  local topic=$1 tipo=$2 cuerpo=$3 grupo=${4:-}
  # Dedup por event_id (no por grupo): si no, SNS FIFO descarta los mensajes
  # 2 y 3 de un mismo grupo como duplicados dentro de los 5 minutos.
  local dedup
  dedup=$(printf '%s' "$cuerpo" | sed -n 's/.*"event_id":"\([^"]*\)".*/\1/p')
  local args=(sns publish
    --topic-arn "arn:aws:sns:us-east-1:000000000000:$topic"
    --message "$cuerpo"
    --message-attributes "event_type={DataType=String,StringValue=$tipo}")
  if [[ -n "$grupo" ]]; then
    args+=(--message-group-id "$grupo" --message-deduplication-id "$dedup")
  fi
  awslocal "${args[@]}" >/dev/null
  echo "  + $tipo"
}

# sobre <event_id> <event_type> <occurred_at> <source> <data_json>
sobre() {
  printf '{"event_id":"%s","event_type":"%s","occurred_at":"%s","source":"%s","correlation_id":"demo-g10","data":%s}' \
    "$1" "$2" "$3" "$4" "$5"
}

echo "Sembrando eventos de la demo..."

# --- HU-03 vehiculos (topic fleetops_vehicle_events) -----------------------
# Tramos de estado: VH-001 queda bloqueado recientemente, VH-003 en mantenimiento,
# VH-004 inactivo por documentos; VH-002 y VH-005 toda la ventana activos.
publicar fleetops_vehicle_events vehicle_status_changed_event \
  "$(sobre seed-veh-001-1 vehicle_status_changed_event "$T98" vehiculos \
    '{"vehicle_id":"VH-001","status":"ACTIVO","is_assignable":true,"version_number":1}')"
publicar fleetops_vehicle_events vehicle_status_changed_event \
  "$(sobre seed-veh-001-2 vehicle_status_changed_event "$T26" vehiculos \
    '{"vehicle_id":"VH-001","status":"BLOQUEADO","is_assignable":false,"version_number":2}')"
publicar fleetops_vehicle_events vehicle_status_changed_event \
  "$(sobre seed-veh-002-1 vehicle_status_changed_event "$T98" vehiculos \
    '{"vehicle_id":"VH-002","status":"ACTIVO","is_assignable":true,"version_number":1}')"
publicar fleetops_vehicle_events vehicle_status_changed_event \
  "$(sobre seed-veh-003-1 vehicle_status_changed_event "$T98" vehiculos \
    '{"vehicle_id":"VH-003","status":"ACTIVO","is_assignable":true,"version_number":1}')"
publicar fleetops_vehicle_events vehicle_status_changed_event \
  "$(sobre seed-veh-003-2 vehicle_status_changed_event "$T74" vehiculos \
    '{"vehicle_id":"VH-003","status":"EN_MANTENIMIENTO","is_assignable":false,"version_number":2}')"
publicar fleetops_vehicle_events vehicle_status_changed_event \
  "$(sobre seed-veh-004-1 vehicle_status_changed_event "$T98" vehiculos \
    '{"vehicle_id":"VH-004","status":"ACTIVO","is_assignable":true,"version_number":1}')"
publicar fleetops_vehicle_events vehicle_status_changed_event \
  "$(sobre seed-veh-004-2 vehicle_status_changed_event "$T50" vehiculos \
    '{"vehicle_id":"VH-004","status":"INACTIVO_DOCUMENTOS","is_assignable":false,"version_number":2}')"
publicar fleetops_vehicle_events vehicle_status_changed_event \
  "$(sobre seed-veh-005-1 vehicle_status_changed_event "$T98" vehiculos \
    '{"vehicle_id":"VH-005","status":"ACTIVO","is_assignable":true,"version_number":1}')"

# --- HU-04 mantenimiento (topic fleetops_maintenance_events) ---------------
publicar fleetops_maintenance_events maintenance_completed_event \
  "$(sobre seed-man-101 maintenance_completed_event "$T98" mantenimiento \
    '{"maintenance_order_id":"MO-101","vehicle_id":"VH-001","maintenance_type":"PREVENTIVE","completed_at":"'"$T98"'"}')"
publicar fleetops_maintenance_events maintenance_completed_event \
  "$(sobre seed-man-102 maintenance_completed_event "$T74" mantenimiento \
    '{"maintenance_order_id":"MO-102","vehicle_id":"VH-002","maintenance_type":"CORRECTIVE","completed_at":"'"$T74"'"}')"
publicar fleetops_maintenance_events maintenance_completed_event \
  "$(sobre seed-man-103 maintenance_completed_event "$T50" mantenimiento \
    '{"maintenance_order_id":"MO-103","vehicle_id":"VH-003","maintenance_type":"PREVENTIVE","completed_at":"'"$T50"'"}')"
publicar fleetops_maintenance_events maintenance_completed_event \
  "$(sobre seed-man-104 maintenance_completed_event "$T26" mantenimiento \
    '{"maintenance_order_id":"MO-104","vehicle_id":"VH-003","maintenance_type":"CORRECTIVE","completed_at":"'"$T26"'"}')"
publicar fleetops_maintenance_events maintenance_completed_event \
  "$(sobre seed-man-105 maintenance_completed_event "$T2" mantenimiento \
    '{"maintenance_order_id":"MO-105","vehicle_id":"VH-001","maintenance_type":"PREVENTIVE","completed_at":"'"$T2"'"}')"

# --- HU-05 combustible (topic fleetops_fuel_events) ------------------------
publicar fleetops_fuel_events fuel_record_registered_event \
  "$(sobre seed-fuel-201 fuel_record_registered_event "$T98" combustible \
    '{"fuel_record_id":"FR-201","vehicle_id":"VH-001","total_cost":120.50,"gallons_purchased":30.2,"efficiency_km_per_gallon":8.5,"anomalous_consumption":false,"recorded_at":"'"$T98"'"}')"
publicar fleetops_fuel_events fuel_record_registered_event \
  "$(sobre seed-fuel-202 fuel_record_registered_event "$T74" combustible \
    '{"fuel_record_id":"FR-202","vehicle_id":"VH-002","total_cost":98.75,"gallons_purchased":25.1,"efficiency_km_per_gallon":7.9,"anomalous_consumption":false,"recorded_at":"'"$T74"'"}')"
publicar fleetops_fuel_events fuel_record_registered_event \
  "$(sobre seed-fuel-203 fuel_record_registered_event "$T50" combustible \
    '{"fuel_record_id":"FR-203","vehicle_id":"VH-003","total_cost":145.00,"gallons_purchased":36.8,"efficiency_km_per_gallon":6.2,"anomalous_consumption":true,"recorded_at":"'"$T50"'"}')"
publicar fleetops_fuel_events fuel_record_registered_event \
  "$(sobre seed-fuel-204 fuel_record_registered_event "$T26" combustible \
    '{"fuel_record_id":"FR-204","vehicle_id":"VH-001","total_cost":88.20,"gallons_purchased":22.4,"efficiency_km_per_gallon":9.1,"anomalous_consumption":false,"recorded_at":"'"$T26"'"}')"
publicar fleetops_fuel_events fuel_record_registered_event \
  "$(sobre seed-fuel-205 fuel_record_registered_event "$T2" combustible \
    '{"fuel_record_id":"FR-205","vehicle_id":"VH-004","total_cost":132.60,"gallons_purchased":33.0,"efficiency_km_per_gallon":5.8,"anomalous_consumption":true,"recorded_at":"'"$T2"'"}')"

# --- HU-06 rutas de Telemetria (topic fleetops-eventos) --------------------
publicar fleetops-eventos route_started_event \
  "$(sobre seed-ruta-301-i route_started_event "$T74" telemetria \
    '{"ruta_id":"R-301","asignacion_id":"A-01","vehiculo_id":"VH-001","hora_inicio":"'"$T74"'"}')"
publicar fleetops-eventos route_completed_event \
  "$(sobre seed-ruta-301-f route_completed_event "$T72" telemetria \
    '{"ruta_id":"R-301","vehiculo_id":"VH-001","estado_ruta":"FINALIZADA","distancia_recorrida_km":145.6,"hora_inicio":"'"$T74"'","hora_fin":"'"$T72"'"}')"
publicar fleetops-eventos route_started_event \
  "$(sobre seed-ruta-302-i route_started_event "$T74" telemetria \
    '{"ruta_id":"R-302","vehiculo_id":"VH-002","hora_inicio":"'"$T74"'"}')"
publicar fleetops-eventos route_completed_event \
  "$(sobre seed-ruta-302-f route_completed_event "$T73" telemetria \
    '{"ruta_id":"R-302","vehiculo_id":"VH-002","estado_ruta":"INTERRUMPIDA","distancia_recorrida_km":62.3,"hora_fin":"'"$T73"'"}')"
publicar fleetops-eventos route_started_event \
  "$(sobre seed-ruta-303-i route_started_event "$T50" telemetria \
    '{"ruta_id":"R-303","vehiculo_id":"VH-003","hora_inicio":"'"$T50"'"}')"
publicar fleetops-eventos route_completed_event \
  "$(sobre seed-ruta-303-f route_completed_event "$T48" telemetria \
    '{"ruta_id":"R-303","vehiculo_id":"VH-003","estado_ruta":"FINALIZADA","distancia_recorrida_km":98.4,"hora_inicio":"'"$T50"'","hora_fin":"'"$T48"'"}')"
publicar fleetops-eventos route_started_event \
  "$(sobre seed-ruta-304-i route_started_event "$T26" telemetria \
    '{"ruta_id":"R-304","vehiculo_id":"VH-004","hora_inicio":"'"$T26"'"}')"
publicar fleetops-eventos route_completed_event \
  "$(sobre seed-ruta-304-f route_completed_event "$T24" telemetria \
    '{"ruta_id":"R-304","vehiculo_id":"VH-004","estado_ruta":"FINALIZADA","distancia_recorrida_km":210.5,"hora_inicio":"'"$T26"'","hora_fin":"'"$T24"'"}')"
# R-305 sigue EN_CURSO (solo el inicio): alimenta rutas_en_curso por HTTP y el conteo del periodo
publicar fleetops-eventos route_started_event \
  "$(sobre seed-ruta-305-i route_started_event "$T2" telemetria \
    '{"ruta_id":"R-305","vehiculo_id":"VH-005","hora_inicio":"'"$T2"'"}')"

# --- HU-07 incidentes (topic fleetops_incident_events) ---------------------
publicar fleetops_incident_events minor_incident_reported_event \
  "$(sobre seed-inc-401 minor_incident_reported_event "$T74" incidentes \
    '{"incident_id":"INC-401","assignment_id":"A-01","vehicle_id":"VH-001","severity":"minor","reported_at":"'"$T74"'"}')"
publicar fleetops_incident_events severe_incident_reported_event \
  "$(sobre seed-inc-402 severe_incident_reported_event "$T50" incidentes \
    '{"incident_id":"INC-402","vehicle_id":"VH-001","severity":"severe","reported_at":"'"$T50"'"}')"
publicar fleetops_incident_events minor_incident_reported_event \
  "$(sobre seed-inc-403 minor_incident_reported_event "$T26" incidentes \
    '{"incident_id":"INC-403","vehicle_id":"VH-002","severity":"minor","reported_at":"'"$T26"'"}')"
publicar fleetops_incident_events minor_incident_reported_event \
  "$(sobre seed-inc-404 minor_incident_reported_event "$T2" incidentes \
    '{"incident_id":"INC-404","vehicle_id":"VH-005","severity":"minor","reported_at":"'"$T2"'"}')"

# --- HU-08 notificaciones (topic FIFO fleetops_notification_events.fifo) ---
# Un grupo por notification_id: created -> sent -> acknowledged en orden.
publicar fleetops_notification_events.fifo notification_created_event \
  "$(sobre seed-not-501-c notification_created_event "$T50" notificaciones \
    '{"notification_id":"N-501","alert_id":"A-901","type":"OVERSPEED","severity":"CRITICAL","created_at":"'"$T50"'"}')" N-501
publicar fleetops_notification_events.fifo notification_sent_event \
  "$(sobre seed-not-501-s notification_sent_event "$T50" notificaciones \
    '{"notification_id":"N-501","alert_id":"A-901","sent_at":"'"$T50"'"}')" N-501
publicar fleetops_notification_events.fifo notification_acknowledged_event \
  "$(sobre seed-not-501-a notification_acknowledged_event "$T49" notificaciones \
    '{"notification_id":"N-501","alert_id":"A-901","severity":"CRITICAL","acknowledged_at":"'"$T49"'"}')" N-501
publicar fleetops_notification_events.fifo notification_created_event \
  "$(sobre seed-not-502-c notification_created_event "$T26" notificaciones \
    '{"notification_id":"N-502","alert_id":"A-902","type":"LOW_FUEL","severity":"WARNING","created_at":"'"$T26"'"}')" N-502
publicar fleetops_notification_events.fifo notification_sent_event \
  "$(sobre seed-not-502-s notification_sent_event "$T26" notificaciones \
    '{"notification_id":"N-502","alert_id":"A-902","sent_at":"'"$T26"'"}')" N-502
publicar fleetops_notification_events.fifo notification_acknowledged_event \
  "$(sobre seed-not-502-a notification_acknowledged_event "$T25" notificaciones \
    '{"notification_id":"N-502","alert_id":"A-902","severity":"WARNING","acknowledged_at":"'"$T25"'"}')" N-502
publicar fleetops_notification_events.fifo notification_created_event \
  "$(sobre seed-not-503-c notification_created_event "$T2" notificaciones \
    '{"notification_id":"N-503","alert_id":"A-903","type":"IDLE","severity":"INFO","created_at":"'"$T2"'"}')" N-503
publicar fleetops_notification_events.fifo notification_sent_event \
  "$(sobre seed-not-503-s notification_sent_event "$T2" notificaciones \
    '{"notification_id":"N-503","alert_id":"A-903","sent_at":"'"$T2"'"}')" N-503

# --- HU-09 documentos (topic fleetops_document_events, suscripcion de demo) -
# DOC-604 es PROPERTY_CARD: nunca cuenta. DOC-601/602 por vencer; DOC-603/605 vencidos.
publicar fleetops_document_events document_registered_event \
  "$(sobre seed-doc-601 document_registered_event "$T98" documentos \
    '{"document_id":"DOC-601","document_type":"SOAT","owner_type":"VEHICLE","owner_id":"VH-001","expiration_date":"'"$FUTURO15"'","status":"VALID"}')"
publicar fleetops_document_events document_registered_event \
  "$(sobre seed-doc-602 document_registered_event "$T98" documentos \
    '{"document_id":"DOC-602","document_type":"DRIVER_LICENSE","owner_type":"DRIVER","owner_id":"DRV-01","expiration_date":"'"$FUTURO25"'","status":"VALID"}')"
publicar fleetops_document_events document_expired_event \
  "$(sobre seed-doc-603 document_expired_event "$T98" documentos \
    '{"document_id":"DOC-603","document_type":"TECHNICAL_INSPECTION","owner_type":"VEHICLE","owner_id":"VH-002","expiration_date":"'"$PASADO10"'"}')"
publicar fleetops_document_events document_registered_event \
  "$(sobre seed-doc-604 document_registered_event "$T98" documentos \
    '{"document_id":"DOC-604","document_type":"PROPERTY_CARD","owner_type":"VEHICLE","owner_id":"VH-003","expiration_date":"'"$FUTURO5"'","status":"VALID"}')"
publicar fleetops_document_events document_expired_event \
  "$(sobre seed-doc-605 document_expired_event "$T98" documentos \
    '{"document_id":"DOC-605","document_type":"SOAT","owner_type":"DRIVER","owner_id":"DRV-02","expiration_date":"'"$PASADO20"'"}')"

echo
echo "Listo. El consumidor SQS de la API los aplica en unos segundos."
echo "Verificar con:  ./demo/verificar.sh"
