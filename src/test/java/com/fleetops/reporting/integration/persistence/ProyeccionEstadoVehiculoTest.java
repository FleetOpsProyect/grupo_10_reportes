package com.fleetops.reporting.integration.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fleetops.reporting.PostgresDePrueba;
import com.fleetops.reporting.application.VentanaTiempo;
import com.fleetops.reporting.application.kpi.flota.FlotaPeriodo;
import com.fleetops.reporting.application.kpi.flota.VehiculoFueraServicio;
import com.fleetops.reporting.integration.messaging.ManejadorEstadoVehiculo;
import com.fleetops.reporting.integration.messaging.MensajeInvalidoException;
import com.fleetops.reporting.integration.messaging.SobreEvento;
import com.fleetops.reporting.config.AliasResumen;
import java.util.List;
import java.util.Map;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.json.JsonMapper;

/** HU-03 contra PostgreSQL real: el manejador arma los tramos y el lector calcula el período. */
class ProyeccionEstadoVehiculoTest {

    private static final Instant T0 = Instant.parse("2026-11-01T05:00:00Z");
    private final JsonMapper json = JsonMapper.builder().build();
    private JdbcTemplate jdbc;
    private ManejadorEstadoVehiculo manejador;
    private LectorEstadoVehiculos lector;

    @BeforeEach
    void preparar() {
        jdbc = PostgresDePrueba.jdbcLimpio();
        manejador = new ManejadorEstadoVehiculo(jdbc);
        lector = new LectorEstadoVehiculos(jdbc, AliasResumen.con(Map.of("vehiculos", Map.of("baja", List.of("RETIRED")))));
    }

    private SobreEvento evento(String vehiculo, String estado, boolean asignable, long version, int hora) {
        String data = """
                {"vehicle_id":"%s","previous_status":"ACTIVE","status":"%s","cause":{"type":"INCIDENT"},
                 "active_blocks":[],"is_assignable":%s,"version_number":%d}""".formatted(vehiculo, estado, asignable, version);
        return new SobreEvento("e-" + vehiculo + "-" + version, "vehicle_status_changed_event",
                OffsetDateTime.ofInstant(T0.plusSeconds(hora * 3600L), ZoneOffset.ofHours(-5)), "vehicle", null,
                json.readTree(data));
    }

    @Test
    void cadaCambioCierraElTramoAnteriorYAbreUnoNuevo() {
        manejador.aplicar(evento("V1", "ACTIVE", true, 1, 0));
        manejador.aplicar(evento("V1", "BLOCKED", false, 2, 6));

        assertThat(jdbc.queryForObject("SELECT count(*) FROM proyeccion_estado_vehiculo WHERE hasta IS NULL", Long.class))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT status FROM proyeccion_estado_vehiculo WHERE hasta IS NULL", String.class))
                .isEqualTo("BLOCKED");

        FlotaPeriodo f = lector.leer(new VentanaTiempo(T0, T0.plusSeconds(10 * 3600)));

        assertThat(f.porcentajeTiempoDisponible()).isEqualTo("60.0%");
        assertThat(f.topFueraDeServicio()).singleElement().extracting(VehiculoFueraServicio::estado).isEqualTo("BLOCKED");
    }

    @Test
    void unEventoConVersionMenorOIgualLlegoFueraDeOrdenYSeIgnora() {
        manejador.aplicar(evento("V1", "ACTIVE", true, 5, 0));
        manejador.aplicar(evento("V1", "BLOCKED", false, 4, 2));
        manejador.aplicar(evento("V1", "BLOCKED", false, 5, 3));

        assertThat(jdbc.queryForObject("SELECT count(*) FROM proyeccion_estado_vehiculo", Long.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT version_number FROM version_vehiculo WHERE vehicle_id = 'V1'", Long.class))
                .isEqualTo(5);
    }

    @Test
    void unPayloadSinCamposObligatoriosEsInvalido() {
        var sinVersion = new SobreEvento("e-x", "vehicle_status_changed_event", OffsetDateTime.now(), "vehicle", null,
                json.readTree("{\"vehicle_id\":\"V1\",\"status\":\"ACTIVE\",\"is_assignable\":true}"));

        assertThatThrownBy(() -> manejador.aplicar(sinVersion)).isInstanceOf(MensajeInvalidoException.class);
    }

    @Test
    void sinEventosElPorcentajeEsNullYElTopEstaVacio() {
        FlotaPeriodo f = lector.leer(new VentanaTiempo(T0, T0.plusSeconds(3600)));

        assertThat(f.porcentajeTiempoDisponible()).isNull();
        assertThat(f.topFueraDeServicio()).isEmpty();
    }

    @Test
    void unVehiculoDadoDeBajaDejaDeContarEnElPeriodo() {
        manejador.aplicar(evento("V1", "ACTIVE", true, 1, 0));
        manejador.aplicar(evento("V1", "RETIRED", false, 2, 5));

        FlotaPeriodo f = lector.leer(new VentanaTiempo(T0, T0.plusSeconds(10 * 3600)));

        // Solo cuentan las 5 h activas: la baja no es "tiempo fuera de servicio"
        assertThat(f.porcentajeTiempoDisponible()).isEqualTo("100.0%");
        assertThat(f.topFueraDeServicio()).isEmpty();
    }

    @Test
    void unaVersionMayorConFechaAnteriorNoSolapaElHistorial() {
        manejador.aplicar(evento("V1", "ACTIVE", true, 1, 4));
        manejador.aplicar(evento("V1", "BLOCKED", false, 2, 1));  // fecha anterior al tramo vigente

        FlotaPeriodo f = lector.leer(new VentanaTiempo(T0, T0.plusSeconds(10 * 3600)));

        // El tramo ACTIVE queda en 0 h y BLOCKED arranca en la hora 4: 6 h fuera de servicio, sin solapes
        assertThat(f.porcentajeTiempoDisponible()).isEqualTo("0.0%");
        assertThat(f.topFueraDeServicio().getFirst().horas()).hasToString("6.0");
    }
}
