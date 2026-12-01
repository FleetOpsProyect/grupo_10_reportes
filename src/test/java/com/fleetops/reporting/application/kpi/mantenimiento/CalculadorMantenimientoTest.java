package com.fleetops.reporting.application.kpi.mantenimiento;

import static org.assertj.core.api.Assertions.assertThat;

import com.fleetops.reporting.application.Fuente;
import com.fleetops.reporting.application.PeriodoConsulta;
import com.fleetops.reporting.application.ReporteDisponibilidad;
import com.fleetops.reporting.application.fuentes.Consultas;
import com.fleetops.reporting.application.fuentes.DatosBaseLectura;
import com.fleetops.reporting.application.fuentes.ResultadosFuentes;
import com.fleetops.reporting.application.kpi.mantenimiento.MantenimientoPeriodo.VehiculoOrdenes;
import com.fleetops.reporting.config.AliasResumen;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class CalculadorMantenimientoTest {

    private static final AliasResumen ALIAS = AliasResumen.con(Map.of("mantenimiento", Map.of(
            "por-estado", List.of("by_status"),
            "por-tipo", List.of("by_type"),
            "pendiente", List.of("PROGRAMADO_PENDIENTE"),
            "en-proceso", List.of("EN_PROCESO"),
            "preventivo", List.of("PREVENTIVO", "PREVENTIVE"),
            "correctivo", List.of("CORRECTIVO", "CORRECTIVE"),
            "promedio-horas", List.of("avg_repair_hours"))));

    private final JsonMapper json = JsonMapper.builder().build();
    private final CalculadorMantenimiento calculador = new CalculadorMantenimiento(ALIAS);
    private final ReporteDisponibilidad reporte = new ReporteDisponibilidad(PeriodoConsulta.sinRango(), "x");

    private ResultadosFuentes con(String cuerpo) {
        ResultadosFuentes r = new ResultadosFuentes();
        r.registrarExito(Fuente.MANTENIMIENTO, Consultas.RESUMEN, json.readTree(cuerpo));
        return r;
    }

    @Test
    void calculaOrdenesAbiertasYPorcentajePreventivoComoEnElProceso8() {
        calculador.calcular(con("""
                {"contenido":[],"resumen":{"by_status":{"PROGRAMADO_PENDIENTE":4,"EN_PROCESO":3,"COMPLETADO":40},
                 "by_type":{"PREVENTIVO":42,"CORRECTIVO":5},"avg_repair_hours":18.5}}"""), PeriodoConsulta.sinRango(), reporte);

        assertThat(reporte.kpi("ordenes_abiertas")).isEqualTo(7L);
        assertThat(reporte.kpi("ordenes_preventivas")).isEqualTo(42L);
        assertThat(reporte.kpi("ordenes_correctivas")).isEqualTo(5L);
        assertThat(reporte.kpi("porcentaje_mantenimiento_preventivo")).isEqualTo("89.36%");
        assertThat(reporte.kpi("tiempo_medio_reparacion_horas")).isEqualTo(18.5);
    }

    @Test
    void aceptaLosConteosComoListaYPromedioNull() {
        calculador.calcular(con("""
                {"resumen":{"by_status":[{"status":"EN_PROCESO","count":2}],
                 "by_type":[{"type":"PREVENTIVO","count":0},{"type":"CORRECTIVO","count":0}],"avg_repair_hours":null}}"""),
                PeriodoConsulta.sinRango(), reporte);

        assertThat(reporte.kpi("ordenes_abiertas")).isEqualTo(2L);
        // Sin preventivas ni correctivas el porcentaje no se puede calcular: null
        assertThat(reporte.kpi("porcentaje_mantenimiento_preventivo")).isNull();
        assertThat(reporte.kpi("tiempo_medio_reparacion_horas")).isNull();
    }

    @Test
    void sinElResumenEsperadoLaFuenteCuentaComoCaida() {
        ResultadosFuentes r = con("{\"contenido\":[]}");

        calculador.calcular(r, PeriodoConsulta.sinRango(), reporte);

        assertThat(r.codigosNoDisponibles()).containsExactly("mantenimiento");
        assertThat(reporte.kpi("ordenes_abiertas")).isNull();
    }

    @Test
    void tomaLosCompletadosDelPeriodoDeLaBaseDeLectura() {
        ResultadosFuentes r = new ResultadosFuentes();
        var top = List.of(new VehiculoOrdenes("V1", 3));
        r.registrarExito(Fuente.BASE_LECTURA, Consultas.LECTURA, new DatosBaseLectura(null, Map.of(
                CalculadorMantenimiento.PROYECCION, new MantenimientoPeriodo(Map.of("PREVENTIVE", 4L, "CORRECTIVE", 2L), top))));

        calculador.calcular(r, PeriodoConsulta.sinRango(), reporte);

        assertThat(reporte.kpi("mantenimientos_completados_periodo"))
                .isEqualTo(Map.of("total", 6L, "PREVENTIVE", 4L, "CORRECTIVE", 2L));
        assertThat(reporte.kpi("top_vehiculos_mantenimiento")).isEqualTo(top);
        // Mantenimiento HTTP no se consultó: sus KPIs quedan en null
        assertThat(reporte.kpi("ordenes_abiertas")).isNull();
    }
}
