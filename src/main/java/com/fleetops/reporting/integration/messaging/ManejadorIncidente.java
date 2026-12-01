package com.fleetops.reporting.integration.messaging;

import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/**
 * HU-07 · minor_incident_reported_event y severe_incident_reported_event (Incidentes, G5) → proyeccion_incidentes.
 * incident_id es único: un incidente nunca se cuenta dos veces.
 */
@Component
public class ManejadorIncidente implements ManejadorEvento {

    private final JdbcTemplate jdbc;

    public ManejadorIncidente(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public String tipoEvento() {
        return "minor_incident_reported_event";
    }

    @Override
    public List<String> tiposEvento() {
        return List.of("minor_incident_reported_event", "severe_incident_reported_event");
    }

    @Override
    public String proyeccion() {
        return "proyeccion_incidentes";
    }

    @Override
    public void aplicar(SobreEvento evento) {
        JsonNode d = evento.data();
        String severidad = CamposEvento.texto(d, "severity").toLowerCase(Locale.ROOT);
        if (!"minor".equals(severidad) && !"severe".equals(severidad)) {
            throw new MensajeInvalidoException("severity desconocida: " + severidad);
        }
        jdbc.update("INSERT INTO proyeccion_incidentes (incident_id, assignment_id, vehicle_id, driver_id, severity, "
                        + "reported_at) VALUES (?, ?, ?, ?, ?, ?) ON CONFLICT (incident_id) DO NOTHING",
                CamposEvento.texto(d, "incident_id"),
                CamposEvento.textoOpcional(d, "assignment_id"),
                CamposEvento.texto(d, "vehicle_id"),
                CamposEvento.textoOpcional(d, "driver_id"),
                severidad,
                CamposEvento.fecha(d, "reported_at").withOffsetSameInstant(ZoneOffset.UTC));
    }
}
