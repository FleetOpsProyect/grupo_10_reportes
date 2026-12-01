package com.fleetops.reporting.integration.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fleetops.reporting.PostgresDePrueba;
import com.fleetops.reporting.application.VentanaTiempo;
import com.fleetops.reporting.application.kpi.alertas.AlertasPeriodo;
import com.fleetops.reporting.integration.messaging.ManejadorNotificacion;
import com.fleetops.reporting.integration.messaging.MensajeInvalidoException;
import com.fleetops.reporting.integration.messaging.SobreEvento;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.json.JsonMapper;

/** HU-08 contra PostgreSQL real: una fila por notificación y tiempo de atención por alerta. */
class ProyeccionAlertasTest {

    private final JsonMapper json = JsonMapper.builder().build();
    private final VentanaTiempo noviembre = new VentanaTiempo(Instant.parse("2026-11-01T05:00:00Z"),
            Instant.parse("2026-12-01T05:00:00Z"));
    private JdbcTemplate jdbc;
    private ManejadorNotificacion manejador;
    private LectorAlertas lector;

    @BeforeEach
    void preparar() {
        jdbc = PostgresDePrueba.jdbcLimpio();
        manejador = new ManejadorNotificacion(jdbc);
        lector = new LectorAlertas(jdbc);
    }

    private void evento(String tipo, String data) {
        manejador.aplicar(new SobreEvento("e-" + System.nanoTime(), tipo, OffsetDateTime.parse("2026-11-10T10:00:00-05:00"),
                "notification", null, json.readTree(data)));
    }

    private void creada(String notificacion, String alerta, String severidad, String cuando) {
        evento("notification_created_event", """
                {"notification_id":"%s","alert_id":"%s","type":"INCIDENT","severity":"%s","recipient_role":"FLEET_ADMINISTRATOR",
                 "reference_id":"r","origin":"EVENT","source_event_id":"s","created_at":"%s"}"""
                .formatted(notificacion, alerta, severidad, cuando));
    }

    private void atendida(String notificacion, String alerta, String cuando) {
        evento("notification_acknowledged_event", """
                {"notification_id":"%s","alert_id":"%s","severity":"CRITICAL","acknowledged_at":"%s"}"""
                .formatted(notificacion, alerta, cuando));
    }

    @Test
    void cuentaAlertasDistintasEnviosYTiempoDeAtencion() {
        // Una alerta crítica con dos notificaciones (administrador y técnico): cuenta una sola vez
        creada("n1", "a1", "CRITICAL", "2026-11-10T10:00:00-05:00");
        creada("n2", "a1", "CRITICAL", "2026-11-10T10:00:00-05:00");
        creada("n3", "a2", "INFO", "2026-11-11T10:00:00-05:00");
        evento("notification_sent_event", "{\"notification_id\":\"n1\",\"alert_id\":\"a1\",\"sent_at\":\"2026-11-10T10:00:10-05:00\",\"delivery_attempts\":1}");
        evento("notification_failed_event", "{\"notification_id\":\"n2\",\"alert_id\":\"a1\",\"failure_reason\":\"PROVIDER_UNAVAILABLE\",\"delivery_attempts\":3,\"failed_at\":\"2026-11-10T10:12:00-05:00\"}");
        // Atender la alerta atiende sus dos notificaciones; cuenta la primera atención: 30 minutos
        atendida("n1", "a1", "2026-11-10T10:30:00-05:00");
        atendida("n2", "a1", "2026-11-10T10:45:00-05:00");

        AlertasPeriodo a = lector.leer(noviembre);

        assertThat(a.alertasPorSeveridad()).containsEntry("CRITICAL", 1L).containsEntry("INFO", 1L);
        assertThat(a.envios()).containsEntry("SENT", 1L).containsEntry("FAILED", 1L).containsEntry("PENDING", 1L);
        assertThat(a.atencionPorSeveridad()).containsEntry("CRITICAL", new BigDecimal("30.0"));
        assertThat(a.atencionGeneral()).isEqualTo(new BigDecimal("30.0"));
    }

