package com.fleetops.reporting.application.kpi.documentos;

import static org.assertj.core.api.Assertions.assertThat;

import com.fleetops.reporting.application.Fuente;
import com.fleetops.reporting.application.PeriodoConsulta;
import com.fleetops.reporting.application.ReporteDisponibilidad;
import com.fleetops.reporting.application.fuentes.Consultas;
import com.fleetops.reporting.application.fuentes.DatosBaseLectura;
import com.fleetops.reporting.application.fuentes.ResultadosFuentes;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CalculadorDocumentosTest {

    private final CalculadorDocumentos calculador = new CalculadorDocumentos();
    private final ReporteDisponibilidad reporte = new ReporteDisponibilidad(PeriodoConsulta.sinRango(), "x");

    private static Map<String, Long> conteo(long total, long vehiculos, long conductores) {
        return Map.of("total", total, "VEHICLE", vehiculos, "DRIVER", conductores);
    }

    @Test
    void leeLosConteosDesdeLaBaseDeLectura() {
        ResultadosFuentes r = new ResultadosFuentes();
        r.registrarExito(Fuente.BASE_LECTURA, Consultas.LECTURA, new DatosBaseLectura(null,
                Map.of(CalculadorDocumentos.PROYECCION, new DocumentosEstado(conteo(5, 3, 2), conteo(2, 2, 0)))));

        calculador.calcular(r, PeriodoConsulta.sinRango(), reporte);

        assertThat(reporte.kpi("documentos_por_vencer_30d")).isEqualTo(conteo(5, 3, 2));
        assertThat(reporte.kpi("documentos_vencidos")).isEqualTo(conteo(2, 2, 0));
    }

    @Test
    void siLaBaseDeLecturaFallaAmbosCamposQuedanEnNull() {
        ResultadosFuentes r = new ResultadosFuentes();
        r.registrarFallo(Fuente.BASE_LECTURA);

        calculador.calcular(r, PeriodoConsulta.sinRango(), reporte);

        assertThat(reporte.kpi("documentos_por_vencer_30d")).isNull();
        assertThat(reporte.kpi("documentos_vencidos")).isNull();
        assertThat(r.codigosNoDisponibles()).containsExactly("base_lectura");
    }

    @Test
    void sinResultadoDeDocumentosLosCamposQuedanEnNull() {
        ResultadosFuentes r = new ResultadosFuentes();
        r.registrarExito(Fuente.BASE_LECTURA, Consultas.LECTURA, new DatosBaseLectura(null, Map.of()));

        calculador.calcular(r, PeriodoConsulta.sinRango(), reporte);

        assertThat(reporte.kpi("documentos_por_vencer_30d")).isNull();
        assertThat(reporte.kpi("documentos_vencidos")).isNull();
    }
}
