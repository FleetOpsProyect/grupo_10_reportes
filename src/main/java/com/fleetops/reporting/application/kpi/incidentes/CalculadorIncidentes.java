package com.fleetops.reporting.application.kpi.incidentes;

import com.fleetops.reporting.application.Fuente;
import com.fleetops.reporting.application.PeriodoConsulta;
import com.fleetops.reporting.application.ReporteDisponibilidad;
import com.fleetops.reporting.application.fuentes.Consultas;
import com.fleetops.reporting.application.fuentes.DatosBaseLectura;
import com.fleetops.reporting.application.fuentes.ResultadosFuentes;
import com.fleetops.reporting.application.kpi.CalculadorKpi;
import com.fleetops.reporting.application.kpi.LectorResumen;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/**
 * HU-07 · Incidentes leves y graves.
 * <ul>
 *   <li>Con el período cubierto por eventos: total, leves y graves desde proyeccion_incidentes.</li>
 *   <li>Sin rango o con un rango anterior a REPORTES_EVENTOS_DESDE: total y summary.by_severity de GET /incidents
 *       (respaldo HTTP, una sola llamada).</li>
 *   <li>Siempre de la base de lectura: top 5 de vehículos con más incidentes (GET /incidents no filtra por vehículo).</li>
 * </ul>
 */
@Component
@Order(50)
public class CalculadorIncidentes implements CalculadorKpi {

    public static final String PROYECCION = "incidentes";

    @Override
    public void calcular(ResultadosFuentes resultados, PeriodoConsulta periodo, ReporteDisponibilidad reporte) {
        Optional<IncidentesPeriodo> base = resultados.dato(Fuente.BASE_LECTURA, Consultas.LECTURA, DatosBaseLectura.class)
                .flatMap(d -> d.resultado(PROYECCION, IncidentesPeriodo.class));
        if (periodo.cubiertoPorEventos()) {
            base.ifPresent(i -> poner(reporte, i.leves() + i.graves(), i.leves(), i.graves()));
        } else {
            respaldoHttp(resultados, reporte);
        }
        base.ifPresent(i -> reporte.poner("top_vehiculos_incidentes", i.topVehiculos()));
    }

    private static void respaldoHttp(ResultadosFuentes resultados, ReporteDisponibilidad reporte) {
        Optional<JsonNode> cuerpo = resultados.dato(Fuente.INCIDENTES, Consultas.PERIODO, JsonNode.class);
        if (cuerpo.isEmpty()) {
            return;
        }
        Optional<Long> total = LectorResumen.entero(cuerpo.get(), List.of("total", "total_elements"));
        Optional<Map<String, Long>> porSeveridad = LectorResumen.bloque(cuerpo.get())
                .flatMap(s -> LectorResumen.conteos(s, List.of("by_severity")));
        // Un total positivo sin desglose por severidad es un dato incompleto: publicar leves y graves en 0 sería falso
        boolean incompleto = total.isPresent() && porSeveridad.isPresent() && total.get() > 0 && porSeveridad.get().isEmpty();
        if (total.isEmpty() || porSeveridad.isEmpty() || incompleto) {
            resultados.registrarFallo(Fuente.INCIDENTES);
            return;
        }
        poner(reporte, total.get(), LectorResumen.sumar(porSeveridad.get(), List.of("minor")),
                LectorResumen.sumar(porSeveridad.get(), List.of("severe")));
    }

    private static void poner(ReporteDisponibilidad reporte, long total, long leves, long graves) {
        reporte.poner("incidentes_total", total);
        reporte.poner("incidentes_leves", leves);
        reporte.poner("incidentes_graves", graves);
    }
}
