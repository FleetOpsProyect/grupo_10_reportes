package com.fleetops.reporting.application.kpi.combustible;

import com.fleetops.reporting.application.Fuente;
import com.fleetops.reporting.application.PeriodoConsulta;
import com.fleetops.reporting.application.ReporteDisponibilidad;
import com.fleetops.reporting.application.fuentes.Consultas;
import com.fleetops.reporting.application.fuentes.DatosBaseLectura;
import com.fleetops.reporting.application.fuentes.ResultadosFuentes;
import com.fleetops.reporting.application.kpi.CalculadorKpi;
import com.fleetops.reporting.application.kpi.Formato;
import com.fleetops.reporting.application.kpi.LectorResumen;
import java.util.List;
import java.util.Optional;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/**
 * HU-05 · Combustible.
 * <ul>
 *   <li>Con el período cubierto por eventos: costo, galones y registros anómalos salen de proyeccion_combustible
 *       (fuel_record_registered_event).</li>
 *   <li>Sin rango o con un rango anterior a REPORTES_EVENTOS_DESDE: esos tres salen del summary de GET /fuel_records,
 *       sin recalcularlos (respaldo HTTP).</li>
 *   <li>Siempre de la base de lectura: top 5 por costo, rendimiento promedio y top 5 por anomalías.</li>
 * </ul>
 * No se consume fuel_anomaly_detected_event: fuel_record_registered_event ya trae anomalous_consumption.
 */
@Component
@Order(30)
public class CalculadorCombustible implements CalculadorKpi {

    public static final String PROYECCION = "combustible";

    @Override
    public void calcular(ResultadosFuentes resultados, PeriodoConsulta periodo, ReporteDisponibilidad reporte) {
        Optional<CombustiblePeriodo> base = resultados.dato(Fuente.BASE_LECTURA, Consultas.LECTURA, DatosBaseLectura.class)
                .flatMap(d -> d.resultado(PROYECCION, CombustiblePeriodo.class));
        if (periodo.cubiertoPorEventos()) {
            base.ifPresent(c -> {
                reporte.poner("costo_total_combustible", c.costoTotal());
                reporte.poner("galones_totales", c.galonesTotales());
                reporte.poner("registros_consumo_anomalo", c.registrosAnomalos());
            });
        } else {
            respaldoHttp(resultados, reporte);
        }
        base.ifPresent(c -> {
            reporte.poner("top_vehiculos_costo", c.topCosto());
            reporte.poner("rendimiento_promedio_flota_km_gal", c.rendimientoPromedio());
            reporte.poner("top_vehiculos_anomalias", c.topAnomalias());
        });
    }

    private static void respaldoHttp(ResultadosFuentes resultados, ReporteDisponibilidad reporte) {
        Optional<JsonNode> cuerpo = resultados.dato(Fuente.COMBUSTIBLE, Consultas.PERIODO, JsonNode.class);
        if (cuerpo.isEmpty()) {
            return;
        }
        Optional<JsonNode> summary = LectorResumen.bloque(cuerpo.get());
        Optional<Double> costo = summary.flatMap(s -> LectorResumen.numero(s, List.of("total_cost")));
        Optional<Double> galones = summary.flatMap(s -> LectorResumen.numero(s, List.of("total_gallons")));
        Optional<Double> anomalos = summary.flatMap(s -> LectorResumen.numero(s, List.of("anomalous_records")));
        if (costo.isEmpty() || galones.isEmpty() || anomalos.isEmpty()) {
            resultados.registrarFallo(Fuente.COMBUSTIBLE);
            return;
        }
        reporte.poner("costo_total_combustible", Formato.redondear(costo.get(), 2));
        reporte.poner("galones_totales", Formato.redondear(galones.get(), 3));
        reporte.poner("registros_consumo_anomalo", anomalos.get().longValue());
    }
}
