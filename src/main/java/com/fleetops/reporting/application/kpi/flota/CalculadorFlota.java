package com.fleetops.reporting.application.kpi.flota;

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
import java.util.Map;
import java.util.Optional;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/**
 * HU-03 · Disponibilidad de la flota.
 * <ul>
 *   <li>Estado actual (HTTP): GET /vehiculos (total y conteo por estado) y GET /assignment/active (en curso).</li>
 *   <li>Período (base de lectura): porcentaje de tiempo disponible y top 5 de vehículos fuera de servicio, a partir
 *       de vehicle_status_changed_event.</li>
 *   <li>Conductores (base de lectura): habilitados y bloqueados en estado actual, a partir de driver_activated_event
 *       y driver_blocked_event (HU-03 criterio 6).</li>
 * </ul>
 * Si Vehículos falla, sus KPIs quedan en null; si solo falla Asignaciones, quedan en null los que dependen de ella.
 * Una respuesta 200 sin el bloque resumen o sin los campos que necesitamos cuenta como fuente caída.
 */
@Component
@Order(10)
public class CalculadorFlota implements CalculadorKpi {

    public static final String PROYECCION = "flota";
    /** Clave de la proyección de conductores en DatosBaseLectura (LectorConductores). */
    public static final String PROYECCION_CONDUCTORES = "conductores";
    static final String VEHICULOS = "vehiculos";
    static final String ASIGNACIONES = "asignaciones";

    private final AliasResumen alias;

    public CalculadorFlota(AliasResumen alias) {
        this.alias = alias;
    }

    @Override
    public void calcular(ResultadosFuentes resultados, PeriodoConsulta periodo, ReporteDisponibilidad reporte) {
        Optional<Long> activos = vehiculos(resultados, reporte);
        Optional<Long> enCurso = asignaciones(resultados, reporte);
        if (activos.isPresent() && enCurso.isPresent()) {
            long total = ((Number) reporte.kpi("total_flota")).longValue();
            long disponibles = Math.max(0, activos.get() - enCurso.get());
            reporte.poner("vehiculos_disponibles", disponibles);
            reporte.poner("porcentaje_disponibilidad_flota", Formato.porcentaje(disponibles, total, 1));
        }
        resultados.dato(Fuente.BASE_LECTURA, Consultas.LECTURA, DatosBaseLectura.class)
                .flatMap(d -> d.resultado(PROYECCION, FlotaPeriodo.class))
                .ifPresent(f -> {
                    reporte.poner("porcentaje_tiempo_disponible_periodo", f.porcentajeTiempoDisponible());
                    reporte.poner("top_vehiculos_fuera_de_servicio", f.topFueraDeServicio());
                });
        // Estado actual de conductores (HU-03 criterio 6): si la base de lectura falla, quedan en null.
        resultados.dato(Fuente.BASE_LECTURA, Consultas.LECTURA, DatosBaseLectura.class)
                .flatMap(d -> d.resultado(PROYECCION_CONDUCTORES, ConductoresEstado.class))
                .ifPresent(c -> {
                    reporte.poner("conductores_habilitados", c.habilitados());
                    reporte.poner("conductores_bloqueados", c.bloqueados());
                });
    }

    /** Llena los KPIs de Vehículos y devuelve cuántos están ACTIVO, o vacío si la fuente no sirve. */
    private Optional<Long> vehiculos(ResultadosFuentes resultados, ReporteDisponibilidad reporte) {
        Optional<JsonNode> cuerpo = resultados.dato(Fuente.VEHICULOS, Consultas.RESUMEN, JsonNode.class);
        if (cuerpo.isEmpty()) {
            return Optional.empty();
        }
        Optional<JsonNode> bloque = LectorResumen.bloque(cuerpo.get());
        Optional<Long> total = bloque.flatMap(b -> LectorResumen.entero(b, alias.de(VEHICULOS, "total")));
        Optional<Map<String, Long>> conteos = bloque.flatMap(b -> LectorResumen.conteos(b, alias.de(VEHICULOS, "estados")));
        if (total.isEmpty() || conteos.isEmpty()) {
            resultados.registrarFallo(Fuente.VEHICULOS);
            return Optional.empty();
        }
        Map<String, Long> c = conteos.get();
        long totalFlota = Math.max(0, total.get() - LectorResumen.sumar(c, alias.de(VEHICULOS, "baja")));
        long activos = LectorResumen.sumar(c, alias.de(VEHICULOS, "activo"));
        reporte.poner("total_flota", totalFlota);
        reporte.poner("vehiculos_bloqueados", LectorResumen.sumar(c, alias.de(VEHICULOS, "bloqueado")));
        reporte.poner("vehiculos_en_mantenimiento", LectorResumen.sumar(c, alias.de(VEHICULOS, "mantenimiento")));
        reporte.poner("vehiculos_inactivos_por_documentos",
                LectorResumen.sumar(c, alias.de(VEHICULOS, "inactivodocumentos")));
        reporte.poner("porcentaje_flota_operativa", Formato.porcentaje(activos, totalFlota, 1));
        return Optional.of(activos);
    }

    /** Llena vehiculos_en_asignacion y devuelve cuántas asignaciones están en curso, o vacío si la fuente no sirve. */
    private Optional<Long> asignaciones(ResultadosFuentes resultados, ReporteDisponibilidad reporte) {
        Optional<JsonNode> cuerpo = resultados.dato(Fuente.ASIGNACIONES, Consultas.RESUMEN, JsonNode.class);
        if (cuerpo.isEmpty()) {
            return Optional.empty();
        }
        Optional<Map<String, Long>> conteos = LectorResumen.bloque(cuerpo.get())
                .flatMap(b -> LectorResumen.conteos(b, alias.de(ASIGNACIONES, "estados")));
        if (conteos.isEmpty()) {
            resultados.registrarFallo(Fuente.ASIGNACIONES);
            return Optional.empty();
        }
        long enCurso = LectorResumen.sumar(conteos.get(), alias.de(ASIGNACIONES, "encurso"));
        reporte.poner("vehiculos_en_asignacion", enCurso);
        return Optional.of(enCurso);
    }
}
