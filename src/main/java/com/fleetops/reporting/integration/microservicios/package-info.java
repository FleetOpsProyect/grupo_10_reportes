/**
 * Un paquete por microservicio que publica eventos para Reportes. Cada uno tiene el manejador que escribe su
 * proyección y el lector que la consulta para el período:
 * <ul>
 *   <li>vehiculos: vehicle_status_changed_event → proyeccion_estado_vehiculo (HU-03).</li>
 *   <li>conductores: driver_activated_event y driver_blocked_event → proyeccion_conductores (HU-03 criterio 6,
 *       estado actual de conductores habilitados y bloqueados).</li>
 *   <li>mantenimiento: maintenance_completed_event → proyeccion_mantenimiento (HU-04).</li>
 *   <li>combustible: fuel_record_registered_event → proyeccion_combustible (HU-05).</li>
 *   <li>telemetria: route_started_event y route_completed_event → proyeccion_rutas (HU-06).</li>
 *   <li>incidentes: minor_ y severe_incident_reported_event → proyeccion_incidentes (HU-07).</li>
 *   <li>notificaciones: notification_created/sent/failed/acknowledged_event → proyeccion_alertas (HU-08).</li>
 * </ul>
 * Documentación (HU-09) no publica eventos para Reportes: se consulta solo por HTTP.
 * <p>
 * NOTA (pendiente): para que los eventos de Conductores lleguen en local hace falta agregar en
 * {@code docker/localstack/init-aws.sh} la suscripción:
 * {@code suscribir fleetops_driver_events "$QUEUE_ARN" driver_activated_event driver_blocked_event}.
 * No se agregó para no tocar el script de SQS; en AWS real la suscripción se crea fuera de este repositorio.
 * Sin ella el flujo E2E no llega a la cola en LocalStack (los tests no dependen de ella: van directos a la base).
 */
package com.fleetops.reporting.integration.microservicios;
