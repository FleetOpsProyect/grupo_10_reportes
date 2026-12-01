package com.fleetops.reporting.application.kpi.incidentes;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/**
 * KPIs del período de la HU-07 que salen de proyeccion_incidentes (reported_at dentro de la ventana).
 *
 * @param leves        incidentes minor
 * @param graves       incidentes severe
 * @param topVehiculos los 5 vehículos con más incidentes
 */
public record IncidentesPeriodo(long leves, long graves, List<VehiculoIncidentes> topVehiculos) {

    /** Elemento de top_vehiculos_incidentes. */
    public record VehiculoIncidentes(@JsonProperty("vehicle_id") String vehicleId, @JsonProperty("leves") long leves,
                                     @JsonProperty("graves") long graves) {
    }
}
