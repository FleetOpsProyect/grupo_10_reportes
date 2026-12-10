package com.fleetops.reporting.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fleetops.reporting.Fixtures;
import com.fleetops.reporting.application.PeriodoConsulta;
import com.fleetops.reporting.application.ReporteDisponibilidad;
import com.fleetops.reporting.application.ServicioReporte;
import java.time.Clock;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(ReporteController.class)
@Import({FiltroCorrelacion.class, FiltroJwtCognito.class, ManejadorErrores.class, FiltroJwtCognitoTest.Reloj.class})
class FiltroJwtCognitoTest {

    @TestConfiguration
    static class Reloj {
        @Bean
        Clock reloj() {
            return Fixtures.RELOJ;
        }
    }

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private ServicioReporte servicio;

    @MockitoBean
    private VerificadorJwtCognito verificador;

    @Test
    void sinTokenResponde401ConElJsonComun() throws Exception {
        when(verificador.activo()).thenReturn(true);
        doThrow(new VerificadorJwtCognito.TokenInvalidoException("Falta el token Bearer de Cognito"))
                .when(verificador).verificar(any());

        mvc.perform(get("/reportes/disponibilidad").header("X-Correlation-Id", "c-401"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.codigo").value("NO_AUTENTICADO"))
                .andExpect(jsonPath("$.correlation_id").value("c-401"))
                .andExpect(jsonPath("$.ruta").value("/reportes/disponibilidad"));
    }

    @Test
    void conRolNoPermitidoResponde403ConElJsonComun() throws Exception {
        when(verificador.activo()).thenReturn(true);
        doThrow(new VerificadorJwtCognito.AccesoDenegadoException("Rol sin permiso"))
                .when(verificador).verificar("Bearer driver-jwt");

        mvc.perform(get("/reportes/disponibilidad").header("Authorization", "Bearer driver-jwt"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.codigo").value("ACCESO_DENEGADO"));
    }

    @Test
    void conTokenValidoDejaPasarAlControlador() throws Exception {
        when(verificador.activo()).thenReturn(true);
        doNothing().when(verificador).verificar("Bearer admin-jwt");
        when(servicio.generar(any(), any(), any(), any(), any()))
                .thenReturn(new ReporteDisponibilidad(PeriodoConsulta.sinRango(), "2026-12-04T10:00:00-05:00"));

        mvc.perform(get("/reportes/disponibilidad").header("Authorization", "Bearer admin-jwt"))
                .andExpect(status().isOk());
    }
}
