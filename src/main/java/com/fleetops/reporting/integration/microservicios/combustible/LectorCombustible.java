package com.fleetops.reporting.integration.microservicios.combustible;

import com.fleetops.reporting.application.VentanaTiempo;
import com.fleetops.reporting.application.kpi.combustible.CalculadorCombustible;
import com.fleetops.reporting.application.kpi.combustible.CombustiblePeriodo.VehiculoAnomalias;
import com.fleetops.reporting.application.kpi.combustible.CombustiblePeriodo.VehiculoCosto;
import com.fleetops.reporting.application.kpi.combustible.CombustiblePeriodo;
import com.fleetops.reporting.integration.persistence.LectorProyeccion;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** HU-05 · Totales, rendimiento y tops de combustible con recorded_at dentro de la ventana. */
@Component
public class LectorCombustible implements LectorProyeccion {

    private static final String FILTRO = " FROM proyeccion_combustible WHERE recorded_at >= ? AND recorded_at < ?";

    private final JdbcTemplate jdbc;

    public LectorCombustible(@Qualifier("jdbcLectura") JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public String clave() {
        return CalculadorCombustible.PROYECCION;
    }

    @Override
    public CombustiblePeriodo leer(VentanaTiempo ventana) {
        OffsetDateTime ini = ventana.inicio().atOffset(ZoneOffset.UTC);
        OffsetDateTime fin = ventana.fin().atOffset(ZoneOffset.UTC);
        CombustiblePeriodo totales = jdbc.queryForObject(
                "SELECT coalesce(sum(total_cost), 0) AS costo, coalesce(sum(gallons_purchased), 0) AS galones, "
                        + "count(*) FILTER (WHERE anomalous_consumption) AS anomalos, "
                        + "avg(efficiency_km_per_gallon) AS rendimiento" + FILTRO,
                (rs, i) -> new CombustiblePeriodo(escala(rs.getBigDecimal("costo"), 2),
                        escala(rs.getBigDecimal("galones"), 3), rs.getLong("anomalos"),
                        escala(rs.getBigDecimal("rendimiento"), 2), List.of(), List.of()),
                ini, fin);
        List<VehiculoCosto> topCosto = jdbc.query("SELECT vehicle_id, sum(total_cost) AS costo" + FILTRO
                        + " GROUP BY vehicle_id ORDER BY costo DESC, vehicle_id LIMIT 5",
                (rs, i) -> new VehiculoCosto(rs.getString("vehicle_id"), escala(rs.getBigDecimal("costo"), 2)), ini, fin);
        List<VehiculoAnomalias> topAnomalias = jdbc.query("SELECT vehicle_id, count(*) AS n" + FILTRO
                        + " AND anomalous_consumption GROUP BY vehicle_id ORDER BY n DESC, vehicle_id LIMIT 5",
                (rs, i) -> new VehiculoAnomalias(rs.getString("vehicle_id"), rs.getLong("n")), ini, fin);
        return new CombustiblePeriodo(totales.costoTotal(), totales.galonesTotales(), totales.registrosAnomalos(),
                totales.rendimientoPromedio(), topCosto, topAnomalias);
    }

    private static BigDecimal escala(BigDecimal valor, int decimales) {
        return valor == null ? null : valor.setScale(decimales, RoundingMode.HALF_UP);
    }
}
