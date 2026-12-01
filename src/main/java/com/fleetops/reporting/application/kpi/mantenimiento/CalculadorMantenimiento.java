package com.fleetops.reporting.application.kpi.mantenimiento;

import com.fleetops.reporting.application.Fuente;
import com.fleetops.reporting.application.PeriodoConsulta;
import com.fleetops.reporting.application.ReporteDisponibilidad;
import com.fleetops.reporting.application.fuentes.Consultas;
import com.fleetops.reporting.application.fuentes.DatosBaseLectura;
import com.fleetops.reporting.application.fuentes.ResultadosFuentes;
import com.fleetops.reporting.application.kpi.CalculadorKpi;
import com.fleetops.reporting.application.kpi.Formato;
import com.fleetops.reporting.application.kpi.LectorResumen;
import com.fleetops.reporting.config.AliasResumen;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/**
 * HU-04 · Mantenimiento preventivo y correctivo.
 * <ul>
 *   <li>Estado actual (HTTP): GET /maintenance (by_status, by_type y avg_repair_hours del resumen).</li>
 *   <li>Período (base de lectura): mantenimientos completados por tipo y top 5 de vehículos, a partir de
 *       maintenance_completed_event.</li>
 * </ul>
 */
@Component
@Order(20)
public class CalculadorMantenimiento implements CalculadorKpi {

    public static final String PROYECCION = "mantenimiento";
    static final String FUENTE = "mantenimiento";

    private final AliasResumen alias;

    public CalculadorMantenimiento(AliasResumen alias) {
        this.alias = alias;
    }

    @Override
    public void calcular(ResultadosFuentes resultados, PeriodoConsulta periodo, ReporteDisponibilidad reporte) {
        estadoActual(resultados, reporte);
        resultados.dato(Fuente.BASE_LECTURA, Consultas.LECTURA, DatosBaseLectura.class)
                .flatMap(d -> d.resultado(PROYECCION, MantenimientoPeriodo.class))
                .ifPresent(m -> {
                    long preventivos = sumar(m.completadosPorTipo(), "preventivo");
                    long correctivos = sumar(m.completadosPorTipo(), "correctivo");
                    Map<String, Long> completados = new LinkedHashMap<>();
                    completados.put("total", m.completadosPorTipo().values().stream().mapToLong(Long::longValue).sum());
                    completados.put("PREVENTIVE", preventivos);
                    completados.put("CORRECTIVE", correctivos);
                    reporte.poner("mantenimientos_completados_periodo", completados);
                    reporte.poner("top_vehiculos_mantenimiento", m.topVehiculos());
                });
    }

    private void estadoActual(ResultadosFuentes resultados, ReporteDisponibilidad reporte) {
        Optional<JsonNode> cuerpo = resultados.dato(Fuente.MANTENIMIENTO, Consultas.RESUMEN, JsonNode.class);
        if (cuerpo.isEmpty()) {
            return;
        }
        Optional<JsonNode> bloque = LectorResumen.bloque(cuerpo.get());
        Optional<Map<String, Long>> porEstado = bloque.flatMap(b -> LectorResumen.conteos(b, alias.de(FUENTE, "por-estado")));
        Optional<Map<String, Long>> porTipo = bloque.flatMap(b -> LectorResumen.conteos(b, alias.de(FUENTE, "por-tipo")));
        if (porEstado.isEmpty() || porTipo.isEmpty()) {
            resultados.registrarFallo(Fuente.MANTENIMIENTO);
            return;
        }
        long abiertas = LectorResumen.sumar(porEstado.get(), alias.de(FUENTE, "pendiente"))
                + LectorResumen.sumar(porEstado.get(), alias.de(FUENTE, "en-proceso"));
        long preventivas = sumar(porTipo.get(), "preventivo");
        long correctivas = sumar(porTipo.get(), "correctivo");
        reporte.poner("ordenes_abiertas", abiertas);
        reporte.poner("ordenes_preventivas", preventivas);
        reporte.poner("ordenes_correctivas", correctivas);
        long base = preventivas + correctivas;
        reporte.poner("porcentaje_mantenimiento_preventivo", base == 0 ? null : Formato.porcentaje(preventivas, base, 2));
        // avg_repair_hours tal cual lo calcula Mantenimiento; si viene null o no viene, se responde null
        reporte.poner("tiempo_medio_reparacion_horas",
                LectorResumen.numero(bloque.get(), alias.de(FUENTE, "promedio-horas")).orElse(null));
    }

    private long sumar(Map<String, Long> conteos, String claveAlias) {
        return LectorResumen.sumar(conteos, alias.de(FUENTE, claveAlias));
    }
}
