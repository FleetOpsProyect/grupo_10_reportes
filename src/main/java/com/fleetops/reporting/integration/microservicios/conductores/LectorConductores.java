package com.fleetops.reporting.integration.microservicios.conductores;

import com.fleetops.reporting.application.VentanaTiempo;
import com.fleetops.reporting.application.kpi.flota.CalculadorFlota;
import com.fleetops.reporting.application.kpi.flota.ConductoresEstado;
import com.fleetops.reporting.integration.persistence.LectorProyeccion;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * HU-03 criterio 6 · conductores habilitados y bloqueados desde proyeccion_conductores.
 * <p>
 * Son estado actual, no un acumulado del período: se cuentan todos los conductores con su último estado,
 * sin filtrar por la ventana (HU-01, criterio 4: los KPIs de estado actual no se filtran por rango).
 */
@Component
public class LectorConductores implements LectorProyeccion {

    private static final String CONTEOS = "SELECT count(*) FILTER (WHERE status = 'ACTIVE') AS habilitados, "
            + "count(*) FILTER (WHERE status = 'BLOCKED') AS bloqueados FROM proyeccion_conductores";

    private final JdbcTemplate jdbc;

    public LectorConductores(@Qualifier("jdbcLectura") JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public String clave() {
        return CalculadorFlota.PROYECCION_CONDUCTORES;
    }

    @Override
    public ConductoresEstado leer(VentanaTiempo ventana) {
        // Estado actual: la ventana no filtra (HU-01, criterio 4).
        return jdbc.queryForObject(CONTEOS,
                (rs, i) -> new ConductoresEstado(rs.getLong("habilitados"), rs.getLong("bloqueados")));
    }
}
