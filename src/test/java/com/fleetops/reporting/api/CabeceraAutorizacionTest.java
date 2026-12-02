package com.fleetops.reporting.api;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class CabeceraAutorizacionTest {

    @Test
    void aceptaUnBearerJwtValidoYNormalizaElPrefijo() {
        var req = new MockHttpServletRequest();
        req.addHeader("Authorization", "  bearer eyJhbGciOiJSUzI1NiJ9.eyJzdWIiOiIxIn0.abc_123-XYZ/+=  ");

        assertThat(CabeceraAutorizacion.de(req))
                .isEqualTo("Bearer eyJhbGciOiJSUzI1NiJ9.eyJzdWIiOiIxIn0.abc_123-XYZ/+=");
    }

    @Test
    void descartaPeticionNulaAusenteVaciaOConFormatoInvalido() {
        assertThat(CabeceraAutorizacion.de(null)).isNull();
        assertThat(CabeceraAutorizacion.de(new MockHttpServletRequest())).isNull();

        for (String invalido : new String[]{
                "   ",
                "Basic dXNlcjpwYXNz",
                "Bearer ",
                "Bearer token con espacio",
                "Bearer abc\r\nX-Inyeccion: 1",
                "Bearer " + "a".repeat(8200)
        }) {
            var req = new MockHttpServletRequest();
            req.addHeader("Authorization", invalido);
            assertThat(CabeceraAutorizacion.de(req)).isNull();
        }
    }
}
