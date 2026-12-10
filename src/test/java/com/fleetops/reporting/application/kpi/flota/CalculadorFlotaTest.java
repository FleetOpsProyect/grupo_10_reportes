package com.fleetops.reporting.application.kpi.flota;

import static org.assertj.core.api.Assertions.assertThat;

import com.fleetops.reporting.application.Fuente;
import com.fleetops.reporting.application.PeriodoConsulta;
import com.fleetops.reporting.application.ReporteDisponibilidad;
import com.fleetops.reporting.application.fuentes.Consultas;
import com.fleetops.reporting.application.fuentes.DatosBaseLectura;
import com.fleetops.reporting.application.fuentes.ResultadosFuentes;
import com.fleetops.reporting.config.AliasResumen;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class CalculadorFlotaTest {

    static final AliasResumen ALIAS = AliasResumen.con(Map.of(
            "vehiculos", Map.of(
                    "total", List.of("total"),
                    "estados", List.of("por_estado", "by_status"),
                    "activo", List.of("ACTIVO", "ACTIVE"),
                    "bloqueado", List.of("BLOQUEADO", "BLOCKED"),
                    "mantenimiento", List.of("EN_MANTENIMIENTO"),
                    "inactivodocumentos", List.of("INACTIVO_DOCUMENTOS"),
                    "baja", List.of("DADO_DE_BAJA")),
            "asignaciones", Map.of(
                    "estados", List.of("por_estado"),
                    "encurso", List.of("EN_CURSO"))));

    private static final String VEHICULOS = """
            {"contenido":[],"resumen":{"total":155,"por_estado":{"ACTIVO":138,"BLOQUEADO":4,"EN_MANTENIMIENTO":5,
             "INACTIVO_DOCUMENTOS":3,"DADO_DE_BAJA":5}}}""";
    private static final String ASIGNACIONES = """
            {"contenido":[],"resumen":{"por_estado":{"EN_CURSO":30,"PENDIENTE":4}}}""";

    private final JsonMapper json = JsonMapper.builder().build();
    private final CalculadorFlota calculador = new CalculadorFlota(ALIAS);
    private final ReporteDisponibilidad reporte = new ReporteDisponibilidad(PeriodoConsulta.sinRango(), "x");

    private ResultadosFuentes resultados(String vehiculos, String asignaciones) {
        ResultadosFuentes r = new ResultadosFuentes();
        if (vehiculos == null) {
            r.registrarFallo(Fuente.VEHICULOS);
        } else {
            r.registrarExito(Fuente.VEHICULOS, Consultas.RESUMEN, json.readTree(vehiculos));
        }
        if (asignaciones == null) {
            r.registrarFallo(Fuente.ASIGNACIONES);
        } else {
            r.registrarExito(Fuente.ASIGNACIONES, Consultas.RESUMEN, json.readTree(asignaciones));
        }
        return r;
    }

    @Test
    void calculaLaDisponibilidadDeHoyComoEnElProceso8() {
        calculador.calcular(resultados(VEHICULOS, ASIGNACIONES), PeriodoConsulta.sinRango(), reporte);

        // Los 5 dados de baja no cuentan en total_flota
        assertThat(reporte.kpi("total_flota")).isEqualTo(150L);
        assertThat(reporte.kpi("porcentaje_flota_operativa")).isEqualTo("92.0%");
        assertThat(reporte.kpi("vehiculos_en_asignacion")).isEqualTo(30L);
        assertThat(reporte.kpi("vehiculos_disponibles")).isEqualTo(108L);
        assertThat(reporte.kpi("porcentaje_disponibilidad_flota")).isEqualTo("72.0%");
        assertThat(reporte.kpi("vehiculos_bloqueados")).isEqualTo(4L);
        assertThat(reporte.kpi("vehiculos_en_mantenimiento")).isEqualTo(5L);
        assertThat(reporte.kpi("vehiculos_inactivos_por_documentos")).isEqualTo(3L);
    }

    @Test
    void siSoloFallaAsignacionesQuedanEnNullLosQueDependenDeElla() {
        ResultadosFuentes r = resultados(VEHICULOS, null);

        calculador.calcular(r, PeriodoConsulta.sinRango(), reporte);

        assertThat(reporte.kpi("total_flota")).isEqualTo(150L);
        assertThat(reporte.kpi("vehiculos_en_asignacion")).isNull();
        assertThat(reporte.kpi("vehiculos_disponibles")).isNull();
        assertThat(reporte.kpi("porcentaje_disponibilidad_flota")).isNull();
    }

    @Test
    void siFallaVehiculosSusKpisQuedanEnNull() {
        calculador.calcular(resultados(null, ASIGNACIONES), PeriodoConsulta.sinRango(), reporte);

        assertThat(reporte.kpi("total_flota")).isNull();
        assertThat(reporte.kpi("porcentaje_flota_operativa")).isNull();
        assertThat(reporte.kpi("vehiculos_disponibles")).isNull();
        assertThat(reporte.kpi("vehiculos_en_asignacion")).isEqualTo(30L);
    }

    @Test
    void una200SinBloqueResumenCuentaComoFuenteCaida() {
        ResultadosFuentes r = resultados("{\"contenido\":[]}", ASIGNACIONES);

        calculador.calcular(r, PeriodoConsulta.sinRango(), reporte);

        assertThat(r.codigosNoDisponibles()).containsExactly("vehiculos");
        assertThat(reporte.kpi("total_flota")).isNull();
    }

    @Test
    void unConteoMalFormadoCuentaComoFuenteCaidaYNoComoCero() {
        ResultadosFuentes r = resultados("{\"resumen\":{\"total\":150,\"por_estado\":{\"ACTIVO\":\"138\"}}}",
                "{\"resumen\":{\"por_estado\":[{\"estado\":\"EN_CURSO\"}]}}");

        calculador.calcular(r, PeriodoConsulta.sinRango(), reporte);

        assertThat(r.codigosNoDisponibles()).containsExactly("vehiculos", "asignaciones");
        assertThat(reporte.kpi("porcentaje_flota_operativa")).isNull();
        assertThat(reporte.kpi("vehiculos_en_asignacion")).isNull();
    }

    @Test
    void conFlotaVaciaLosPorcentajesSon0() {
        calculador.calcular(resultados("{\"resumen\":{\"total\":0,\"por_estado\":{}}}", ASIGNACIONES),
                PeriodoConsulta.sinRango(), reporte);

        assertThat(reporte.kpi("porcentaje_flota_operativa")).isEqualTo("0.0%");
        assertThat(reporte.kpi("porcentaje_disponibilidad_flota")).isEqualTo("0.0%");
        assertThat(reporte.kpi("vehiculos_disponibles")).isEqualTo(0L);
    }

    @Test
    void tomaLosKpisDelPeriodoDeLaBaseDeLectura() {
        ResultadosFuentes r = resultados(VEHICULOS, ASIGNACIONES);
        var top = List.of(new VehiculoFueraServicio("V1", new BigDecimal("4.0"), "BLOCKED"));
        r.registrarExito(Fuente.BASE_LECTURA, Consultas.LECTURA,
                new DatosBaseLectura(null, Map.of(CalculadorFlota.PROYECCION, new FlotaPeriodo("87.5%", top))));

        calculador.calcular(r, PeriodoConsulta.sinRango(), reporte);

        assertThat(reporte.kpi("porcentaje_tiempo_disponible_periodo")).isEqualTo("87.5%");
        assertThat(reporte.kpi("top_vehiculos_fuera_de_servicio")).isEqualTo(top);
    }

    @Test
    void soportaTotalEnRaizYResumenPlanoDelGatewayParaVehiculosYAsignaciones() {
        String vehiculosGateway = """
                {"content":[],"page":0,"size":1,"total":4,"summary":{"ACTIVE":2,"ON_ROUTE":1,"BLOCKED":1,"IN_MAINTENANCE":0,"INACTIVE_EXPIRED_DOCUMENTS":0}}""";
        String asignacionesGateway = """
                {"items":[],"page":1,"size":1,"total":1,"resumen":{"EN_CURSO":1,"FINALIZADA":0,"INTERRUMPIDA_POR_INCIDENTE":0,"PENDIENTE":1}}""";

        calculador.calcular(resultados(vehiculosGateway, asignacionesGateway), PeriodoConsulta.sinRango(), reporte);

        assertThat(reporte.kpi("total_flota")).isEqualTo(4L);
        assertThat(reporte.kpi("vehiculos_bloqueados")).isEqualTo(1L);
        assertThat(reporte.kpi("vehiculos_en_asignacion")).isEqualTo(1L);
        assertThat(reporte.kpi("vehiculos_disponibles")).isEqualTo(1L);
        assertThat(reporte.kpi("porcentaje_flota_operativa")).isEqualTo("50.0%");
    }

    @Test
    void siElTotalDelResumenEsInvalidoNoUsaElDeLaRaiz() {
        String vehiculosInvalido = "{\"total\":4,\"summary\":{\"total\":-1,\"by_status\":{\"ACTIVE\":2}}}";

        ResultadosFuentes r = resultados(vehiculosInvalido, ASIGNACIONES);
        calculador.calcular(r, PeriodoConsulta.sinRango(), reporte);

        assertThat(r.codigosNoDisponibles()).containsExactly("vehiculos");
        assertThat(reporte.kpi("total_flota")).isNull();
    }
}
