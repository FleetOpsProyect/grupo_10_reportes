package com.fleetops.reporting.application.kpi;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class LectorResumenTest {

    private final JsonMapper json = JsonMapper.builder().build();

    @Test
    void encuentraElBloqueSummaryOResumen() {
        assertThat(LectorResumen.bloque(json.readTree("{\"summary\":{\"total\":1}}"))).isPresent();
        assertThat(LectorResumen.bloque(json.readTree("{\"resumen\":{\"total\":1}}"))).isPresent();
        assertThat(LectorResumen.bloque(json.readTree("{\"resumen\":\"texto\"}"))).isEmpty();
        assertThat(LectorResumen.bloque(json.readTree("{\"content\":[]}"))).isEmpty();
    }

    @Test
    void leeConteosComoObjetoSinDistinguirMayusculas() {
        JsonNode bloque = json.readTree("{\"por_estado\":{\"activo\":10,\"BLOQUEADO\":2}}");

        Map<String, Long> conteos = LectorResumen.conteos(bloque, List.of("by_status", "por_estado")).orElseThrow();

        assertThat(conteos).containsEntry("ACTIVO", 10L).containsEntry("BLOQUEADO", 2L);
        assertThat(LectorResumen.sumar(conteos, List.of("ACTIVO", "ACTIVE"))).isEqualTo(10);
        assertThat(LectorResumen.sumar(conteos, List.of("INEXISTENTE"))).isZero();
    }

    @Test
    void leeConteosComoListaDeObjetos() {
        JsonNode bloque = json.readTree(
                "{\"by_status\":[{\"status\":\"EN_PROCESO\",\"count\":3},{\"estado\":\"COMPLETADO\",\"total\":7}]}");

        Map<String, Long> conteos = LectorResumen.conteos(bloque, List.of("by_status")).orElseThrow();

        assertThat(conteos).containsEntry("EN_PROCESO", 3L).containsEntry("COMPLETADO", 7L);
    }

    @Test
    void unConteoMalFormadoNoSeConvierteEnCero() {
        assertThat(LectorResumen.conteos(json.readTree("{\"por_estado\":{\"ACTIVO\":\"138\"}}"), List.of("por_estado")))
                .isEmpty();
        assertThat(LectorResumen.conteos(json.readTree("{\"by_status\":[{\"status\":\"X\"}]}"), List.of("by_status")))
                .isEmpty();
        assertThat(LectorResumen.conteos(json.readTree("{\"por_estado\":\"ACTIVO\"}"), List.of("por_estado"))).isEmpty();
        // Un conteo con decimales tampoco es válido
        assertThat(LectorResumen.conteos(json.readTree("{\"por_estado\":{\"ACTIVO\":1.9}}"), List.of("por_estado")))
                .isEmpty();
        assertThat(LectorResumen.entero(json.readTree("{\"n\":1.9}"), List.of("n"))).isEmpty();
        assertThat(LectorResumen.entero(json.readTree("{\"n\":4.0}"), List.of("n"))).contains(4L);
        assertThat(LectorResumen.entero(null, List.of("n"))).isEmpty();
        // Un alias presente con un valor inválido no se reemplaza por el siguiente alias
        assertThat(LectorResumen.entero(json.readTree("{\"total\":-1,\"total_elements\":5}"), List.of("total", "total_elements")))
                .isEmpty();
        assertThat(LectorResumen.entero(json.readTree("{\"total_elements\":5}"), List.of("total", "total_elements")))
                .contains(5L);
        assertThat(LectorResumen.entero(json.readTree("{\"total\":null,\"total_elements\":5}"), List.of("total", "total_elements")))
                .contains(5L);
        assertThat(LectorResumen.numero(json.readTree("{\"a\":\"x\",\"b\":2}"), List.of("a", "b"))).isEmpty();
        assertThat(LectorResumen.conteos(json.readTree("{\"by_status\":[{\"status\":\"X\",\"total\":-1,\"count\":5}]}"),
                List.of("by_status"))).isEmpty();
        // Un objeto vacío sí es válido: no hay vehículos en ningún estado
        assertThat(LectorResumen.conteos(json.readTree("{\"por_estado\":{}}"), List.of("por_estado"))).contains(Map.of());
    }

    @Test
    void sinElCampoNoHayConteos() {
        assertThat(LectorResumen.conteos(json.readTree("{\"otro\":{}}"), List.of("por_estado"))).isEmpty();
        assertThat(LectorResumen.numero(json.readTree("{\"total\":\"5\"}"), List.of("total"))).isEmpty();
        assertThat(LectorResumen.numero(json.readTree("{\"total\":5}"), List.of("total"))).contains(5.0);
    }

    @Test
    void conteosOPlanosSoportaMapaPlanoSinClaveAnidada() {
        assertThat(LectorResumen.conteosOPlanos(json.readTree("{\"ACTIVE\":2,\"IN_MAINTENANCE\":1}"), List.of("por_estado")))
                .contains(Map.of("ACTIVE", 2L, "IN_MAINTENANCE", 1L));
        assertThat(LectorResumen.conteosOPlanos(json.readTree("{\"total\":4}"), List.of("por_estado"))).isEmpty();
        assertThat(LectorResumen.conteosOPlanos(json.readTree("{\"ACTIVE\":\"dos\"}"), List.of("por_estado"))).isEmpty();
        assertThat(LectorResumen.conteosOPlanos(json.readTree("{}"), List.of("por_estado"))).isEmpty();
        assertThat(LectorResumen.conteosOPlanos(null, List.of("por_estado"))).isEmpty();
        assertThat(LectorResumen.conteosOPlanos(json.readTree("{\"por_estado\":{\"ACTIVO\":3}}"), List.of("por_estado")))
                .contains(Map.of("ACTIVO", 3L));
    }

    @Test
    void formatoDePorcentajes() {
        assertThat(Formato.porcentaje(138, 150, 1)).isEqualTo("92.0%");
        assertThat(Formato.porcentaje(42, 47, 2)).isEqualTo("89.36%");
        assertThat(Formato.porcentaje(5, 0, 1)).isEqualTo("0.0%");
        assertThat(Formato.redondear(2.345, 2)).hasToString("2.35");
    }
}
