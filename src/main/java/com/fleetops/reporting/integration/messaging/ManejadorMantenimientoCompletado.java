package com.fleetops.reporting.integration.messaging;

import java.time.ZoneOffset;
import java.util.Locale;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/**
 * HU-04 · maintenance_completed_event (Mantenimiento, G3) → proyeccion_mantenimiento.
 * maintenance_order_id es único: si la misma orden llega dos veces con otro event_id, no se cuenta de nuevo.
 */
@Component
public class ManejadorMantenimientoCompletado implements ManejadorEvento {

    private final JdbcTemplate jdbc;

    public ManejadorMantenimientoCompletado(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public String tipoEvento() {
        return "maintenance_completed_event";
    }

    @Override
    public String proyeccion() {
        return "proyeccion_mantenimiento";
    }

    @Override
    public void aplicar(SobreEvento evento) {
        JsonNode d = evento.data();
        jdbc.update("INSERT INTO proyeccion_mantenimiento (maintenance_order_id, vehicle_id, maintenance_type, "
                        + "incident_id, completed_at) VALUES (?, ?, ?, ?, ?) ON CONFLICT (maintenance_order_id) DO NOTHING",
                CamposEvento.texto(d, "maintenance_order_id"),
                CamposEvento.texto(d, "vehicle_id"),
                CamposEvento.texto(d, "maintenance_type").toUpperCase(Locale.ROOT),
                CamposEvento.textoOpcional(d, "incident_id"),
                CamposEvento.fecha(d, "completed_at").withOffsetSameInstant(ZoneOffset.UTC));
    }
}
