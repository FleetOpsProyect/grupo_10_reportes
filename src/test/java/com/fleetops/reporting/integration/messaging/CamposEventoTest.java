package com.fleetops.reporting.integration.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class CamposEventoTest {

    private final JsonNode data = JsonMapper.builder().build().readTree("""
            {"id":"a-1","vacio":" ","n":7,"d":12.5,"texto_num":"7","b":true,"f":"2026-11-26T10:00:00-05:00",
             "mala":"ayer","nulo":null,"obj":{}}""");

    @Test
    void leeTextos() {
        assertThat(CamposEvento.texto(data, "id")).isEqualTo("a-1");
        assertThat(CamposEvento.textoOpcional(data, "id")).isEqualTo("a-1");
        assertThat(CamposEvento.textoOpcional(data, "vacio")).isNull();
        assertThat(CamposEvento.textoOpcional(data, "nulo")).isNull();
        assertThat(CamposEvento.textoOpcional(data, "no_existe")).isNull();
        assertThatThrownBy(() -> CamposEvento.texto(data, "vacio")).isInstanceOf(MensajeInvalidoException.class);
        assertThatThrownBy(() -> CamposEvento.texto(data, "obj")).isInstanceOf(MensajeInvalidoException.class);
        assertThatThrownBy(() -> CamposEvento.texto(data, "no_existe")).isInstanceOf(MensajeInvalidoException.class);
    }

    @Test
    void unIdentificadorSoloAceptaCadenasNoVacias() {
        assertThat(CamposEvento.identificador(data, "id")).isEqualTo("a-1");
        assertThat(CamposEvento.identificador(data, "texto_num")).isEqualTo("7");
        for (String campo : new String[] {"n", "b", "vacio", "nulo", "obj", "no_existe"}) {
            assertThatThrownBy(() -> CamposEvento.identificador(data, campo))
                    .isInstanceOf(MensajeInvalidoException.class).hasMessageContaining(campo);
        }
    }

    @Test
    void leeNumerosYBooleanos() {
        assertThat(CamposEvento.entero(data, "n")).isEqualTo(7);
        assertThat(CamposEvento.decimal(data, "d")).isEqualByComparingTo(new BigDecimal("12.5"));
        assertThat(CamposEvento.decimalOpcional(data, "d")).isEqualByComparingTo(new BigDecimal("12.5"));
        assertThat(CamposEvento.decimalOpcional(data, "nulo")).isNull();
        assertThat(CamposEvento.booleano(data, "b")).isTrue();
        assertThatThrownBy(() -> CamposEvento.entero(data, "d")).isInstanceOf(MensajeInvalidoException.class);
        assertThatThrownBy(() -> CamposEvento.entero(data, "texto_num")).isInstanceOf(MensajeInvalidoException.class);
        assertThatThrownBy(() -> CamposEvento.decimal(data, "texto_num")).isInstanceOf(MensajeInvalidoException.class);
        assertThatThrownBy(() -> CamposEvento.booleano(data, "n")).isInstanceOf(MensajeInvalidoException.class);
    }

    @Test
    void leeFechasConZona() {
        assertThat(CamposEvento.fecha(data, "f")).isEqualTo(OffsetDateTime.parse("2026-11-26T10:00:00-05:00"));
        assertThat(CamposEvento.fechaOpcional(data, "f")).isNotNull();
        assertThat(CamposEvento.fechaOpcional(data, "nulo")).isNull();
        assertThatThrownBy(() -> CamposEvento.fecha(data, "mala")).isInstanceOf(MensajeInvalidoException.class);
    }
}
