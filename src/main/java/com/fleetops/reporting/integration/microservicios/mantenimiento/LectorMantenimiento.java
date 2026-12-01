package com.fleetops.reporting.integration.microservicios.mantenimiento;

import com.fleetops.reporting.application.VentanaTiempo;
import com.fleetops.reporting.application.kpi.mantenimiento.CalculadorMantenimiento;
import com.fleetops.reporting.application.kpi.mantenimiento.MantenimientoPeriodo.VehiculoOrdenes;
import com.fleetops.reporting.application.kpi.mantenimiento.MantenimientoPeriodo;
import com.fleetops.reporting.integration.persistence.LectorProyeccion;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** HU-04 · Órdenes completadas por tipo y top 5 de vehículos con completed_at dentro de la ventana. */
@Component
public class LectorMantenimiento implements LectorProyeccion {

    private static final String FILTRO = " FROM proyeccion_mantenimiento WHERE completed_at >= ? AND completed_at < ?";

    private final JdbcTemplate jdbc;

    public LectorMantenimiento(@Qualifier("jdbcLectura") JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public String clave() {
        return CalculadorMantenimiento.PROYECCION;
    }

    @Override
    public MantenimientoPeriodo leer(VentanaTiempo ventana) {
        OffsetDateTime ini = ventana.inicio().atOffset(ZoneOffset.UTC);
        OffsetDateTime fin = ventana.fin().atOffset(ZoneOffset.UTC);
        Map<String, Long> porTipo = new LinkedHashMap<>();
        jdbc.query("SELECT maintenance_type, count(*) AS n" + FILTRO + " GROUP BY maintenance_type ORDER BY 1",
                rs -> {
                    porTipo.put(rs.getString("maintenance_type"), rs.getLong("n"));
                }, ini, fin);
        List<VehiculoOrdenes> top = jdbc.query("SELECT vehicle_id, count(*) AS n" + FILTRO
                        + " GROUP BY vehicle_id ORDER BY n DESC, vehicle_id LIMIT 5",
                (rs, i) -> new VehiculoOrdenes(rs.getString("vehicle_id"), rs.getLong("n")), ini, fin);
        return new MantenimientoPeriodo(porTipo, top);
    }
}