    @Test
    void unFalloQueLlegaDespuesDeUnEnvioExitosoNoLoPisa() {
        creada("n1", "a1", "WARNING", "2026-11-10T10:00:00-05:00");
        evento("notification_sent_event", "{\"notification_id\":\"n1\",\"alert_id\":\"a1\",\"sent_at\":\"2026-11-10T10:00:10-05:00\"}");
        evento("notification_failed_event", "{\"notification_id\":\"n1\",\"alert_id\":\"a1\",\"failed_at\":\"2026-11-10T10:05:00-05:00\"}");

        assertThat(jdbc.queryForObject("SELECT delivery_status FROM proyeccion_alertas", String.class)).isEqualTo("SENT");
    }

    @Test
    void guardaLaAtencionMasAntiguaAunqueLlegueDespues() {
        creada("n1", "a1", "CRITICAL", "2026-11-10T10:00:00-05:00");
        atendida("n1", "a1", "2026-11-10T10:45:00-05:00");
        atendida("n1", "a1", "2026-11-10T10:30:00-05:00");

        assertThat(lector.leer(noviembre).atencionGeneral()).isEqualTo(new BigDecimal("30.0"));
    }

    @Test
    void unaAlertaCuentaEnElMesDeSuPrimeraCreacion() {
        // La alerta a1 se creó el 31 de octubre (n1) y tuvo otra notificación el 1 de noviembre (n2)
        creada("n1", "a1", "WARNING", "2026-10-31T23:00:00-05:00");
        creada("n2", "a1", "WARNING", "2026-11-01T01:00:00-05:00");

        AlertasPeriodo a = lector.leer(noviembre);

        assertThat(a.alertasPorSeveridad()).isEmpty();
        // Los envíos sí se cuentan por notificación creada en la ventana
        assertThat(a.envios()).containsEntry("PENDING", 1L);
    }

    @Test
    void unaAtencionAnteriorALaCreacionDejaElPromedioEnNull() {
        creada("n1", "a1", "CRITICAL", "2026-11-10T10:00:00-05:00");
        atendida("n1", "a1", "2026-11-10T09:00:00-05:00");
        creada("n2", "a2", "INFO", "2026-11-10T10:00:00-05:00");
        atendida("n2", "a2", "2026-11-10T10:20:00-05:00");

        AlertasPeriodo a = lector.leer(noviembre);

        assertThat(a.atencionGeneral()).isNull();
        assertThat(a.atencionPorSeveridad()).containsEntry("CRITICAL", null).containsEntry("INFO", new BigDecimal("20.0"));
    }

    @Test
    void unaAlertaCreadaSinSeveridadQuedaConClaveNull() {
        evento("notification_created_event", """
                {"notification_id":"n1","alert_id":"a1","type":"INCIDENT","created_at":"2026-11-10T10:00:00-05:00"}""");

        assertThat(lector.leer(noviembre).alertasPorSeveridad()).containsEntry(null, 1L);
    }

    @Test
    void sinAlertasAtendidasElTiempoEsNull() {
        creada("n1", "a1", "INFO", "2026-11-10T10:00:00-05:00");

        AlertasPeriodo a = lector.leer(noviembre);

        assertThat(a.atencionGeneral()).isNull();
        assertThat(a.atencionPorSeveridad()).isEmpty();
    }

    @Test
    void unEventoSinNotificationIdEsInvalido() {
        assertThatThrownBy(() -> evento("notification_created_event", "{\"alert_id\":\"a\"}"))
                .isInstanceOf(MensajeInvalidoException.class);
        assertThatThrownBy(() -> evento("notification_otro_event", "{\"notification_id\":\"n\",\"alert_id\":\"a\"}"))
                .isInstanceOf(MensajeInvalidoException.class);
        assertThat(manejador.tiposEvento()).hasSize(4);
        assertThatThrownBy(() -> creada("n9", "a9", "URGENTE", "2026-11-10T10:00:00-05:00"))
                .isInstanceOf(MensajeInvalidoException.class);
    }
}
