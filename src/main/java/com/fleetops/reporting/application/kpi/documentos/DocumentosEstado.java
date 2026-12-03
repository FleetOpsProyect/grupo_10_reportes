package com.fleetops.reporting.application.kpi.documentos;

import java.util.Map;

/**
 * HU-09 · estado actual de los documentos, leído de proyeccion_documentos.
 *
 * @param porVencer {total, VEHICLE, DRIVER} de documentos no reemplazados que vencen entre hoy y hoy + 30 días
 * @param vencidos  {total, VEHICLE, DRIVER} de documentos no reemplazados con estado EXPIRED
 */
public record DocumentosEstado(Map<String, Long> porVencer, Map<String, Long> vencidos) {
}
