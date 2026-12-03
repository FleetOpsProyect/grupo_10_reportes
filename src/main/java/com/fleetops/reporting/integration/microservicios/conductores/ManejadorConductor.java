package com.fleetops.reporting.integration.microservicios.conductores;

import com.fleetops.reporting.integration.messaging.CamposEvento;
import com.fleetops.reporting.integration.messaging.ManejadorProyeccion;
import com.fleetops.reporting.integration.messaging.MensajeInvalidoException;
import com.fleetops.reporting.integration.messaging.SobreEvento;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/**
 * HU-03 criterio 6 · driver_activated_event y driver_blocked_event (Conductores, G9) → proyeccion_conductores.
 * <p>
 * Una fila por conductor con su estado vigente. El upsert solo pisa si el evento es más reciente o igual que el
 * guardado: un evento que llegó fuera de orden (occurred_at anterior) se ignora, sin perder el estado actual.
 * El event_id repetido ya lo descarta {@code ProcesadorEventos} con eventos_procesados.
 */
@Component
public class ManejadorConductor extends ManejadorProyeccion {

    private static final Logger log = LoggerFactory.getLogger(ManejadorConductor.class);

    private static final String ACTIVADO = "driver_activated_event";
    private static final String BLOQUEADO = "driver_blocked_event";

    public ManejadorConductor(JdbcTemplate jdbc) {
        super(jdbc, "proyeccion_conductores", ACTIVADO, BLOQUEADO);
    }

    @Override
    public void aplicar(SobreEvento evento) {
        if (!ACTIVADO.equals(evento.eventType()) && !BLOQUEADO.equals(evento.eventType())) {
            throw new MensajeInvalidoException("event_type desconocido: " + evento.eventType());
        }
        JsonNode d = evento.data();
        String driverId = CamposEvento.texto(d, "driver_id");
        String status = ACTIVADO.equals(evento.eventType()) ? "ACTIVE" : "BLOCKED";
        int filas = jdbc.update("INSERT INTO proyeccion_conductores (driver_id, full_name, status, occurred_at) "
                        + "VALUES (?, ?, ?, ?) ON CONFLICT (driver_id) DO UPDATE "
                        + "SET full_name = EXCLUDED.full_name, status = EXCLUDED.status, "
                        + "occurred_at = EXCLUDED.occurred_at "
                        + "WHERE proyeccion_conductores.occurred_at <= EXCLUDED.occurred_at",
                driverId, CamposEvento.textoOpcional(d, "full_name"), status, evento.occurredAt());
        if (filas == 0) {
            log.atInfo().addKeyValue("event_id", evento.eventId()).addKeyValue("driver_id", driverId)
                    .log("Evento de conductor fuera de orden ({} ≤ el guardado): se ignora", evento.occurredAt());
        }
    }
}
