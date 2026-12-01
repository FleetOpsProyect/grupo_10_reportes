package com.fleetops.reporting.application.kpi.flota;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.math.BigDecimal;

/**
 * Elemento de top_vehiculos_fuera_de_servicio.
 *
 * @param vehicleId vehículo
 * @param horas     horas no asignables dentro del rango, con un decimal
 * @param estado    estado en el que más horas estuvo fuera de servicio
 */
public record VehiculoFueraServicio(
        @JsonProperty("vehicle_id") String vehicleId,
        @JsonProperty("horas") BigDecimal horas,
        @JsonProperty("estado") String estado) {
}
