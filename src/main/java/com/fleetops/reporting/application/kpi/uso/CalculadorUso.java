package com.fleetops.reporting.application.kpi.uso;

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
 * HU-06 · Uso operativo de la flota.
 * <ul>
 *   <li>Estado actual (HTTP): GET /rutas (distancia_total_km y rutas_en_curso del resumen) y asignaciones pendientes
 *       de GET /assignment/active (la misma llamada de la HU-03).</li>
 *   <li>Período (base de lectura): km recorridos, rutas iniciadas, finalizadas e interrumpidas y duración promedio,
 *       a partir de route_started_event y route_completed_event de Telemetría. km_recorridos_periodo se omite sin rango.</li>
 * </ul>
 */
@Component
@Order(40)
public class CalculadorUso implements CalculadorKpi {

    public static final String PROYECCION = "uso";

    private final AliasResumen alias;

    public CalculadorUso(AliasResumen alias) {
        this.alias = alias;
    }

    @Override
    public void calcular(ResultadosFuentes resultados, PeriodoConsulta periodo, ReporteDisponibilidad reporte) {
        telemetria(resultados, reporte);
        resultados.dato(Fuente.ASIGNACIONES, Consultas.RESUMEN, JsonNode.class)
                .flatMap(LectorResumen::bloque)
                .flatMap(b -> LectorResumen.conteos(b, alias.de("asignaciones", "estados")))
                .ifPresent(c -> reporte.poner("asignaciones_pendientes",
                        LectorResumen.sumar(c, alias.de("asignaciones", "pendiente"))));
        resultados.dato(Fuente.BASE_LECTURA, Consultas.LECTURA, DatosBaseLectura.class)
                .flatMap(d -> d.resultado(PROYECCION, UsoPeriodo.class))
                .ifPresent(u -> {
                    if (periodo.tieneRango()) {
                        reporte.poner("km_recorridos_periodo", u.kmRecorridos());
                    }
                    Map<String, Long> rutas = new LinkedHashMap<>();
                    rutas.put("iniciadas", u.rutasIniciadas());
                    rutas.put("finalizadas", u.rutasFinalizadas());
                    rutas.put("interrumpidas", u.rutasInterrumpidas());
                    reporte.poner("rutas_periodo", rutas);
                    reporte.poner("duracion_promedio_ruta_minutos", u.duracionPromedioMinutos());
                });
    }

    private void telemetria(ResultadosFuentes resultados, ReporteDisponibilidad reporte) {
        Optional<JsonNode> cuerpo = resultados.dato(Fuente.TELEMETRIA, Consultas.RESUMEN, JsonNode.class);
        if (cuerpo.isEmpty()) {
            return;
        }
        Optional<JsonNode> bloque = LectorResumen.bloque(cuerpo.get());
        Optional<Double> distancia = bloque.flatMap(b -> LectorResumen.numero(b, alias.de("telemetria", "distancia")));
        Optional<Long> enCurso = bloque.flatMap(b -> LectorResumen.entero(b, alias.de("telemetria", "encurso")));
        if (distancia.isEmpty() || enCurso.isEmpty()) {
            resultados.registrarFallo(Fuente.TELEMETRIA);
            return;
        }
        reporte.poner("distancia_total_recorrida_km", Formato.redondear(Math.max(0, distancia.get()), 2));
        reporte.poner("rutas_en_curso", enCurso.get());
    }
}
