package com.fleetops.reporting.application.kpi.alertas;

import static org.assertj.core.api.Assertions.assertThat;

import com.fleetops.reporting.application.Fuente;
import com.fleetops.reporting.application.PeriodoConsulta;
import com.fleetops.reporting.application.RangoReporte;
import com.fleetops.reporting.application.ReporteDisponibilidad;
import com.fleetops.reporting.application.fuentes.Consultas;
import com.fleetops.reporting.application.fuentes.DatosBaseLectura;
import com.fleetops.reporting.application.fuentes.ResultadosFuentes;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class CalculadorAlertasTest {

    private static final PeriodoConsulta CUBIERTO = new PeriodoConsulta(RangoReporte.MES_ACTUAL,
            LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30), true);
    private static final AlertasPeriodo BASE = new AlertasPeriodo(Map.of("CRITICAL", 2L, "INFO", 5L),
            Map.of("SENT", 9L, "FAILED", 1L), Map.of("CRITICAL", new BigDecimal("12.5")), new BigDecimal("30.0"));
    private static final String ESTADO = """
            {"critical_alerts_pending":3,"total_notifications":120,"by_severity":{"INFO":40,"WARNING":60,"CRITICAL":20},
             "deliveries":{"pending":2,"sent":115,"failed":3},"generated_at":"2026-10-26T10:15:02-05:00"}""";

    private final JsonMapper json = JsonMapper.builder().build();
    private final CalculadorAlertas calculador = new CalculadorAlertas();

    private ResultadosFuentes resultados(String estado) {
        ResultadosFuentes r = new ResultadosFuentes();
        r.registrarExito(Fuente.NOTIFICACIONES, Consultas.ESTADO, json.readTree(estado));
        r.registrarExito(Fuente.BASE_LECTURA, Consultas.LECTURA,
                new DatosBaseLectura(null, Map.of(CalculadorAlertas.PROYECCION, BASE)));
        return r;
    }

    @Test
    void tomaElEstadoActualSinRecalcularYElPeriodoDeLosEventos() {
        var reporte = new ReporteDisponibilidad(CUBIERTO, "x");

        calculador.calcular(resultados(ESTADO), CUBIERTO, reporte);

        assertThat(reporte.kpi("alertas_criticas_pendientes")).isEqualTo(3L);
        assertThat(reporte.kpi("alertas_por_severidad")).isEqualTo(Map.of("INFO", 40L, "WARNING", 60L, "CRITICAL", 20L));
        assertThat(reporte.kpi("envios")).isEqualTo(Map.of("sent", 115L, "failed", 3L, "pending", 2L));
        assertThat(reporte.kpi("alertas_periodo_por_severidad")).isEqualTo(Map.of("INFO", 5L, "WARNING", 0L, "CRITICAL", 2L));
        assertThat(reporte.kpi("envios_periodo")).isEqualTo(Map.of("sent", 9L, "failed", 1L, "pending", 0L));
        Map<String, BigDecimal> atencion = new HashMap<>();
        atencion.put("general", new BigDecimal("30.0"));
        atencion.put("INFO", null);
        atencion.put("WARNING", null);
        atencion.put("CRITICAL", new BigDecimal("12.5"));
        assertThat(reporte.kpi("tiempo_promedio_atencion_minutos")).isEqualTo(atencion);
    }

    @Test
    void unaAlertaSinSeveridadEnLaBaseDejaElKpiDelPeriodoEnNull() {
        Map<String, Long> porSeveridad = new HashMap<>();
        porSeveridad.put("CRITICAL", 2L);
        porSeveridad.put(null, 1L);
        var base = new AlertasPeriodo(porSeveridad, Map.of("SENT", 3L, "OTRO", 1L), Map.of(), null);
        ResultadosFuentes r = new ResultadosFuentes();
        r.registrarExito(Fuente.BASE_LECTURA, Consultas.LECTURA,
                new DatosBaseLectura(null, Map.of(CalculadorAlertas.PROYECCION, base)));
        var reporte = new ReporteDisponibilidad(CUBIERTO, "x");

        calculador.calcular(r, CUBIERTO, reporte);

        assertThat(reporte.kpi("alertas_periodo_por_severidad")).isNull();
        assertThat(reporte.kpi("envios_periodo")).isNull();
    }

    @Test
    void sinCoberturaElPeriodoSaleDelSummaryDeGetNotifications() {
        var periodo = PeriodoConsulta.sinRango();
        var reporte = new ReporteDisponibilidad(periodo, "x");
        ResultadosFuentes r = resultados(ESTADO);
        r.registrarExito(Fuente.NOTIFICACIONES, Consultas.PERIODO, json.readTree("""
                {"content":[],"summary":{"by_severity":{"INFO":0,"WARNING":0,"CRITICAL":1},
                 "by_delivery_status":{"PENDING":0,"SENT":1,"FAILED":0},
                 "by_acknowledgement_status":{"PENDING":1,"ACKNOWLEDGED":0}}}"""));

        calculador.calcular(r, periodo, reporte);

        assertThat(reporte.kpi("alertas_periodo_por_severidad")).isEqualTo(Map.of("INFO", 0L, "WARNING", 0L, "CRITICAL", 1L));
        assertThat(reporte.kpi("envios_periodo")).isEqualTo(Map.of("sent", 1L, "failed", 0L, "pending", 0L));
        // El tiempo de atención siempre sale de los eventos
        assertThat(reporte.kpi("tiempo_promedio_atencion_minutos")).isNotNull();
    }

    @Test
    void unaSeveridadOUnEstadoDeEnvioDesconocidoCuentaComoCaida() {
        ResultadosFuentes r = resultados("""
                {"critical_alerts_pending":3,"by_severity":{"INFO":1,"URGENTE":7},
                 "deliveries":{"pending":2,"sent":115,"failed":3}}""");
        var reporte = new ReporteDisponibilidad(CUBIERTO, "x");

        calculador.calcular(r, CUBIERTO, reporte);

        assertThat(r.codigosNoDisponibles()).containsExactly("notificaciones");
        assertThat(reporte.kpi("alertas_por_severidad")).isNull();
        assertThat(reporte.kpi("alertas_criticas_pendientes")).isNull();
    }

    @Test
    void unEstadoSinCriticalAlertsPendingCuentaComoCaida() {
        ResultadosFuentes r = resultados("{\"by_severity\":{},\"deliveries\":{}}");
        var reporte = new ReporteDisponibilidad(CUBIERTO, "x");

        calculador.calcular(r, CUBIERTO, reporte);

        assertThat(r.codigosNoDisponibles()).containsExactly("notificaciones");
        assertThat(reporte.kpi("alertas_criticas_pendientes")).isNull();
        assertThat(reporte.kpi("envios")).isNull();
    }

    @Test
    void sinCoberturaYConUnSummaryIncompletoNotificacionesCuentaComoCaida() {
        var periodo = PeriodoConsulta.sinRango();
        ResultadosFuentes r = new ResultadosFuentes();
        r.registrarExito(Fuente.NOTIFICACIONES, Consultas.PERIODO, json.readTree("{\"summary\":{\"by_severity\":{}}}"));
        var reporte = new ReporteDisponibilidad(periodo, "x");

        calculador.calcular(r, periodo, reporte);

        assertThat(r.codigosNoDisponibles()).containsExactly("notificaciones");
        assertThat(reporte.kpi("envios_periodo")).isNull();
    }
}
