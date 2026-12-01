package com.fleetops.reporting.integration.microservicios.vehiculos;

import com.fleetops.reporting.integration.messaging.CamposEvento;
import com.fleetops.reporting.integration.messaging.ManejadorProyeccion;
import com.fleetops.reporting.integration.messaging.SobreEvento;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/**
 * HU-03 · vehicle_status_changed_event (Vehículos, G7) → proyeccion_estado_vehiculo.
 * <p>
 * Cierra el tramo vigente del vehículo y abre uno nuevo. Si llega un evento con version_number menor o igual al
 * último aplicado para ese vehículo, llegó fuera de orden y se ignora (criterio 6). La fila de version_vehiculo se
 * bloquea con FOR UPDATE para que dos eventos del mismo vehículo no se apliquen a la vez.
 */
@Component
public class ManejadorEstadoVehiculo extends ManejadorProyeccion {

    private static final Logger log = LoggerFactory.getLogger(ManejadorEstadoVehiculo.class);

    public ManejadorEstadoVehiculo(JdbcTemplate jdbc) {
        super(jdbc, "proyeccion_estado_vehiculo", "vehicle_status_changed_event");
    }

    @Override
    public void aplicar(SobreEvento evento) {
        JsonNode d = evento.data();
        String vehicleId = CamposEvento.texto(d, "vehicle_id");
        String status = CamposEvento.texto(d, "status");
        boolean asignable = CamposEvento.booleano(d, "is_assignable");
        long version = CamposEvento.entero(d, "version_number");
        OffsetDateTime cuando = evento.occurredAt().withOffsetSameInstant(ZoneOffset.UTC);

        jdbc.update("INSERT INTO version_vehiculo (vehicle_id, version_number) VALUES (?, -1) ON CONFLICT DO NOTHING",
                vehicleId);
        Long ultima = jdbc.queryForObject("SELECT version_number FROM version_vehiculo WHERE vehicle_id = ? FOR UPDATE",
                Long.class, vehicleId);
        if (ultima != null && version <= ultima) {
            log.atInfo().addKeyValue("event_id", evento.eventId()).addKeyValue("vehicle_id", vehicleId)
                    .log("Evento de estado fuera de orden (versión {} ≤ {}): se ignora", version, ultima);
            return;
        }
        jdbc.update("UPDATE version_vehiculo SET version_number = ? WHERE vehicle_id = ?", version, vehicleId);
        // Una versión mayor con occurred_at anterior al inicio del tramo vigente es una inconsistencia del emisor:
        // el nuevo tramo empieza donde empezó el vigente, para que los tramos nunca se solapen ni se cuenten dos veces.
        OffsetDateTime desdeVigente = jdbc.query(
                "SELECT desde FROM proyeccion_estado_vehiculo WHERE vehicle_id = ? AND hasta IS NULL",
                rs -> rs.next() ? rs.getObject("desde", OffsetDateTime.class) : null, vehicleId);
        if (desdeVigente != null && cuando.isBefore(desdeVigente)) {
            log.atWarn().addKeyValue("event_id", evento.eventId()).addKeyValue("vehicle_id", vehicleId)
                    .log("Evento de estado con fecha anterior al tramo vigente: se ajusta a {}", desdeVigente);
            cuando = desdeVigente;
        }
        jdbc.update("UPDATE proyeccion_estado_vehiculo SET hasta = ? WHERE vehicle_id = ? AND hasta IS NULL",
                cuando, vehicleId);
        jdbc.update("INSERT INTO proyeccion_estado_vehiculo (vehicle_id, status, is_assignable, desde, version_number) "
                + "VALUES (?, ?, ?, ?, ?)", vehicleId, status, asignable, cuando, version);
    }
}
