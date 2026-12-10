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
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/**
 * HU-06 · Uso operativo de la flota.
 * <ul>
 *   <li>Estado actual (HTTP): GET /route de Telemetría (G6) con soporte tanto para el contrato real paginado
 *       ({@code {contenido, total}} + {@code GET /route?estado=EN_CURSO&page=0&size=1}) como para bloque
 *       {@code summary/resumen}, y asignaciones pendientes de GET /assignment/active (misma llamada de la HU-03).</li>
 *   <li>Período (base de lectura): km recorridos, rutas iniciadas, finalizadas e interrumpidas y duración promedio,
 *       a partir de route_started_event y route_completed_event de Telemetría. km_recorridos_periodo se omite sin rango.</li>
 * </ul>
 */
@Component
@Order(40)
public class CalculadorUso implements CalculadorKpi {

    public static final String PROYECCION = "uso";
    private static final List<String> TOTAL_LISTADO = List.of("total", "total_elements");

    private final AliasResumen alias;

    public CalculadorUso(AliasResumen alias) {
        this.alias = alias;
    }

    @Override
    public void calcular(ResultadosFuentes resultados, PeriodoConsulta periodo, ReporteDisponibilidad reporte) {
        telemetria(resultados, reporte);
        resultados.dato(Fuente.ASIGNACIONES, Consultas.RESUMEN, JsonNode.class)
                .flatMap(LectorResumen::bloque)
                .flatMap(b -> LectorResumen.conteosOPlanos(b, alias.de("asignaciones", "estados")))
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
        Optional<BigDecimal> distancia = bloque.isPresent()
                ? bloque.flatMap(b -> LectorResumen.numero(b, alias.de("telemetria", "distancia")))
                        .filter(d -> d >= 0)
                        .map(d -> Formato.redondear(d, 2))
                : distanciaDesdeListado(cuerpo.get());
        Optional<JsonNode> nodoEnCurso = resultados.dato(Fuente.TELEMETRIA, Consultas.EN_CURSO, JsonNode.class);
        Optional<Long> enCurso = nodoEnCurso.isPresent()
                ? LectorResumen.entero(nodoEnCurso.get(), TOTAL_LISTADO)
                : bloque.flatMap(b -> LectorResumen.entero(b, alias.de("telemetria", "encurso")));
        if (distancia.isEmpty() || enCurso.isEmpty()) {
            resultados.registrarFallo(Fuente.TELEMETRIA);
            return;
        }
        reporte.poner("distancia_total_recorrida_km", distancia.get());
        reporte.poner("rutas_en_curso", enCurso.get());
    }

    private static Optional<BigDecimal> distanciaDesdeListado(JsonNode cuerpo) {
        Optional<Long> total = LectorResumen.entero(cuerpo, TOTAL_LISTADO);
        if (total.isEmpty()) {
            return Optional.empty();
        }
        JsonNode contenido = cuerpo.get("contenido");
        if (contenido == null || !contenido.isArray() || contenido.size() != total.get()) {
            return Optional.empty();
        }
        BigDecimal suma = BigDecimal.ZERO;
        for (JsonNode ruta : contenido) {
            if (ruta == null || !ruta.isObject()) {
                return Optional.empty();
            }
            Optional<BigDecimal> km = distanciaRuta(ruta);
            if (km.isEmpty()) {
                return Optional.empty();
            }
            suma = suma.add(km.get());
        }
        return Optional.of(suma.setScale(2, RoundingMode.HALF_UP));
    }

    private static Optional<BigDecimal> distanciaRuta(JsonNode ruta) {
        JsonNode campoKm = ruta.has("distancia_recorrida_km")
                ? ruta.get("distancia_recorrida_km")
                : ruta.get("distance_km");
        if (campoKm == null || campoKm.isNull()) {
            JsonNode estado = ruta.has("estado") ? ruta.get("estado") : ruta.get("route_status");
            String textoEstado = estado != null && estado.isString() ? estado.asString() : "";
            if ("EN_CURSO".equalsIgnoreCase(textoEstado) || "IN_PROGRESS".equalsIgnoreCase(textoEstado)) {
                return Optional.of(BigDecimal.ZERO);
            }
            return Optional.empty();
        }
        if (!campoKm.isNumber() || campoKm.decimalValue().signum() < 0) {
            return Optional.empty();
        }
        return Optional.of(campoKm.decimalValue());
    }
}
