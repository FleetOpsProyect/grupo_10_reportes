/**
 * Un paquete por microservicio que publica eventos para Reportes. Cada uno tiene el manejador que escribe su
 * proyección y el lector que la consulta para el período:
 * <ul>
 *   <li>vehiculos: vehicle_status_changed_event → proyeccion_estado_vehiculo (HU-03).</li>
 *   <li>mantenimiento: maintenance_completed_event → proyeccion_mantenimiento (HU-04).</li>
 *   <li>combustible: fuel_record_registered_event → proyeccion_combustible (HU-05).</li>
 *   <li>telemetria: route_started_event y route_completed_event → proyeccion_rutas (HU-06).</li>
 *   <li>incidentes: minor_ y severe_incident_reported_event → proyeccion_incidentes (HU-07).</li>
 *   <li>notificaciones: notification_created/sent/failed/acknowledged_event → proyeccion_alertas (HU-08).</li>
 *   <li>documentos: document_registered/expiring_soon/expired/renewed_event → proyeccion_documentos (HU-09,
 *       documentos por vencer y vencidos).</li>
 * </ul>
 * <p>
 * NOTA (pendiente): para que los eventos lleguen en local hace falta agregar en
 * {@code docker/localstack/init-aws.sh} la suscripción:
 * {@code suscribir fleetops_document_events "$QUEUE_ARN" document_registered_event document_expiring_soon_event
 * document_expired_event document_renewed_event}.
 * No se agregó para no tocar el script de SQS; en AWS real la suscripción se crea fuera de este repositorio.
 * Sin ella el flujo E2E no llega a la cola en LocalStack (los tests no dependen de ella: van directos a la base).
 * <p>
 * Limitación conocida: G1 todavía no publica document_renewed_event (el manejador ya lo atiende) ni el paso diario
 * a EXPIRED (HU-DOC-07), así que un documento que vence en caliente queda en EXPIRING_SOON hasta que G1 lo agregue.
 */
package com.fleetops.reporting.integration.microservicios;
