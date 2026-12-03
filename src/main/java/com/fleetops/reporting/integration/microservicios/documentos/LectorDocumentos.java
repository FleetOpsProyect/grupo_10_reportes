package com.fleetops.reporting.integration.microservicios.documentos;

import com.fleetops.reporting.application.VentanaTiempo;
import com.fleetops.reporting.application.kpi.documentos.CalculadorDocumentos;
import com.fleetops.reporting.application.kpi.documentos.DocumentosEstado;
import com.fleetops.reporting.integration.persistence.LectorProyeccion;
import java.time.Clock;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * HU-09 · documentos por vencer (30 días) y vencidos desde proyeccion_documentos.
 * <p>
 * Son estado actual, no un acumulado del período: "por vencer" usa la ventana de hoy a hoy + 30 días en hora de
 * Colombia y "vencidos" el estado EXPIRED, sin filtrar por la ventana de la consulta (HU-01, criterio 4).
 * PROPERTY_CARD y los documentos reemplazados nunca cuentan (HU-09, criterios 3 y 4).
 */
@Component
public class LectorDocumentos implements LectorProyeccion {

    private static final String CONTEOS = "count(*) FILTER (WHERE owner_type = 'VEHICLE') AS vehiculos, "
            + "count(*) FILTER (WHERE owner_type = 'DRIVER') AS conductores";
    private static final String VIGENTES = "document_type <> 'PROPERTY_CARD' AND status <> 'REPLACED'";

    private final JdbcTemplate jdbc;
    private final Clock reloj;

    public LectorDocumentos(@Qualifier("jdbcLectura") JdbcTemplate jdbc, Clock reloj) {
        this.jdbc = jdbc;
        this.reloj = reloj;
    }

    @Override
    public String clave() {
        return CalculadorDocumentos.PROYECCION;
    }

    @Override
    public DocumentosEstado leer(VentanaTiempo ventana) {
        LocalDate hoy = LocalDate.now(reloj);
        long[] porVencer = jdbc.queryForObject("SELECT " + CONTEOS + " FROM proyeccion_documentos WHERE " + VIGENTES
                        + " AND expiration_date >= ? AND expiration_date <= ?",
                (rs, i) -> new long[] {rs.getLong("vehiculos"), rs.getLong("conductores")}, hoy, hoy.plusDays(30));
        long[] vencidos = jdbc.queryForObject("SELECT " + CONTEOS + " FROM proyeccion_documentos WHERE "
                        + "document_type <> 'PROPERTY_CARD' AND status = 'EXPIRED'",
                (rs, i) -> new long[] {rs.getLong("vehiculos"), rs.getLong("conductores")});
        return new DocumentosEstado(conteo(porVencer), conteo(vencidos));
    }

    /** {total, VEHICLE, DRIVER}; el total es la suma de los dos dueños, como en el contrato. */
    private static Map<String, Long> conteo(long[] c) {
        Map<String, Long> salida = new LinkedHashMap<>();
        salida.put("total", c[0] + c[1]);
        salida.put("VEHICLE", c[0]);
        salida.put("DRIVER", c[1]);
        return salida;
    }
}
