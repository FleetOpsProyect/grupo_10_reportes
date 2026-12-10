package com.fleetops.reporting.integration.microservicios.mantenimiento;

import com.fleetops.reporting.integration.messaging.CamposEvento;
import com.fleetops.reporting.integration.messaging.ManejadorProyeccion;
import com.fleetops.reporting.integration.messaging.MensajeInvalidoException;
import com.fleetops.reporting.integration.messaging.SobreEvento;
import java.time.ZoneOffset;
import java.util.Locale;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/**
 * HU-04 · maintenance_completed_event (Mantenimiento, G3) → proyeccion_mantenimiento.
 * maintenance_order_id es único: si la misma orden llega dos veces con otro event_id, no se cuenta de nuevo.
 * Mantenimiento publica el identificador como maintenance_id; se acepta también maintenance_order_id.
 */
@Component
public class ManejadorMantenimientoCompletado extends ManejadorProyeccion {

    public ManejadorMantenimientoCompletado(JdbcTemplate jdbc) {
        super(jdbc, "proyeccion_mantenimiento", "maintenance_completed_event");
    }

    @Override
    public void aplicar(SobreEvento evento) {
        JsonNode d = evento.data();
        jdbc.update("INSERT INTO proyeccion_mantenimiento (maintenance_order_id, vehicle_id, maintenance_type, "
                        + "incident_id, completed_at) VALUES (?, ?, ?, ?, ?) ON CONFLICT (maintenance_order_id) DO NOTHING",
                CamposEvento.identificador(d, CamposEvento.campo(d, "maintenance_order_id", "maintenance_id")),
                CamposEvento.texto(d, "vehicle_id"),
                tipo(CamposEvento.texto(d, "maintenance_type")),
                CamposEvento.textoOpcional(d, "incident_id"),
                CamposEvento.fecha(d, "completed_at").withOffsetSameInstant(ZoneOffset.UTC));
    }

    /** Solo PREVENTIVE o CORRECTIVE (se aceptan también en español); otro valor es un mensaje inválido. */
    static String tipo(String valor) {
        return switch (valor.toUpperCase(Locale.ROOT)) {
            case "PREVENTIVE", "PREVENTIVO" -> "PREVENTIVE";
            case "CORRECTIVE", "CORRECTIVO" -> "CORRECTIVE";
            default -> throw new MensajeInvalidoException("maintenance_type desconocido: " + valor);
        };
    }
}
