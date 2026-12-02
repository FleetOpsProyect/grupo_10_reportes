package com.fleetops.reporting.integration.microservicios.telemetria;

import com.fleetops.reporting.integration.messaging.CamposEvento;
import com.fleetops.reporting.integration.messaging.ManejadorProyeccion;
import com.fleetops.reporting.integration.messaging.SobreEvento;
import java.time.ZoneOffset;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/**
 * HU-06 · RutaIniciadaEvent (Telemetría y Rutas, G6) → proyeccion_rutas en estado EN_CURSO.
 * Acepta también route_started_event y los campos en inglés, hasta que G6 confirme el nombre exacto. Si el fin de
 * la ruta ya había llegado (desorden), la ruta sigue cerrada y solo se completa la hora de inicio si faltaba.
 */
@Component
public class ManejadorRutaIniciada extends ManejadorProyeccion {

    public ManejadorRutaIniciada(JdbcTemplate jdbc) {
        super(jdbc, "proyeccion_rutas", "route_started_event", "RutaIniciadaEvent");
    }

    @Override
    public void aplicar(SobreEvento evento) {
        JsonNode d = evento.data();
        jdbc.update("INSERT INTO proyeccion_rutas (ruta_id, asignacion_id, vehiculo_id, hora_inicio, estado_ruta) "
                        + "VALUES (?, ?, ?, ?, 'EN_CURSO') ON CONFLICT (ruta_id) DO UPDATE SET "
                        // Si el fin llegó antes y sin hora_inicio, se completa con la del inicio; la ruta sigue cerrada.
                        + "hora_inicio = coalesce(proyeccion_rutas.hora_inicio, excluded.hora_inicio), "
                        + "asignacion_id = coalesce(proyeccion_rutas.asignacion_id, excluded.asignacion_id)",
                CamposEvento.texto(d, CamposEvento.campo(d, "ruta_id", "route_id")),
                CamposEvento.textoOpcional(d, CamposEvento.campo(d, "asignacion_id", "assignment_id")),
                CamposEvento.texto(d, CamposEvento.campo(d, "vehiculo_id", "vehicle_id")),
                CamposEvento.fecha(d, CamposEvento.campo(d, "hora_inicio", "started_at")).withOffsetSameInstant(ZoneOffset.UTC));
    }
}
