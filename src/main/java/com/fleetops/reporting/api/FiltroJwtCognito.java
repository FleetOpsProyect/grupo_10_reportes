package com.fleetops.reporting.api;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.json.JsonMapper;

/**
 * Protege los endpoints de reportes ({@code /reportes/**}) exigiendo un IdToken JWT válido de Cognito cuando
 * {@code COGNITO_ISSUER_URI} está configurado. Las sondas ({@code /livez}, {@code /readyz}) y Swagger ({@code /docs})
 * permanecen públicos.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
public class FiltroJwtCognito extends OncePerRequestFilter {

    private final VerificadorJwtCognito verificador;
    private final JsonMapper json;
    private final Clock reloj;

    public FiltroJwtCognito(VerificadorJwtCognito verificador, JsonMapper json, Clock reloj) {
        this.verificador = verificador;
        this.json = json;
        this.reloj = reloj;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest peticion) {
        if (!verificador.activo()) {
            return true;
        }
        String ruta = peticion.getRequestURI();
        return ruta == null || !ruta.startsWith("/reportes");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest peticion, HttpServletResponse respuesta, FilterChain cadena)
            throws ServletException, IOException {
        try {
            verificador.verificar(CabeceraAutorizacion.de(peticion));
            cadena.doFilter(peticion, respuesta);
        } catch (VerificadorJwtCognito.TokenInvalidoException e) {
            responderError(peticion, respuesta, HttpStatus.UNAUTHORIZED, "NO_AUTENTICADO", e.getMessage());
        } catch (VerificadorJwtCognito.AccesoDenegadoException e) {
            responderError(peticion, respuesta, HttpStatus.FORBIDDEN, "ACCESO_DENEGADO", e.getMessage());
        }
    }

    private void responderError(HttpServletRequest peticion, HttpServletResponse respuesta, HttpStatus estado,
                                String codigo, String mensaje) throws IOException {
        String ahora = OffsetDateTime.now(reloj).truncatedTo(ChronoUnit.SECONDS)
                .format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
        ErrorRespuesta cuerpo = new ErrorRespuesta(codigo, mensaje, ahora, peticion.getRequestURI(),
                FiltroCorrelacion.de(peticion));
        respuesta.setStatus(estado.value());
        respuesta.setContentType(MediaType.APPLICATION_JSON_VALUE);
        respuesta.setCharacterEncoding("UTF-8");
        respuesta.getWriter().write(json.writeValueAsString(cuerpo));
    }
}
