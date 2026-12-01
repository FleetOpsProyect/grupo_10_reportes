package com.fleetops.reporting.integration.microservicios.combustible;

import com.fleetops.reporting.integration.messaging.CamposEvento;
import com.fleetops.reporting.integration.messaging.ManejadorProyeccion;
import com.fleetops.reporting.integration.messaging.SobreEvento;
import java.time.ZoneOffset;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/**
 * HU-05 · fuel_record_registered_event (Combustible, G8) → proyeccion_combustible.
 * fuel_record_id es único: un tanqueo nunca se suma dos veces.
 */
@Component
public class ManejadorTanqueo extends ManejadorProyeccion {

    public ManejadorTanqueo(JdbcTemplate jdbc) {
        super(jdbc, "proyeccion_combustible", "fuel_record_registered_event");
    }

    @Override
    public void aplicar(SobreEvento evento) {
        JsonNode d = evento.data();
        jdbc.update("INSERT INTO proyeccion_combustible (fuel_record_id, vehicle_id, total_cost, gallons_purchased, "
                        + "efficiency_km_per_gallon, anomalous_consumption, recorded_at) VALUES (?, ?, ?, ?, ?, ?, ?) "
                        + "ON CONFLICT (fuel_record_id) DO NOTHING",
                CamposEvento.texto(d, "fuel_record_id"),
                CamposEvento.texto(d, "vehicle_id"),
                CamposEvento.decimal(d, "total_cost"),
                CamposEvento.decimal(d, "gallons_purchased"),
                CamposEvento.decimalOpcional(d, "efficiency_km_per_gallon"),
                CamposEvento.booleano(d, "anomalous_consumption"),
                CamposEvento.fecha(d, "recorded_at").withOffsetSameInstant(ZoneOffset.UTC));
    }
}
