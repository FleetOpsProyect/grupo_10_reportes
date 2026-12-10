package com.fleetops.reporting.integration.microservicios.mantenimiento;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fleetops.reporting.PostgresDePrueba;
import com.fleetops.reporting.application.VentanaTiempo;
import com.fleetops.reporting.application.kpi.mantenimiento.MantenimientoPeriodo;
import com.fleetops.reporting.integration.messaging.MensajeInvalidoException;
import com.fleetops.reporting.integration.messaging.SobreEvento;
import java.time.Instant;
import java.time.OffsetDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.json.JsonMapper;

/** HU-04 contra PostgreSQL real. */
class ProyeccionMantenimientoTest {

    private final JsonMapper json = JsonMapper.builder().build();
    private JdbcTemplate jdbc;
    private ManejadorMantenimientoCompletado manejador;
    private LectorMantenimiento lector;

    @BeforeEach
    void preparar() {
        jdbc = PostgresDePrueba.jdbcLimpio();
        manejador = new ManejadorMantenimientoCompletado(jdbc);
        lector = new LectorMantenimiento(jdbc);
    }

    private void completar(String orden, String vehiculo, String tipo, String cuando) {
        manejador.aplicar(new SobreEvento("e-" + orden, "maintenance_completed_event", OffsetDateTime.parse(cuando),
                "maintenance", null, json.readTree("""
                        {"maintenance_order_id":"%s","vehicle_id":"%s","maintenance_type":"%s","incident_id":null,
                         "completed_at":"%s"}""".formatted(orden, vehiculo, tipo, cuando))));
    }

    @Test
    void cuentaPorTipoYTopDeVehiculosSoloDentroDeLaVentana() {
        completar("o1", "V1", "PREVENTIVE", "2026-11-10T10:00:00-05:00");
        completar("o2", "V1", "CORRECTIVE", "2026-11-11T10:00:00-05:00");
        completar("o3", "V2", "preventive", "2026-11-12T10:00:00-05:00");
        completar("o4", "V3", "PREVENTIVE", "2026-10-01T10:00:00-05:00");  // fuera de la ventana
        completar("o1", "V1", "PREVENTIVE", "2026-11-10T10:00:00-05:00");  // la misma orden otra vez

        MantenimientoPeriodo m = lector.leer(new VentanaTiempo(Instant.parse("2026-11-01T05:00:00Z"),
                Instant.parse("2026-12-01T05:00:00Z")));

        assertThat(m.completadosPorTipo()).containsEntry("PREVENTIVE", 2L).containsEntry("CORRECTIVE", 1L);
        assertThat(m.topVehiculos()).extracting(MantenimientoPeriodo.VehiculoOrdenes::vehicleId).containsExactly("V1", "V2");
        assertThat(m.topVehiculos().getFirst().ordenes()).isEqualTo(2);
    }

    @Test
    void elTipoSeNormalizaYUnoDesconocidoEsInvalido() {
        completar("o1", "V1", "correctivo", "2026-11-10T10:00:00-05:00");

        assertThat(jdbc.queryForObject("SELECT maintenance_type FROM proyeccion_mantenimiento", String.class))
                .isEqualTo("CORRECTIVE");
        assertThatThrownBy(() -> completar("o2", "V1", "PREDICTIVE", "2026-11-10T10:00:00-05:00"))
                .isInstanceOf(MensajeInvalidoException.class);
    }

    @Test
    void aceptaElIdentificadorComoMaintenanceIdTalComoLoPublicaMantenimiento() {
        manejador.aplicar(new SobreEvento("e-g3", "maintenance_completed_event",
                OffsetDateTime.parse("2026-12-09T21:25:00Z"), "maintenance", null, json.readTree("""
                        {"maintenance_id":"33333333-3333-4333-8333-333333333333",
                         "vehicle_id":"44444444-4444-4444-8444-444444444444",
                         "maintenance_type":"PREVENTIVO","completed_at":"2026-12-09T21:25:00Z"}""")));

        assertThat(jdbc.queryForObject("SELECT maintenance_order_id FROM proyeccion_mantenimiento", String.class))
                .isEqualTo("33333333-3333-4333-8333-333333333333");
    }

    @Test
    void sinIdentificadorDeOrdenEsInvalido() {
        var evento = new SobreEvento("e", "maintenance_completed_event", OffsetDateTime.now(), "maintenance", null,
                json.readTree("{\"vehicle_id\":\"V\",\"maintenance_type\":\"PREVENTIVE\","
                        + "\"completed_at\":\"2026-12-09T21:25:00Z\"}"));

        assertThatThrownBy(() -> manejador.aplicar(evento)).isInstanceOf(MensajeInvalidoException.class)
                .hasMessageContaining("maintenance_order_id");
    }

    @Test
    void unIdentificadorQueNoEsCadenaEsInvalido() {
        var evento = new SobreEvento("e", "maintenance_completed_event", OffsetDateTime.now(), "maintenance", null,
                json.readTree("{\"maintenance_id\":true,\"vehicle_id\":\"V\",\"maintenance_type\":\"PREVENTIVE\","
                        + "\"completed_at\":\"2026-12-09T21:25:00Z\"}"));

        assertThatThrownBy(() -> manejador.aplicar(evento)).isInstanceOf(MensajeInvalidoException.class)
                .hasMessageContaining("maintenance_id");
    }

    @Test
    void sinCompletedAtEsInvalido() {
        var evento = new SobreEvento("e", "maintenance_completed_event", OffsetDateTime.now(), "maintenance", null,
                json.readTree("{\"maintenance_order_id\":\"o\",\"vehicle_id\":\"V\",\"maintenance_type\":\"PREVENTIVE\"}"));

        assertThatThrownBy(() -> manejador.aplicar(evento)).isInstanceOf(MensajeInvalidoException.class);
    }
}
