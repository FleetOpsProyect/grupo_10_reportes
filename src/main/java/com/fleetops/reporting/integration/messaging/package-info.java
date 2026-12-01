/**
 * Integración asíncrona: consumo de los eventos de SNS desde dos colas SQS (modelo híbrido).
 * <ul>
 *   <li>Cola estándar reporting_queue: eventos de Vehículos, Mantenimiento, Combustible, Telemetría e Incidentes.</li>
 *   <li>Cola FIFO reporting_notifications_queue.fifo: eventos de Notificaciones (su topic es FIFO).</li>
 * </ul>
 * Va aquí lo común a todos los eventos: un consumidor SQS por cola (long polling), el sobre del evento (event_id,
 * event_type, occurred_at, source, correlation_id, data), la idempotencia por event_id, el borrado del mensaje
 * solo después de confirmar en la base, los reintentos y la DLQ. El manejador de cada evento está en el paquete
 * de su microservicio, en {@code integration.microservicios}.
 */
package com.fleetops.reporting.integration.messaging;
