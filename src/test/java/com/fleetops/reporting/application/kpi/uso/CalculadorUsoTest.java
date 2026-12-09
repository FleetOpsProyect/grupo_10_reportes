package com.fleetops.reporting.application.kpi.uso;

import static org.assertj.core.api.Assertions.assertThat;

import com.fleetops.reporting.application.Fuente;
import com.fleetops.reporting.application.PeriodoConsulta;
import com.fleetops.reporting.application.RangoReporte;
import com.fleetops.reporting.application.ReporteDisponibilidad;
import com.fleetops.reporting.application.fuentes.Consultas;
import com.fleetops.reporting.application.fuentes.DatosBaseLectura;
import com.fleetops.reporting.application.fuentes.ResultadosFuentes;
import com.fleetops.reporting.config.AliasResumen;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class CalculadorUsoTest {

    private static final AliasResumen ALIAS = AliasResumen.con(Map.of(
            "telemetria", Map.of("distancia", List.of("distancia_total_km"), "encurso", List.of("rutas_en_curso")),
            "asignaciones", Map.of("estados", List.of("por_estado"), "pendiente", List.of("PENDIENTE"))));
    private static final PeriodoConsulta MES = new PeriodoConsulta(RangoReporte.MES_ACTUAL, LocalDate.of(2026, 11, 1),
            LocalDate.of(2026, 11, 30), true);
    private static final UsoPeriodo USO = new UsoPeriodo(new BigDecimal("125.50"), 6, 4, 1, new BigDecimal("42.5"));

    private final JsonMapper json = JsonMapper.builder().build();
    private final CalculadorUso calculador = new CalculadorUso(ALIAS);

    private ResultadosFuentes completo() {
        ResultadosFuentes r = new ResultadosFuentes();
        r.registrarExito(Fuente.TELEMETRIA, Consultas.RESUMEN,
                json.readTree("{\"resumen\":{\"distancia_total_km\":15230.456,\"rutas_en_curso\":12}}"));
        r.registrarExito(Fuente.ASIGNACIONES, Consultas.RESUMEN,
                json.readTree("{\"resumen\":{\"por_estado\":{\"EN_CURSO\":30,\"PENDIENTE\":4}}}"));
        r.registrarExito(Fuente.BASE_LECTURA, Consultas.LECTURA,
                new DatosBaseLectura(null, Map.of(CalculadorUso.PROYECCION, USO)));
        return r;
    }

    @Test
    void llenaElEstadoActualYElPeriodoDesdeResumen() {
        var reporte = new ReporteDisponibilidad(MES, "x");

        calculador.calcular(completo(), MES, reporte);

        assertThat(reporte.kpi("distancia_total_recorrida_km")).isEqualTo(new BigDecimal("15230.46"));
        assertThat(reporte.kpi("rutas_en_curso")).isEqualTo(12L);
        assertThat(reporte.kpi("asignaciones_pendientes")).isEqualTo(4L);
        assertThat(reporte.kpi("km_recorridos_periodo")).isEqualTo(new BigDecimal("125.50"));
        assertThat(reporte.kpi("rutas_periodo")).isEqualTo(Map.of("iniciadas", 6L, "finalizadas", 4L, "interrumpidas", 1L));
        assertThat(reporte.kpi("duracion_promedio_ruta_minutos")).isEqualTo(new BigDecimal("42.5"));
    }

    @Test
    void llenaElEstadoActualDesdeElListadoPaginadoRealDeTelemetria() {
        ResultadosFuentes r = new ResultadosFuentes();
        r.registrarExito(Fuente.TELEMETRIA, Consultas.RESUMEN, json.readTree("""
                {
                  "contenido": [
                    {"id": "r1", "distancia_recorrida_km": 1.33, "estado": "FINALIZADA"},
                    {"id": "r2", "distancia_recorrida_km": 11.12, "estado": "INTERRUMPIDA"},
                    {"id": "r3", "distancia_recorrida_km": null, "estado": "EN_CURSO"},
                    {"id": "r4", "distance_km": 2.5, "route_status": "COMPLETED"},
                    {"id": "r5", "distance_km": null, "route_status": "IN_PROGRESS"}
                  ],
                  "page": 0,
                  "size": 100,
                  "total": 5
                }"""));
        r.registrarExito(Fuente.TELEMETRIA, Consultas.EN_CURSO,
                json.readTree("{\"contenido\":[],\"page\":0,\"size\":1,\"total\":2}"));
        var reporte = new ReporteDisponibilidad(MES, "x");

        calculador.calcular(r, MES, reporte);

        assertThat(r.codigosNoDisponibles()).isEmpty();
        assertThat(reporte.kpi("distancia_total_recorrida_km")).isEqualTo(new BigDecimal("14.95"));
        assertThat(reporte.kpi("rutas_en_curso")).isEqualTo(2L);
    }

    @Test
    void rechazaListadoPaginadoIncompletoOConDatosMalFormados() {
        for (String listadoInvalido : new String[]{
                // página incompleta (total mayor que los elementos disponibles)
                "{\"contenido\":[{\"distancia_recorrida_km\":5.0,\"estado\":\"FINALIZADA\"}],\"total\":2}",
                // más elementos que total
                "{\"contenido\":[{\"distancia_recorrida_km\":5.0,\"estado\":\"FINALIZADA\"}],\"total\":0}",
                // ruta cerrada con distancia nula
                "{\"contenido\":[{\"distancia_recorrida_km\":null,\"estado\":\"FINALIZADA\"}],\"total\":1}",
                // distancia negativa
                "{\"contenido\":[{\"distancia_recorrida_km\":-1.0,\"estado\":\"FINALIZADA\"}],\"total\":1}",
                // distancia como texto
                "{\"contenido\":[{\"distancia_recorrida_km\":\"1.33\",\"estado\":\"FINALIZADA\"}],\"total\":1}",
                // elemento que no es objeto
                "{\"contenido\":[123],\"total\":1}",
                // sin arreglo contenido
                "{\"total\":0}",
                // sin campo total
                "{\"contenido\":[]}"
        }) {
            ResultadosFuentes r = new ResultadosFuentes();
            r.registrarExito(Fuente.TELEMETRIA, Consultas.RESUMEN, json.readTree(listadoInvalido));
            r.registrarExito(Fuente.TELEMETRIA, Consultas.EN_CURSO, json.readTree("{\"total\":0}"));
            var reporte = new ReporteDisponibilidad(MES, "x");

            calculador.calcular(r, MES, reporte);

            assertThat(r.codigosNoDisponibles()).containsExactly("telemetria");
            assertThat(reporte.kpi("distancia_total_recorrida_km")).isNull();
            assertThat(reporte.kpi("rutas_en_curso")).isNull();
        }
    }

    @Test
    void rechazaConteoEnCursoMalFormado() {
        ResultadosFuentes r = new ResultadosFuentes();
        r.registrarExito(Fuente.TELEMETRIA, Consultas.RESUMEN, json.readTree("{\"contenido\":[],\"total\":0}"));
        r.registrarExito(Fuente.TELEMETRIA, Consultas.EN_CURSO, json.readTree("{\"total\":\"dos\"}"));
        var reporte = new ReporteDisponibilidad(MES, "x");

        calculador.calcular(r, MES, reporte);

        assertThat(r.codigosNoDisponibles()).containsExactly("telemetria");
        assertThat(reporte.kpi("distancia_total_recorrida_km")).isNull();
        assertThat(reporte.kpi("rutas_en_curso")).isNull();
    }

    @Test
    void sinRangoSeOmitenLosKmDelPeriodo() {
        var periodo = PeriodoConsulta.sinRango();
        var reporte = new ReporteDisponibilidad(periodo, "x");

        calculador.calcular(completo(), periodo, reporte);

        assertThat(reporte.getKpis()).doesNotContainKey("km_recorridos_periodo");
        assertThat(reporte.kpi("rutas_periodo")).isNotNull();
    }

    @Test
    void siTelemetriaNoTraeElResumenCuentaComoCaida() {
        ResultadosFuentes r = new ResultadosFuentes();
        r.registrarExito(Fuente.TELEMETRIA, Consultas.RESUMEN, json.readTree("{\"resumen\":{\"rutas_en_curso\":3}}"));
        var reporte = new ReporteDisponibilidad(MES, "x");

        calculador.calcular(r, MES, reporte);

        assertThat(r.codigosNoDisponibles()).containsExactly("telemetria");
        assertThat(reporte.kpi("rutas_en_curso")).isNull();
        assertThat(reporte.kpi("asignaciones_pendientes")).isNull();
        assertThat(reporte.kpi("km_recorridos_periodo")).isNull();
    }

    @Test
    void soportaResumenPlanoDeAsignacionesDelGateway() {
        ResultadosFuentes r = new ResultadosFuentes();
        r.registrarExito(Fuente.ASIGNACIONES, Consultas.RESUMEN,
                json.readTree("{\"items\":[],\"resumen\":{\"EN_CURSO\":1,\"PENDIENTE\":3}}"));
        var reporte = new ReporteDisponibilidad(MES, "x");

        calculador.calcular(r, MES, reporte);

        assertThat(reporte.kpi("asignaciones_pendientes")).isEqualTo(3L);
    }
}
