package com.fleetops.reporting.integration.microservicios.telemetria;

import com.fleetops.reporting.application.VentanaTiempo;
import com.fleetops.reporting.application.kpi.uso.CalculadorUso;
import com.fleetops.reporting.application.kpi.uso.UsoPeriodo;
import com.fleetops.reporting.integration.persistence.LectorProyeccion;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** HU-06 · Km, conteos y duración de las rutas dentro de la ventana. */
@Component
public class LectorRutas implements LectorProyeccion {

    private final JdbcTemplate jdbc;

    public LectorRutas(@Qualifier("jdbcLectura") JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public String clave() {
        return CalculadorUso.PROYECCION;
    }

    @Override
    public UsoPeriodo leer(VentanaTiempo ventana) {
        OffsetDateTime ini = ventana.inicio().atOffset(ZoneOffset.UTC);
        OffsetDateTime fin = ventana.fin().atOffset(ZoneOffset.UTC);
        return jdbc.queryForObject("""
                        SELECT
                          coalesce(sum(distancia_km) FILTER (WHERE hora_fin >= ? AND hora_fin < ?), 0) AS km,
                          count(*) FILTER (WHERE hora_inicio >= ? AND hora_inicio < ?) AS iniciadas,
                          count(*) FILTER (WHERE estado_ruta = 'FINALIZADA' AND hora_fin >= ? AND hora_fin < ?) AS finalizadas,
                          count(*) FILTER (WHERE estado_ruta = 'INTERRUMPIDA' AND hora_fin >= ? AND hora_fin < ?) AS interrumpidas,
                          avg(extract(epoch FROM hora_fin - hora_inicio) / 60) FILTER (
                              WHERE estado_ruta = 'FINALIZADA' AND hora_inicio IS NOT NULL
                                AND hora_fin >= ? AND hora_fin < ?) AS duracion
                        FROM proyeccion_rutas
                        WHERE (hora_inicio >= ? AND hora_inicio < ?) OR (hora_fin >= ? AND hora_fin < ?)""",
                (rs, i) -> new UsoPeriodo(escala(rs.getBigDecimal("km"), 2), rs.getLong("iniciadas"),
                        rs.getLong("finalizadas"), rs.getLong("interrumpidas"), escala(rs.getBigDecimal("duracion"), 1)),
                ini, fin, ini, fin, ini, fin, ini, fin, ini, fin, ini, fin, ini, fin);
    }

    private static BigDecimal escala(BigDecimal valor, int decimales) {
        return valor == null ? null : valor.setScale(decimales, RoundingMode.HALF_UP);
    }
}
