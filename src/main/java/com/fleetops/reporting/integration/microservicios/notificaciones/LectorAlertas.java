package com.fleetops.reporting.integration.microservicios.notificaciones;

import com.fleetops.reporting.application.VentanaTiempo;
import com.fleetops.reporting.application.kpi.alertas.AlertasPeriodo;
import com.fleetops.reporting.application.kpi.alertas.CalculadorAlertas;
import com.fleetops.reporting.integration.persistence.LectorProyeccion;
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
 * HU-08 · Alertas del período, envíos y tiempo promedio de atención.
 * <p>
 * Una alerta (alert_id) puede tener varias notificaciones. Primero se agrupa por alert_id con su primera creación y
 * su primera atención (de todas sus notificaciones), y después se eligen las alertas cuya primera creación cae en la
 * ventana. Los envíos sí se cuentan por notificación creada en la ventana.
 */
@Component
public class LectorAlertas implements LectorProyeccion {

    /** Una fila por alerta con su severidad, su primera creación y su primera atención. */
    private static final String ALERTAS = """
            WITH alertas AS (
                SELECT alert_id, max(severity) AS severity, min(created_at) AS creada, min(acknowledged_at) AS atendida
                FROM proyeccion_alertas
                WHERE alert_id IS NOT NULL
                GROUP BY alert_id
            )
            """;
    private static final String POR_SEVERIDAD = ALERTAS + """
            SELECT severity, count(*) AS n
            FROM alertas
            WHERE creada >= ? AND creada < ?
            GROUP BY severity""";
    /** GROUPING SETS: una fila por severidad y una fila general (grupo = 1) con el promedio de todas. */
    private static final String ATENCION = ALERTAS + """
            SELECT severity, GROUPING(severity) AS grupo, avg(extract(epoch FROM atendida - creada) / 60) AS minutos,
                   min(extract(epoch FROM atendida - creada)) AS menor_segundos
            FROM alertas
            WHERE creada >= ? AND creada < ? AND atendida IS NOT NULL
            GROUP BY GROUPING SETS ((severity), ())""";
    private static final String ENVIOS = """
            SELECT delivery_status, count(*) AS n
            FROM proyeccion_alertas
            WHERE created_at >= ? AND created_at < ?
            GROUP BY delivery_status""";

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
        jdbc.query(POR_SEVERIDAD, rs -> {
            porSeveridad.put(rs.getString("severity"), rs.getLong("n"));
        }, ini, fin);
        Map<String, Long> envios = new HashMap<>();
        jdbc.query(ENVIOS, rs -> {
            envios.put(rs.getString("delivery_status"), rs.getLong("n"));
        }, ini, fin);
        Map<String, BigDecimal> atencion = new HashMap<>();
        BigDecimal[] general = new BigDecimal[1];
        jdbc.query(ATENCION, rs -> {
            // Una atención anterior a la creación es un dato inválido: ese promedio queda en null, no se publica negativo
            BigDecimal minutos = rs.getDouble("menor_segundos") < 0 ? null : escala(rs.getBigDecimal("minutos"));
            if (rs.getInt("grupo") == 1) {
                general[0] = minutos;
            } else {
                atencion.put(rs.getString("severity"), minutos);
            }
        }, ini, fin);
        return new AlertasPeriodo(porSeveridad, envios, atencion, general[0]);
    }

    private static BigDecimal escala(BigDecimal valor) {
        return valor == null ? null : valor.setScale(1, RoundingMode.HALF_UP);
    }
}
