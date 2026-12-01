package com.fleetops.reporting.application.kpi.mantenimiento;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import java.util.Map;

/**
 * KPIs del período de la HU-04 que salen de proyeccion_mantenimiento.
 *
 * @param completadosPorTipo órdenes completadas en el rango por maintenance_type (en mayúsculas, como en el evento)
 * @param topVehiculos       los 5 vehículos con más órdenes completadas en el rango
 */
public record MantenimientoPeriodo(Map<String, Long> completadosPorTipo, List<VehiculoOrdenes> topVehiculos) {

    /**
     * Elemento de top_vehiculos_mantenimiento.
     *
     * @param vehicleId vehículo
     * @param ordenes   órdenes completadas en el rango
     */
    public record VehiculoOrdenes(@JsonProperty("vehicle_id") String vehicleId, @JsonProperty("ordenes") long ordenes) {
    }
}
