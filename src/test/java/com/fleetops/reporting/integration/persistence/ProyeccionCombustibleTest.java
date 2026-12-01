package com.fleetops.reporting.integration.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.fleetops.reporting.PostgresDePrueba;
import com.fleetops.reporting.application.VentanaTiempo;
import com.fleetops.reporting.application.kpi.combustible.CombustiblePeriodo;
import com.fleetops.reporting.integration.messaging.ManejadorTanqueo;
import com.fleetops.reporting.integration.messaging.SobreEvento;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.json.JsonMapper;

/** HU-05 contra PostgreSQL real. */
class ProyeccionCombustibleTest {

    private final JsonMapper json = JsonMapper.builder().build();
    private final VentanaTiempo noviembre = new VentanaTiempo(Instant.parse("2026-11-01T05:00:00Z"),
            Instant.parse("2026-12-01T05:00:00Z"));
    private JdbcTemplate jdbc;
    private ManejadorTanqueo manejador;
    private LectorCombustible lector;

    @BeforeEach
    void preparar() {
        jdbc = PostgresDePrueba.jdbcLimpio();
        manejador = new ManejadorTanqueo(jdbc);
        lector = new LectorCombustible(jdbc);
    }

    private void tanqueo(String id, String vehiculo, String costo, String galones, String rendimiento, boolean anomalo,
                         String cuando) {
        manejador.aplicar(new SobreEvento("e-" + id, "fuel_record_registered_event", OffsetDateTime.parse(cuando), "fuel",
                null, json.readTree("""
                        {"fuel_record_id":"%s","assignment_id":"a","vehicle_id":"%s","driver_id":"d","route_id":"r",
                         "gallons_purchased":%s,"total_cost":%s,"odometer_km":50300.0,"full_tank":true,
                         "efficiency_km_per_gallon":%s,"anomalous_consumption":%s,"recorded_at":"%s"}"""
                        .formatted(id, vehiculo, galones, costo, rendimiento, anomalo, cuando))));
    }

    @Test
    void sumaCostosGalonesYAnomaliasDeLaVentanaSinDuplicar() {
        tanqueo("f1", "V1", "165000.00", "10.000", "30.00", false, "2026-11-10T10:00:00-05:00");
        tanqueo("f2", "V1", "100000.50", "6.500", "20.00", true, "2026-11-11T10:00:00-05:00");
        tanqueo("f3", "V2", "50000.00", "3.000", "null", false, "2026-11-12T10:00:00-05:00");
        tanqueo("f4", "V3", "999999.00", "50.000", "10.00", true, "2026-10-12T10:00:00-05:00");  // fuera
        tanqueo("f1", "V1", "165000.00", "10.000", "30.00", false, "2026-11-10T10:00:00-05:00");  // repetido

        CombustiblePeriodo c = lector.leer(noviembre);

        assertThat(c.costoTotal()).isEqualTo(new BigDecimal("315000.50"));
        assertThat(c.galonesTotales()).isEqualTo(new BigDecimal("19.500"));
        assertThat(c.registrosAnomalos()).isEqualTo(1);
        // Promedio solo de los rendimientos no nulos: (30 + 20) / 2
        assertThat(c.rendimientoPromedio()).isEqualTo(new BigDecimal("25.00"));
        assertThat(c.topCosto()).extracting(CombustiblePeriodo.VehiculoCosto::vehicleId).containsExactly("V1", "V2");
        assertThat(c.topAnomalias()).singleElement().extracting(CombustiblePeriodo.VehiculoAnomalias::vehicleId)
                .isEqualTo("V1");
    }

    @Test
    void unRendimientoComoTextoEsInvalidoYNoSeGuarda() {
        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                        tanqueo("f9", "V1", "1000.00", "1.000", "\"30.5\"", false, "2026-11-10T10:00:00-05:00"))
                .isInstanceOf(com.fleetops.reporting.integration.messaging.MensajeInvalidoException.class);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM proyeccion_combustible", Long.class)).isZero();
    }

    @Test
    void sinTanqueosLosTotalesSonCeroYElRendimientoNull() {
        CombustiblePeriodo c = lector.leer(noviembre);

        assertThat(c.costoTotal()).isEqualTo(new BigDecimal("0.00"));
        assertThat(c.registrosAnomalos()).isZero();
        assertThat(c.rendimientoPromedio()).isNull();
        assertThat(c.topCosto()).isEmpty();
    }
}
