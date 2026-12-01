package com.fleetops.reporting.application.kpi.documentos;

import com.fleetops.reporting.application.Fuente;
import com.fleetops.reporting.application.PeriodoConsulta;
import com.fleetops.reporting.application.ReporteDisponibilidad;
import com.fleetops.reporting.application.fuentes.Consultas;
import com.fleetops.reporting.application.fuentes.ResultadosFuentes;
import com.fleetops.reporting.application.kpi.CalculadorKpi;
import com.fleetops.reporting.application.kpi.LectorResumen;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.UnaryOperator;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/**
 * HU-09 · Documentos por vencer (30 días) y vencidos, de vehículos y conductores.
 * <p>
 * Cuatro llamadas a Documentación (G1) que cuentan como una sola fuente: GET /documents/expiring-soon?days=30 y
 * GET /documents?status=EXPIRED, cada una con owner_type=VEHICLE y DRIVER. Se toma total_elements de cada una y el
 * total es la suma. Documentación recalcula el estado con la fecha de hoy, así que el dato siempre está al día; por
 * eso no se consumen sus eventos en el MVP. Si alguna llamada falla, los dos campos quedan en null.
 */
@Component
@Order(70)
public class CalculadorDocumentos implements CalculadorKpi {

    static final List<String> DUENOS = List.of("VEHICLE", "DRIVER");

    @Override
    public void calcular(ResultadosFuentes resultados, PeriodoConsulta periodo, ReporteDisponibilidad reporte) {
        if (!resultados.disponible(Fuente.DOCUMENTACION)) {
            return;
        }
        Optional<Map<String, Long>> porVencer = conteos(resultados, Consultas::porVencer);
        Optional<Map<String, Long>> vencidos = conteos(resultados, Consultas::vencidos);
        if (porVencer.isEmpty() || vencidos.isEmpty()) {
            resultados.registrarFallo(Fuente.DOCUMENTACION);
            return;
        }
        reporte.poner("documentos_por_vencer_30d", porVencer.get());
        reporte.poner("documentos_vencidos", vencidos.get());
    }

    /** {total, VEHICLE, DRIVER} a partir de total_elements de cada llamada; vacío si a alguna le falta el dato o la suma se desborda. */
    private static Optional<Map<String, Long>> conteos(ResultadosFuentes resultados, UnaryOperator<String> consulta) {
        Map<String, Long> salida = new LinkedHashMap<>();
        salida.put("total", 0L);
        for (String dueno : DUENOS) {
            Optional<Long> n = resultados.dato(Fuente.DOCUMENTACION, consulta.apply(dueno), JsonNode.class)
                    .flatMap(c -> LectorResumen.entero(c, List.of("total_elements")));
            if (n.isEmpty()) {
                return Optional.empty();
            }
            salida.put(dueno, n.get());
            try {
                salida.merge("total", n.get(), Math::addExact);
            } catch (ArithmeticException desborde) {
                // Un total que no cabe en long es un dato inválido: no se publica un valor envuelto
                return Optional.empty();
            }
        }
        return Optional.of(salida);
    }
}
