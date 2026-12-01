package com.fleetops.reporting.integration.persistence;

import com.fleetops.reporting.application.VentanaTiempo;
import com.fleetops.reporting.application.kpi.alertas.AlertasPeriodo;
import com.fleetops.reporting.application.kpi.alertas.CalculadorAlertas;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * HU-08 · Alertas del período por severidad (distintas por alert_id), envíos por estado y tiempo promedio de
 * atención: por alert_id, primer acknowledged_at menos primer created_at, de las alertas creadas en el rango.
 */
@Component
public class LectorAlertas implements LectorProyeccion {

    private static final String CREADAS = "FROM proyeccion_alertas WHERE created_at >= ? AND created_at < ?";

    private final JdbcTemplate jdbc;

    public LectorAlertas(@Qualifier("jdbcLectura") JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public String clave() {
        return CalculadorAlertas.PROYECCION;
    }

    @Override
    public AlertasPeriodo leer(VentanaTiempo ventana) {
        OffsetDateTime ini = ventana.inicio().atOffset(ZoneOffset.UTC);
        OffsetDateTime fin = ventana.fin().atOffset(ZoneOffset.UTC);
        Map<String, Long> porSeveridad = new HashMap<>();
        jdbc.query("SELECT severity, count(DISTINCT alert_id) AS n " + CREADAS + " GROUP BY severity",
                rs -> {
                    porSeveridad.put(rs.getString("severity"), rs.getLong("n"));
                }, ini, fin);
        Map<String, Long> envios = new HashMap<>();
        jdbc.query("SELECT delivery_status, count(*) AS n " + CREADAS + " GROUP BY delivery_status",
                rs -> {
                    envios.put(rs.getString("delivery_status"), rs.getLong("n"));
                }, ini, fin);
        Map<String, BigDecimal> atencion = new HashMap<>();
        String porAlerta = "SELECT alert_id, max(severity) AS severity, "
                + "extract(epoch FROM min(acknowledged_at) - min(created_at)) / 60 AS minutos "
                + CREADAS + " GROUP BY alert_id HAVING min(acknowledged_at) IS NOT NULL";
        jdbc.query("SELECT severity, avg(minutos) AS m FROM (" + porAlerta + ") a GROUP BY severity",
                rs -> {
                    atencion.put(rs.getString("severity"), escala(rs.getBigDecimal("m")));
                }, ini, fin);
        BigDecimal general = jdbc.queryForObject("SELECT avg(minutos) FROM (" + porAlerta + ") a", BigDecimal.class,
                ini, fin);
        return new AlertasPeriodo(porSeveridad, envios, atencion, escala(general));
    }

    private static BigDecimal escala(BigDecimal valor) {
        return valor == null ? null : valor.setScale(1, RoundingMode.HALF_UP);
    }
}
