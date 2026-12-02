package com.fleetops.reporting.api;

import jakarta.servlet.http.HttpServletRequest;
import java.util.regex.Pattern;

/**
 * Lee y sanea la cabecera Authorization entrante (Bearer JWT de Cognito) para propagarla a los microservicios
 * fuente que validan el token directamente (por ejemplo Telemetría, G6).
 * <p>
 * Solo se reenvía si cumple el formato {@code Bearer <token>} con caracteres seguros de JWT/Base64URL, evitando
 * inyección de cabeceras. Nunca se registra en logs.
 */
public final class CabeceraAutorizacion {

    public static final String CABECERA = "Authorization";
    private static final int LONGITUD_MAXIMA = 8192;
    private static final Pattern BEARER_VALIDO = Pattern.compile("(?i)^Bearer [A-Za-z0-9._~+/-]+=*$");

    private CabeceraAutorizacion() {
    }

    /** Valor {@code Bearer ...} listo para reenviar, o {@code null} si no vino o no tiene formato válido. */
    public static String de(HttpServletRequest peticion) {
        if (peticion == null) {
            return null;
        }
        String recibido = peticion.getHeader(CABECERA);
        if (recibido == null) {
            return null;
        }
        String limpio = recibido.trim();
        if (limpio.isEmpty() || limpio.length() > LONGITUD_MAXIMA || !BEARER_VALIDO.matcher(limpio).matches()) {
            return null;
        }
        return "Bearer " + limpio.substring(7);
    }
}
