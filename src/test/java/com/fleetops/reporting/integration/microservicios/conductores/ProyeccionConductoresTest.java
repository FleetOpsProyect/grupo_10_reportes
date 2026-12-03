package com.fleetops.reporting.integration.microservicios.conductores;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fleetops.reporting.PostgresDePrueba;
import com.fleetops.reporting.application.VentanaTiempo;
import com.fleetops.reporting.application.kpi.flota.ConductoresEstado;
import com.fleetops.reporting.integration.messaging.MensajeInvalidoException;
import com.fleetops.reporting.integration.messaging.SobreEvento;
import java.time.Instant;
import java.time.OffsetDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.json.JsonMapper;

/** HU-03 criterio 6 contra PostgreSQL real: estado actual de conductores. */
class ProyeccionConductoresTest {

    private final JsonMapper json = JsonMapper.builder().build();
    private JdbcTemplate jdbc;
    private ManejadorConductor manejador;
    private LectorConductores lector;

    @BeforeEach
    void preparar() {
        jdbc = PostgresDePrueba.jdbcLimpio();
        manejador = new ManejadorConductor(jdbc);
        lector = new LectorConductores(jdbc);
    }

    private void activar(String id, String cuando) {
        estado(id, "driver_activated_event", cuando);
    }

    private void bloquear(String id, String cuando) {
        estado(id, "driver_blocked_event", cuando);
    }

    private void estado(String id, String tipo, String cuando) {
        manejador.aplicar(new SobreEvento("e-" + tipo + "-" + id + "-" + cuando, tipo, OffsetDateTime.parse(cuando),
                "drivers", null, json.readTree("""
                        {"driver_id":"%s","full_name":"Conductor %s"}""".formatted(id, id))));
    }

    private ConductoresEstado leer(String desde, String hasta) {
        return lector.leer(new VentanaTiempo(Instant.parse(desde), Instant.parse(hasta)));
    }

    @Test
    void cuentaHabilitadosYBloqueados() {
        activar("d1", "2026-11-10T09:00:00-05:00");
        activar("d2", "2026-11-11T09:00:00-05:00");
        bloquear("d3", "2026-11-12T09:00:00-05:00");

        ConductoresEstado e = leer("2026-11-01T05:00:00Z", "2026-12-01T05:00:00Z");

        assertThat(e.habilitados()).isEqualTo(2);
        assertThat(e.bloqueados()).isEqualTo(1);
    }

    @Test
    void elEstadoMasRecienteDelConductorGana() {
        // Un bloqueo posterior vence a una activación anterior.
        activar("d1", "2026-11-10T09:00:00-05:00");
        bloquear("d1", "2026-11-12T09:00:00-05:00");
        // Una activación posterior a un bloqueo devuelve al conductor.
        bloquear("d2", "2026-11-10T09:00:00-05:00");
        activar("d2", "2026-11-11T09:00:00-05:00");
        // Llegó fuera de orden: un evento con occurred_at anterior al guardado se ignora.
        activar("d1", "2026-11-11T09:00:00-05:00");

        ConductoresEstado e = leer("2026-11-01T05:00:00Z", "2026-12-01T05:00:00Z");

        assertThat(e.habilitados()).isEqualTo(1);  // d2
        assertThat(e.bloqueados()).isEqualTo(1);   // d1 sigue bloqueado
    }

    @Test
    void cuentaElEstadoActualSinImportarLaVentana() {
        activar("d1", "2026-01-05T09:00:00-05:00");   // mucho antes de la ventana
        bloquear("d2", "2026-12-30T09:00:00-05:00");  // después de la ventana

        ConductoresEstado e = leer("2026-11-01T05:00:00Z", "2026-12-01T05:00:00Z");

        assertThat(e.habilitados()).isEqualTo(1);
        assertThat(e.bloqueados()).isEqualTo(1);
    }

    @Test
    void unDriverIdFaltanteEsInvalido() {
        var evento = new SobreEvento("e", "driver_activated_event", OffsetDateTime.now(), "drivers", null,
                json.readTree("""
                        {"full_name":"Sin identificador"}"""));

        assertThatThrownBy(() -> manejador.aplicar(evento)).isInstanceOf(MensajeInvalidoException.class);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM proyeccion_conductores", Long.class)).isZero();
    }

    @Test
    void soloAtiendeLosDosEventosDeLaHu() {
        assertThat(manejador.tiposEvento())
                .containsExactly("driver_activated_event", "driver_blocked_event");
        assertThat(manejador.proyeccion()).isEqualTo("proyeccion_conductores");
    }
}
