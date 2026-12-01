package com.fleetops.reporting.integration.microservicios.incidentes;

import com.fleetops.reporting.application.VentanaTiempo;
import com.fleetops.reporting.application.kpi.incidentes.CalculadorIncidentes;
import com.fleetops.reporting.application.kpi.incidentes.IncidentesPeriodo.VehiculoIncidentes;
import com.fleetops.reporting.application.kpi.incidentes.IncidentesPeriodo;
import com.fleetops.reporting.integration.persistence.LectorProyeccion;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** HU-07 · Incidentes leves, graves y top 5 de vehículos con reported_at dentro de la ventana. */
@Component
public class LectorIncidentes implements LectorProyeccion {

    private static final String FILTRO = " FROM proyeccion_incidentes WHERE reported_at >= ? AND reported_at < ?";
    private static final String CONTEOS = "count(*) FILTER (WHERE severity = 'minor') AS leves, "
            + "count(*) FILTER (WHERE severity = 'severe') AS graves";

    private final JdbcTemplate jdbc;

    public LectorIncidentes(@Qualifier("jdbcLectura") JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public String clave() {
        return CalculadorIncidentes.PROYECCION;
    }

    @Override
    public IncidentesPeriodo leer(VentanaTiempo ventana) {
        OffsetDateTime ini = ventana.inicio().atOffset(ZoneOffset.UTC);
        OffsetDateTime fin = ventana.fin().atOffset(ZoneOffset.UTC);
        long[] totales = jdbc.queryForObject("SELECT " + CONTEOS + FILTRO,
                (rs, i) -> new long[] {rs.getLong("leves"), rs.getLong("graves")}, ini, fin);
        List<VehiculoIncidentes> top = jdbc.query("SELECT vehicle_id, " + CONTEOS + FILTRO
                        + " GROUP BY vehicle_id ORDER BY count(*) DESC, vehicle_id LIMIT 5",
                (rs, i) -> new VehiculoIncidentes(rs.getString("vehicle_id"), rs.getLong("leves"), rs.getLong("graves")),
                ini, fin);
        return new IncidentesPeriodo(totales[0], totales[1], top);
    }
}
