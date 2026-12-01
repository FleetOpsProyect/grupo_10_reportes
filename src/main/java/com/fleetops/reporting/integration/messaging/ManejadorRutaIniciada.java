package com.fleetops.reporting.integration.messaging;

import java.time.ZoneOffset;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/**
 * HU-06 · RutaIniciadaEvent (Telemetría y Rutas, G6) → proyeccion_rutas en estado EN_CURSO.
 * Acepta también route_started_event y los campos en inglés, hasta que G6 confirme el nombre exacto. Si el fin de
 * la ruta ya había llegado (desorden), no se toca.
 */
@Component
public class ManejadorRutaIniciada implements ManejadorEvento {

    private final JdbcTemplate jdbc;

    public ManejadorRutaIniciada(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public String tipoEvento() {
        return "RutaIniciadaEvent";
    }

    @Override
    public List<String> tiposEvento() {
        return List.of("RutaIniciadaEvent", "route_started_event");
    }

    @Override
    public String proyeccion() {
        return "proyeccion_rutas";
    }

    @Override
    public void aplicar(SobreEvento evento) {
        JsonNode d = evento.data();
        jdbc.update("INSERT INTO proyeccion_rutas (ruta_id, asignacion_id, vehiculo_id, hora_inicio, estado_ruta) "
                        + "VALUES (?, ?, ?, ?, 'EN_CURSO') ON CONFLICT (ruta_id) DO NOTHING",
                CamposEvento.texto(d, CamposEvento.campo(d, "ruta_id", "route_id")),
                CamposEvento.textoOpcional(d, CamposEvento.campo(d, "asignacion_id", "assignment_id")),
                CamposEvento.texto(d, CamposEvento.campo(d, "vehiculo_id", "vehicle_id")),
                CamposEvento.fecha(d, CamposEvento.campo(d, "hora_inicio", "started_at")).withOffsetSameInstant(ZoneOffset.UTC));
    }
}
