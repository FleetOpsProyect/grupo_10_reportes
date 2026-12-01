package com.fleetops.reporting.integration.microservicios.notificaciones;

import com.fleetops.reporting.integration.messaging.CamposEvento;
import com.fleetops.reporting.integration.messaging.ManejadorProyeccion;
import com.fleetops.reporting.integration.messaging.MensajeInvalidoException;
import com.fleetops.reporting.integration.messaging.SobreEvento;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Locale;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/**
 * HU-08 · notification_created/sent/failed/acknowledged_event (Notificaciones, G4, cola FIFO) → proyeccion_alertas,
 * una fila por notification_id. Cada evento actualiza solo sus columnas (upsert), así un desorden no pierde datos:
 * <ul>
 *   <li>created: alert_id, type, severity y created_at.</li>
 *   <li>sent / failed: delivery_status y la fecha; failed nunca pisa un envío exitoso.</li>
 *   <li>acknowledged: se queda con la fecha de atención más antigua (least ignora los null), llegue en el orden que llegue.</li>
 * </ul>
 */
@Component
public class ManejadorNotificacion extends ManejadorProyeccion {

    static final String CREADA = "notification_created_event";
    static final String ENVIADA = "notification_sent_event";
    static final String FALLIDA = "notification_failed_event";
    static final String ATENDIDA = "notification_acknowledged_event";
    private static final Set<String> SEVERIDADES = Set.of("INFO", "WARNING", "CRITICAL");

    public ManejadorNotificacion(JdbcTemplate jdbc) {
        super(jdbc, "proyeccion_alertas", CREADA, ENVIADA, FALLIDA, ATENDIDA);
    }

    @Override
    public void aplicar(SobreEvento evento) {
        JsonNode d = evento.data();
        String notificacion = CamposEvento.texto(d, "notification_id");
        String alerta = CamposEvento.texto(d, "alert_id");
        switch (evento.eventType()) {
            case CREADA -> jdbc.update("""
                            INSERT INTO proyeccion_alertas (notification_id, alert_id, type, severity, created_at)
                            VALUES (?, ?, ?, ?, ?)
                            ON CONFLICT (notification_id) DO UPDATE SET alert_id = excluded.alert_id,
                                type = excluded.type, severity = excluded.severity, created_at = excluded.created_at""",
                    notificacion, alerta, CamposEvento.textoOpcional(d, "type"), severidad(d),
                    utc(CamposEvento.fecha(d, "created_at")));
            case ENVIADA -> jdbc.update("""
                            INSERT INTO proyeccion_alertas (notification_id, alert_id, delivery_status, sent_at)
                            VALUES (?, ?, 'SENT', ?)
                            ON CONFLICT (notification_id) DO UPDATE SET delivery_status = 'SENT',
                                sent_at = excluded.sent_at""",
                    notificacion, alerta, utc(CamposEvento.fecha(d, "sent_at")));
            case FALLIDA -> jdbc.update("""
                            INSERT INTO proyeccion_alertas (notification_id, alert_id, delivery_status, failed_at)
                            VALUES (?, ?, 'FAILED', ?)
                            ON CONFLICT (notification_id) DO UPDATE SET failed_at = excluded.failed_at,
                                delivery_status = CASE WHEN proyeccion_alertas.delivery_status = 'SENT'
                                                       THEN 'SENT' ELSE 'FAILED' END""",
                    notificacion, alerta, utc(CamposEvento.fecha(d, "failed_at")));
            case ATENDIDA -> jdbc.update("""
                            INSERT INTO proyeccion_alertas (notification_id, alert_id, severity, acknowledged_at)
                            VALUES (?, ?, ?, ?)
                            ON CONFLICT (notification_id) DO UPDATE SET
                                acknowledged_at = least(proyeccion_alertas.acknowledged_at, excluded.acknowledged_at),
                                severity = coalesce(proyeccion_alertas.severity, excluded.severity)""",
                    notificacion, alerta, severidad(d), utc(CamposEvento.fecha(d, "acknowledged_at")));
            default -> throw new MensajeInvalidoException("evento de notificaciones desconocido: " + evento.eventType());
        }
    }

    /** INFO, WARNING o CRITICAL; otro valor es un mensaje inválido (no se cuenta en una severidad inexistente). */
    private static String severidad(JsonNode d) {
        String valor = CamposEvento.textoOpcional(d, "severity");
        if (valor == null) {
            return null;
        }
        String normalizada = valor.toUpperCase(Locale.ROOT);
        if (!SEVERIDADES.contains(normalizada)) {
            throw new MensajeInvalidoException("severity desconocida: " + valor);
        }
        return normalizada;
    }

    private static OffsetDateTime utc(OffsetDateTime fecha) {
        return fecha.withOffsetSameInstant(ZoneOffset.UTC);
    }
}
