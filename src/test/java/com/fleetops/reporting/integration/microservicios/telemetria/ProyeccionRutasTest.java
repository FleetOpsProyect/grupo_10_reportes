package com.fleetops.reporting.integration.microservicios.telemetria;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fleetops.reporting.PostgresDePrueba;
import com.fleetops.reporting.application.VentanaTiempo;
import com.fleetops.reporting.application.kpi.uso.UsoPeriodo;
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
        finalizada.aplicar(new SobreEvento("f-" + ruta + estado, "route_completed_event", OffsetDateTime.parse(fin),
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
        assertThat(finalizada.tiposEvento()).startsWith("route_completed_event").contains("route_finished_event");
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

    @Test
    void procesaElContratoRealDobleDeTelemetriaDesdeElSobreSqs() {
        var lectorSobre = new com.fleetops.reporting.integration.messaging.LectorSobreEvento(json);
        var diciembre = new VentanaTiempo(Instant.parse("2026-12-01T05:00:00Z"),
                Instant.parse("2026-12-02T05:00:00Z"));

        iniciada.aplicar(lectorSobre.leer("""
                {
                  "event_id": "4d46babb-b762-4fb5-af94-8eef35fb0a8d",
                  "event_type": "route_started_event",
                  "occurred_at": "2026-12-01T18:09:35-05:00",
                  "source": "telemetry",
                  "correlation_id": "e03fd556-f2b4-49ac-973a-7e9252b497ba",
                  "data": {
                    "route_id": "94752989-33c0-465d-b39c-679bb91ef3d8",
                    "assignment_id": "41c5460e-add4-4984-8f8a-c097948b0d1b",
                    "vehicle_id": "veh-1",
                    "driver_id": "11111111-2222-4333-8444-555555555555",
                    "route_status": "IN_PROGRESS",
                    "origin": { "latitude": 3.4516, "longitude": -76.532 },
                    "started_at": "2026-12-01T18:09:35-05:00"
                  },
                  "evento_id": "4d46babb-b762-4fb5-af94-8eef35fb0a8d",
                  "tipo_evento": "route_started_event",
                  "origen": "fleetops-telemetria",
                  "timestamp": "2026-12-01T23:09:35+00:00",
                  "version": "1.0",
                  "payload": {
                    "ruta_id": "94752989-33c0-465d-b39c-679bb91ef3d8",
                    "estado": "EN_CURSO"
                  }
                }"""));

        finalizada.aplicar(lectorSobre.leer("""
                {
                  "event_id": "103fd391-775d-4796-850d-6fc54ddab412",
                  "event_type": "route_completed_event",
                  "occurred_at": "2026-12-01T18:15:24-05:00",
                  "source": "telemetry",
                  "correlation_id": "55d7cf8b-d045-4947-adbb-eaa93ffc2b74",
                  "data": {
                    "route_id": "94752989-33c0-465d-b39c-679bb91ef3d8",
                    "assignment_id": "41c5460e-add4-4984-8f8a-c097948b0d1b",
                    "vehicle_id": "veh-1",
                    "driver_id": "11111111-2222-4333-8444-555555555555",
                    "route_status": "COMPLETED",
                    "started_at": "2026-12-01T18:09:35-05:00",
                    "finished_at": "2026-12-01T18:15:24-05:00",
                    "distance_km": 1.33
                  },
                  "payload": { "estado": "FINALIZADA", "distancia_recorrida_km": 1.33 }
                }"""));

        finalizada.aplicar(lectorSobre.leer("""
                {
                  "event_id": "7f12c9a1-4b3e-4d21-9a10-123456789abc",
                  "event_type": "route_completed_event",
                  "occurred_at": "2026-12-01T18:25:00-05:00",
                  "source": "telemetry",
                  "correlation_id": "corr-inc-302",
                  "data": {
                    "route_id": "22222222-2222-2222-2222-222222222222",
                    "assignment_id": "asig-inc-01",
                    "vehicle_id": "veh-1",
                    "driver_id": "11111111-2222-4333-8444-555555555555",
                    "route_status": "INTERRUPTED",
                    "started_at": "2026-12-01T18:10:00-05:00",
                    "finished_at": "2026-12-01T18:25:00-05:00",
                    "distance_km": 11.12
                  },
                  "payload": { "estado": "INTERRUMPIDA", "distancia_recorrida_km": 11.12 }
                }"""));

        UsoPeriodo u = lector.leer(diciembre);

        assertThat(u.kmRecorridos()).isEqualTo(new BigDecimal("12.45"));
        assertThat(u.rutasIniciadas()).isEqualTo(2);
        assertThat(u.rutasFinalizadas()).isEqualTo(1);
        assertThat(u.rutasInterrumpidas()).isEqualTo(1);
        // 5 min 49 s = 5.8166... min -> 5.8 min
        assertThat(u.duracionPromedioMinutos()).isEqualTo(new BigDecimal("5.8"));
    }
}
