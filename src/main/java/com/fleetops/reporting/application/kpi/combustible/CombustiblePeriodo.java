package com.fleetops.reporting.application.kpi.combustible;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.math.BigDecimal;
import java.util.List;

/**
 * KPIs del período de la HU-05 que salen de proyeccion_combustible (recorded_at dentro de la ventana).
 *
 * @param costoTotal         suma de total_cost (COP, dos decimales)
 * @param galonesTotales     suma de gallons_purchased
 * @param registrosAnomalos  tanqueos con anomalous_consumption = true
 * @param rendimientoPromedio promedio de efficiency_km_per_gallon no nulo (dos decimales); null si no hay
 * @param topCosto           los 5 vehículos con mayor costo
 * @param topAnomalias       los 5 vehículos con más registros anómalos
 */
public record CombustiblePeriodo(BigDecimal costoTotal, BigDecimal galonesTotales, long registrosAnomalos,
                                 BigDecimal rendimientoPromedio, List<VehiculoCosto> topCosto,
                                 List<VehiculoAnomalias> topAnomalias) {

    /** Elemento de top_vehiculos_costo. */
    public record VehiculoCosto(@JsonProperty("vehicle_id") String vehicleId, @JsonProperty("costo") BigDecimal costo) {
    }

    /** Elemento de top_vehiculos_anomalias. */
    public record VehiculoAnomalias(@JsonProperty("vehicle_id") String vehicleId,
                                    @JsonProperty("registros") long registros) {
    }
}
