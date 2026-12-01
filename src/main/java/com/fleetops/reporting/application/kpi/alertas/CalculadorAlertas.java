package com.fleetops.reporting.application.kpi.alertas;

import com.fleetops.reporting.application.Fuente;
import com.fleetops.reporting.application.PeriodoConsulta;
import com.fleetops.reporting.application.ReporteDisponibilidad;
import com.fleetops.reporting.application.fuentes.Consultas;
import com.fleetops.reporting.application.fuentes.DatosBaseLectura;
import com.fleetops.reporting.application.fuentes.ResultadosFuentes;
import com.fleetops.reporting.application.kpi.CalculadorKpi;
import com.fleetops.reporting.application.kpi.LectorResumen;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/**
 * HU-08 · Alertas críticas pendientes y cómo se entregan y atienden.
 * <ul>
 *   <li>Estado actual (HTTP): GET /notifications/status → critical_alerts_pending, by_severity y deliveries, sin
 *       recalcularlos (qué es crítica y pendiente lo define Notificaciones).</li>
 *   <li>Período: alertas por severidad y envíos desde proyeccion_alertas si el rango está cubierto por eventos; si no,
 *       desde el summary de GET /notifications (respaldo HTTP).</li>
 *   <li>Siempre de la base de lectura: tiempo promedio de atención, general y por severidad.</li>
 * </ul>
 */
@Component
@Order(60)
public class CalculadorAlertas implements CalculadorKpi {

    public static final String PROYECCION = "alertas";
    static final List<String> SEVERIDADES = List.of("INFO", "WARNING", "CRITICAL");
    static final List<String> ENVIOS = List.of("SENT", "FAILED", "PENDING");

    @Override
    public void calcular(ResultadosFuentes resultados, PeriodoConsulta periodo, ReporteDisponibilidad reporte) {
        estadoActual(resultados, reporte);
        Optional<AlertasPeriodo> base = resultados.dato(Fuente.BASE_LECTURA, Consultas.LECTURA, DatosBaseLectura.class)
                .flatMap(d -> d.resultado(PROYECCION, AlertasPeriodo.class));
        if (periodo.cubiertoPorEventos()) {
            base.ifPresent(a -> {
                // Una severidad o un estado fuera del conjunto esperado deja el KPI en null en vez de perder esas alertas
                if (conocidas(Optional.of(a.alertasPorSeveridad()), SEVERIDADES)) {
                    reporte.poner("alertas_periodo_por_severidad", completar(a.alertasPorSeveridad(), SEVERIDADES, false));
                }
                if (conocidas(Optional.of(a.envios()), ENVIOS)) {
                    reporte.poner("envios_periodo", completar(a.envios(), ENVIOS, true));
                }
            });
        } else {
            respaldoHttp(resultados, reporte);
        }
        base.ifPresent(a -> {
            Map<String, BigDecimal> atencion = new LinkedHashMap<>();
            atencion.put("general", a.atencionGeneral());
            SEVERIDADES.forEach(s -> atencion.put(s, a.atencionPorSeveridad().get(s)));
            reporte.poner("tiempo_promedio_atencion_minutos", atencion);
        });
    }

    private static void estadoActual(ResultadosFuentes resultados, ReporteDisponibilidad reporte) {
        resultados.dato(Fuente.NOTIFICACIONES, Consultas.ESTADO, JsonNode.class).ifPresent(estado -> {
            Optional<Long> criticas = LectorResumen.entero(estado, List.of("critical_alerts_pending"));
            Optional<Map<String, Long>> porSeveridad = LectorResumen.conteos(estado, List.of("by_severity"));
            Optional<Map<String, Long>> entregas = LectorResumen.conteos(estado, List.of("deliveries"));
            if (criticas.isEmpty() || !conocidas(porSeveridad, SEVERIDADES) || !conocidas(entregas, ENVIOS)) {
                resultados.registrarFallo(Fuente.NOTIFICACIONES);
                return;
            }
            reporte.poner("alertas_criticas_pendientes", criticas.get());
            reporte.poner("alertas_por_severidad", completar(porSeveridad.get(), SEVERIDADES, false));
            reporte.poner("envios", completar(entregas.get(), ENVIOS, true));
        });
    }

    private static void respaldoHttp(ResultadosFuentes resultados, ReporteDisponibilidad reporte) {
        Optional<JsonNode> cuerpo = resultados.dato(Fuente.NOTIFICACIONES, Consultas.PERIODO, JsonNode.class);
        if (cuerpo.isEmpty()) {
            return;
        }
        Optional<JsonNode> summary = LectorResumen.bloque(cuerpo.get());
        Optional<Map<String, Long>> porSeveridad = summary.flatMap(s -> LectorResumen.conteos(s, List.of("by_severity")));
        Optional<Map<String, Long>> porEnvio = summary.flatMap(s -> LectorResumen.conteos(s, List.of("by_delivery_status")));
        if (!conocidas(porSeveridad, SEVERIDADES) || !conocidas(porEnvio, ENVIOS)) {
            resultados.registrarFallo(Fuente.NOTIFICACIONES);
            return;
        }
        reporte.poner("alertas_periodo_por_severidad", completar(porSeveridad.get(), SEVERIDADES, false));
        reporte.poner("envios_periodo", completar(porEnvio.get(), ENVIOS, true));
    }

    /**
     * true si el conteo vino y todas sus claves son conocidas. Una severidad o un estado de envío desconocido (por
     * ejemplo "URGENTE") es un dato mal formado: no se descarta en silencio publicando ceros.
     */
    private static boolean conocidas(Optional<Map<String, Long>> conteos, List<String> claves) {
        // Una clave null (por ejemplo una alerta creada sin severidad) tampoco es conocida
        return conteos.isPresent() && conteos.get().keySet().stream().allMatch(c -> c != null && claves.contains(c));
    }

    /** Objeto con todas las claves esperadas (0 si no vienen); en minúsculas para los envíos, como en el contrato. */
    private static Map<String, Long> completar(Map<String, Long> conteos, List<String> claves, boolean minusculas) {
        Map<String, Long> salida = new LinkedHashMap<>();
        for (String clave : claves) {
            salida.put(minusculas ? clave.toLowerCase(Locale.ROOT) : clave, conteos.getOrDefault(clave, 0L));
        }
        return salida;
    }
}
