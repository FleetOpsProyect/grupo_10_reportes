package com.fleetops.reporting.application.kpi.flota;

import java.time.Instant;

/**
 * Tiempo que un vehículo pasó en un estado (proyeccion_estado_vehiculo).
 *
 * @param vehicleId vehículo
 * @param estado    status del vehicle_status_changed_event
 * @param asignable is_assignable del evento
 * @param desde     occurred_at del evento que abrió el tramo
 * @param hasta     occurred_at del siguiente cambio, o null si el tramo sigue vigente
 */
public record TramoEstado(String vehicleId, String estado, boolean asignable, Instant desde, Instant hasta) {
}
