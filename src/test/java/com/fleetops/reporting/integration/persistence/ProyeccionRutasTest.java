package com.fleetops.reporting.integration.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fleetops.reporting.PostgresDePrueba;
import com.fleetops.reporting.application.VentanaTiempo;
import com.fleetops.reporting.application.kpi.uso.UsoPeriodo;
import com.fleetops.reporting.integration.messaging.ManejadorRutaFinalizada;
import com.fleetops.reporting.integration.messaging.ManejadorRutaIniciada;
import com.fleetops.reporting.integration.messaging.MensajeInvalidoException;
import com.fleetops.reporting.integration.messaging.SobreEvento;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.json.JsonMapper;

/** HU-06 contra PostgreSQL real: rutas de Telemetría (G6). */
class ProyeccionRutasTest {

    private final JsonMapper json = JsonMapper.builder().build();
    private final VentanaTiempo noviembre = new VentanaTiempo(Instant.parse("2026-11-01T05:00:00Z"),
            Instant.parse("2026-12-01T05:00:00Z"));
    private JdbcTemplate jdbc;
    private ManejadorRutaIniciada iniciada;
    private ManejadorRutaFinalizada finalizada;
    private LectorRutas lector;

    @BeforeEach
    void preparar() {
        jdbc = PostgresDePrueba.jdbcLimpio();
        iniciada = new ManejadorRutaIniciada(jdbc);
        finalizada = new ManejadorRutaFinalizada(jdbc);
        lector = new LectorRutas(jdbc);
    }

    private void inicia(String ruta, String hora) {
        iniciada.aplicar(new SobreEvento("i-" + ruta, "RutaIniciadaEvent", OffsetDateTime.parse(hora), "telemetria", null,
                json.readTree("""
                        {"ruta_id":"%s","asignacion_id":"a-%s","vehiculo_id":"V1","hora_inicio":"%s"}"""
                        .formatted(ruta, ruta, hora))));
    }

    private void termina(String ruta, String km, String estado, String inicio, String fin) {
        finalizada.aplicar(new SobreEvento("f-" + ruta + estado, "RutaFinalizadaEvent", OffsetDateTime.parse(fin),
                "telemetria", null, json.readTree("""
                        {"ruta_id":"%s","asignacion_id":"a","vehiculo_id":"V1","distancia_recorrida_km":%s,
                         "estado_ruta":"%s","hora_inicio":"%s","hora_fin":"%s"}""".formatted(ruta, km, estado, inicio, fin))));
    }

    @Test
    void sumaKmCuentaRutasYCalculaLaDuracionPromedio() {
        inicia("r1", "2026-11-10T08:00:00-05:00");
        termina("r1", "40.0", "FINALIZADA", "2026-11-10T08:00:00-05:00", "2026-11-10T09:00:00-05:00");
        inicia("r2", "2026-11-11T08:00:00-05:00");
        termina("r2", "10.5", "INTERRUMPIDA", "2026-11-11T08:00:00-05:00", "2026-11-11T08:20:00-05:00");
        inicia("r3", "2026-11-12T08:00:00-05:00");                      // sigue en curso
        termina("r4", "20.0", "FINALIZADA", "2026-11-13T08:00:00-05:00", "2026-11-13T08:30:00-05:00");  // sin inicio
        termina("r1", "999", "FINALIZADA", "2026-11-10T08:00:00-05:00", "2026-11-10T10:00:00-05:00");   // repetido

        UsoPeriodo u = lector.leer(noviembre);

        assertThat(u.kmRecorridos()).isEqualTo(new BigDecimal("70.50"));
        assertThat(u.rutasIniciadas()).isEqualTo(4);
        assertThat(u.rutasFinalizadas()).isEqualTo(2);
        assertThat(u.rutasInterrumpidas()).isEqualTo(1);
        // (60 + 30) / 2 minutos; las interrumpidas no cuentan en la duración
        assertThat(u.duracionPromedioMinutos()).isEqualTo(new BigDecimal("45.0"));
    }

    @Test
    void unInicioQueLlegaDespuesDelFinNoReabreLaRuta() {
        termina("r1", "40.0", "FINALIZADA", "2026-11-10T08:00:00-05:00", "2026-11-10T09:00:00-05:00");
        inicia("r1", "2026-11-10T08:00:00-05:00");

        assertThat(jdbc.queryForObject("SELECT estado_ruta FROM proyeccion_rutas WHERE ruta_id = 'r1'", String.class))
                .isEqualTo("FINALIZADA");
    }

    @Test
    void aceptaLosNombresEnInglesYRechazaUnEstadoDesconocido() {
        finalizada.aplicar(new SobreEvento("e1", "route_finished_event", OffsetDateTime.parse("2026-11-10T09:00:00-05:00"),
                "telemetria", null, json.readTree("""
                        {"route_id":"r9","vehicle_id":"V2","distance_km":12.0,"route_status":"INTERRUPTED",
                         "finished_at":"2026-11-10T09:00:00-05:00"}""")));
        var malo = new SobreEvento("e2", "RutaFinalizadaEvent", OffsetDateTime.now(), "telemetria", null, json.readTree("""
                {"ruta_id":"r8","vehiculo_id":"V2","distancia_recorrida_km":1,"estado_ruta":"PERDIDA",
                 "hora_fin":"2026-11-10T09:00:00-05:00"}"""));

        assertThat(lector.leer(noviembre).rutasInterrumpidas()).isEqualTo(1);
        assertThat(finalizada.tiposEvento()).contains("route_finished_event");
        assertThat(iniciada.tiposEvento()).contains("route_started_event");
        assertThatThrownBy(() -> finalizada.aplicar(malo)).isInstanceOf(MensajeInvalidoException.class);
    }

    @Test
    void unFinSinHoraDeInicioSeCompletaConElInicioQueLlegaDespues() {
        finalizada.aplicar(new SobreEvento("f-r7", "RutaFinalizadaEvent", OffsetDateTime.parse("2026-11-10T09:00:00-05:00"),
                "telemetria", null, json.readTree("""
                        {"ruta_id":"r7","vehiculo_id":"V1","distancia_recorrida_km":15.0,"estado_ruta":"FINALIZADA",
                         "hora_fin":"2026-11-10T09:00:00-05:00"}""")));
        inicia("r7", "2026-11-10T08:30:00-05:00");

        UsoPeriodo u = lector.leer(noviembre);

        assertThat(jdbc.queryForObject("SELECT estado_ruta FROM proyeccion_rutas WHERE ruta_id = 'r7'", String.class))
                .isEqualTo("FINALIZADA");
        assertThat(u.rutasIniciadas()).isEqualTo(1);
        assertThat(u.duracionPromedioMinutos()).isEqualTo(new BigDecimal("30.0"));
        assertThat(u.kmRecorridos()).isEqualTo(new BigDecimal("15.00"));
    }

    @Test
    void unaDistanciaNegativaEsInvalida() {
        assertThatThrownBy(() -> termina("r5", "-3.0", "FINALIZADA", "2026-11-10T08:00:00-05:00", "2026-11-10T09:00:00-05:00"))
                .isInstanceOf(MensajeInvalidoException.class);
    }

    @Test
    void sinRutasLosConteosSonCeroYLaDuracionNull() {
        UsoPeriodo u = lector.leer(noviembre);

        assertThat(u.kmRecorridos()).isEqualTo(new BigDecimal("0.00"));
        assertThat(u.rutasIniciadas()).isZero();
        assertThat(u.duracionPromedioMinutos()).isNull();
    }
}
