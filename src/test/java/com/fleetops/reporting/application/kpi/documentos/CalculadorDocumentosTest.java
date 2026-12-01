package com.fleetops.reporting.application.kpi.documentos;

import static org.assertj.core.api.Assertions.assertThat;

import com.fleetops.reporting.application.Fuente;
import com.fleetops.reporting.application.PeriodoConsulta;
import com.fleetops.reporting.application.ReporteDisponibilidad;
import com.fleetops.reporting.application.fuentes.Consultas;
import com.fleetops.reporting.application.fuentes.ResultadosFuentes;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class CalculadorDocumentosTest {

    private final JsonMapper json = JsonMapper.builder().build();
    private final CalculadorDocumentos calculador = new CalculadorDocumentos();
    private final ReporteDisponibilidad reporte = new ReporteDisponibilidad(PeriodoConsulta.sinRango(), "x");

    private void registrar(ResultadosFuentes r, String id, String cuerpo) {
        r.registrarExito(Fuente.DOCUMENTACION, id, json.readTree(cuerpo));
    }

    private ResultadosFuentes completo() {
        ResultadosFuentes r = new ResultadosFuentes();
        registrar(r, Consultas.porVencer("VEHICLE"), "{\"horizon_days\":30,\"content\":[],\"total_elements\":4}");
        registrar(r, Consultas.porVencer("DRIVER"), "{\"horizon_days\":30,\"content\":[],\"total_elements\":2}");
        registrar(r, Consultas.vencidos("VEHICLE"), "{\"content\":[],\"total_elements\":1}");
        registrar(r, Consultas.vencidos("DRIVER"), "{\"content\":[],\"total_elements\":0}");
        return r;
    }

    @Test
    void sumaPorVencerYVencidosDeVehiculosYConductores() {
        calculador.calcular(completo(), PeriodoConsulta.sinRango(), reporte);

        assertThat(reporte.kpi("documentos_por_vencer_30d")).isEqualTo(Map.of("total", 6L, "VEHICLE", 4L, "DRIVER", 2L));
        assertThat(reporte.kpi("documentos_vencidos")).isEqualTo(Map.of("total", 1L, "VEHICLE", 1L, "DRIVER", 0L));
    }

    @Test
    void siDocumentacionFallaAmbosCamposQuedanEnNull() {
        ResultadosFuentes r = completo();
        r.registrarFallo(Fuente.DOCUMENTACION);

        calculador.calcular(r, PeriodoConsulta.sinRango(), reporte);

        assertThat(reporte.kpi("documentos_por_vencer_30d")).isNull();
        assertThat(reporte.kpi("documentos_vencidos")).isNull();
    }

    @Test
    void unaRespuestaSinTotalElementsCuentaComoCaida() {
        ResultadosFuentes r = new ResultadosFuentes();
        registrar(r, Consultas.porVencer("VEHICLE"), "{\"total_elements\":4}");
        registrar(r, Consultas.porVencer("DRIVER"), "{\"content\":[]}");
        registrar(r, Consultas.vencidos("VEHICLE"), "{\"total_elements\":1}");
        registrar(r, Consultas.vencidos("DRIVER"), "{\"total_elements\":0}");

        calculador.calcular(r, PeriodoConsulta.sinRango(), reporte);

        assertThat(r.codigosNoDisponibles()).containsExactly("documentacion");
        assertThat(reporte.kpi("documentos_por_vencer_30d")).isNull();
    }

    @Test
    void unTotalQueSeDesbordaCuentaComoCaida() {
        ResultadosFuentes r = completo();
        registrar(r, Consultas.vencidos("VEHICLE"), "{\"total_elements\":9223372036854775807}");
        registrar(r, Consultas.vencidos("DRIVER"), "{\"total_elements\":1}");

        calculador.calcular(r, PeriodoConsulta.sinRango(), reporte);

        assertThat(r.codigosNoDisponibles()).containsExactly("documentacion");
        assertThat(reporte.kpi("documentos_vencidos")).isNull();
    }
}
