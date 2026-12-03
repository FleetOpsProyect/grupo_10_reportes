package com.fleetops.reporting.application.kpi.flota;

/**
 * Estado actual de los conductores (HU-03 criterio 6), leído de proyeccion_conductores.
 *
 * @param habilitados conductores con su último estado ACTIVE
 * @param bloqueados   conductores con su último estado BLOCKED
 */
public record ConductoresEstado(long habilitados, long bloqueados) {
}
