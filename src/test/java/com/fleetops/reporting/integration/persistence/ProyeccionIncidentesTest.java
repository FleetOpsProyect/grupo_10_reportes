package com.fleetops.reporting.integration.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fleetops.reporting.PostgresDePrueba;
import com.fleetops.reporting.application.VentanaTiempo;
import com.fleetops.reporting.application.kpi.incidentes.IncidentesPeriodo;
import com.fleetops.reporting.application.kpi.incidentes.IncidentesPeriodo.VehiculoIncidentes;
import com.fleetops.reporting.integration.messaging.ManejadorIncidente;
import com.fleetops.reporting.integration.messaging.MensajeInvalidoException;
import com.fleetops.reporting.integration.messaging.SobreEvento;
import java.time.Instant;
import java.time.OffsetDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.json.JsonMapper;

/** HU-07 contra PostgreSQL real. */
class ProyeccionIncidentesTest {

    private final JsonMapper json = JsonMapper.builder().build();
    private JdbcTemplate jdbc;
    private ManejadorIncidente manejador;
    private LectorIncidentes lector;

    @BeforeEach
    void preparar() {
        jdbc = PostgresDePrueba.jdbcLimpio();
        manejador = new ManejadorIncidente(jdbc);
        lector = new LectorIncidentes(jdbc);
    }

    private void reportar(String id, String vehiculo, String severidad, String cuando) {
        manejador.aplicar(new SobreEvento("e-" + id, severidad + "_incident_reported_event", OffsetDateTime.parse(cuando),
                "incident", null, json.readTree("""
                        {"incident_id":"%s","assignment_id":"a","vehicle_id":"%s","driver_id":"d","severity":"%s",
                         "description":"x","reported_at":"%s"}""".formatted(id, vehiculo, severidad, cuando))));
    }

    @Test
    void cuentaLevesGravesYTopPorVehiculo() {
        reportar("i1", "V1", "minor", "2026-11-10T09:00:00-05:00");
        reportar("i2", "V1", "severe", "2026-11-11T09:00:00-05:00");
        reportar("i3", "V2", "minor", "2026-11-12T09:00:00-05:00");
        reportar("i4", "V3", "severe", "2026-10-12T09:00:00-05:00");  // fuera
        reportar("i1", "V1", "minor", "2026-11-10T09:00:00-05:00");  // repetido

        IncidentesPeriodo p = lector.leer(new VentanaTiempo(Instant.parse("2026-11-01T05:00:00Z"),
                Instant.parse("2026-12-01T05:00:00Z")));

        assertThat(p.leves()).isEqualTo(2);
        assertThat(p.graves()).isEqualTo(1);
        assertThat(p.topVehiculos()).containsExactly(new VehiculoIncidentes("V1", 1, 1), new VehiculoIncidentes("V2", 1, 0));
    }

    @Test
    void unaSeveridadDesconocidaEsInvalida() {
        var evento = new SobreEvento("e", "minor_incident_reported_event", OffsetDateTime.now(), "incident", null,
                json.readTree("""
                        {"incident_id":"i","vehicle_id":"V","severity":"medium","reported_at":"2026-11-10T09:00:00-05:00"}"""));

        assertThatThrownBy(() -> manejador.aplicar(evento)).isInstanceOf(MensajeInvalidoException.class);
        assertThat(manejador.tiposEvento()).containsExactly("minor_incident_reported_event", "severe_incident_reported_event");
    }
}
