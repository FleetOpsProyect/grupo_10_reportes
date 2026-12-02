package com.fleetops.reporting.integration.microservicios.telemetria;

import com.fleetops.reporting.integration.messaging.CamposEvento;
import com.fleetops.reporting.integration.messaging.ManejadorProyeccion;
import com.fleetops.reporting.integration.messaging.MensajeInvalidoException;
import com.fleetops.reporting.integration.messaging.SobreEvento;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Locale;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/**
 * HU-06 · route_completed_event (Telemetría y Rutas, G6) → cierra la ruta en proyeccion_rutas con su distancia.
 * <p>
 * Llega al terminar la ruta (FINALIZADA) o al cerrarla por una interrupción (INTERRUMPIDA); en los dos casos se
 * recorrieron kilómetros. El fin de una ruta se registra una sola vez: si llega dos veces, la segunda no cambia nada.
 * Si llega antes que el inicio, crea la fila completa. Acepta también RutaFinalizadaEvent y route_finished_event, y campos en español o en inglés.
 */
@Component
public class ManejadorRutaFinalizada extends ManejadorProyeccion {

    private static final Set<String> ESTADOS = Set.of("FINALIZADA", "INTERRUMPIDA");

    public ManejadorRutaFinalizada(JdbcTemplate jdbc) {
        super(jdbc, "proyeccion_rutas", "route_completed_event", "RutaFinalizadaEvent", "route_finished_event");
    }

    @Override
    public void aplicar(SobreEvento evento) {
        JsonNode d = evento.data();
        String estado = normalizarEstado(CamposEvento.texto(d, CamposEvento.campo(d, "estado_ruta", "route_status")));
        OffsetDateTime inicio = CamposEvento.fechaOpcional(d, CamposEvento.campo(d, "hora_inicio", "started_at"));
        BigDecimal distancia = CamposEvento.decimal(d, CamposEvento.campo(d, "distancia_recorrida_km", "distance_km"));
        if (distancia.signum() < 0) {
            throw new MensajeInvalidoException("la distancia de la ruta no puede ser negativa: " + distancia);
        }
        jdbc.update("""
                        INSERT INTO proyeccion_rutas (ruta_id, asignacion_id, vehiculo_id, hora_inicio, hora_fin,
                                                      distancia_km, estado_ruta)
                        VALUES (?, ?, ?, ?, ?, ?, ?)
                        ON CONFLICT (ruta_id) DO UPDATE SET
                            hora_fin = excluded.hora_fin,
                            distancia_km = excluded.distancia_km,
                            estado_ruta = excluded.estado_ruta,
                            hora_inicio = coalesce(proyeccion_rutas.hora_inicio, excluded.hora_inicio)
                        WHERE proyeccion_rutas.hora_fin IS NULL""",
                CamposEvento.texto(d, CamposEvento.campo(d, "ruta_id", "route_id")),
                CamposEvento.textoOpcional(d, CamposEvento.campo(d, "asignacion_id", "assignment_id")),
                CamposEvento.texto(d, CamposEvento.campo(d, "vehiculo_id", "vehicle_id")),
                inicio == null ? null : inicio.withOffsetSameInstant(ZoneOffset.UTC),
                CamposEvento.fecha(d, CamposEvento.campo(d, "hora_fin", "finished_at")).withOffsetSameInstant(ZoneOffset.UTC),
                distancia,
                estado);
    }

    private static String normalizarEstado(String valor) {
        String v = valor.toUpperCase(Locale.ROOT);
        if ("FINISHED".equals(v) || "COMPLETED".equals(v)) {
            v = "FINALIZADA";
        } else if ("INTERRUPTED".equals(v)) {
            v = "INTERRUMPIDA";
        }
        if (!ESTADOS.contains(v)) {
            throw new MensajeInvalidoException("estado_ruta desconocido: " + valor);
        }
        return v;
    }
}
