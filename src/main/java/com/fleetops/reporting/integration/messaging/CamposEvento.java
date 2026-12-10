package com.fleetops.reporting.integration.messaging;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import tools.jackson.databind.JsonNode;

/**
 * Lectura del objeto data de un evento. Un campo obligatorio que falta o tiene otro tipo convierte el mensaje en
 * inválido (va a la DLQ sin reintentos); los campos desconocidos se ignoran (Tolerant Reader).
 */
public final class CamposEvento {

    private CamposEvento() {
    }

    /** El primero de los nombres que viene en data (para eventos que todavía no fijan español o inglés). */
    public static String campo(JsonNode data, String... nombres) {
        for (String nombre : nombres) {
            if (data.has(nombre)) {
                return nombre;
            }
        }
        return nombres[0];
    }

    public static String texto(JsonNode data, String campo) {
        JsonNode n = data.get(campo);
        if (n == null || n.isNull() || !n.isValueNode() || n.asString().isBlank()) {
            throw new MensajeInvalidoException("falta el campo " + campo);
        }
        return n.asString();
    }

    /** Identificador: debe venir como cadena no vacía (un número o un booleano harían colisionar órdenes distintas). */
    public static String identificador(JsonNode data, String campo) {
        JsonNode n = data.get(campo);
        if (n == null || !n.isString() || n.asString().isBlank()) {
            throw new MensajeInvalidoException("el campo " + campo + " debe ser una cadena no vacía");
        }
        return n.asString();
    }

    public static String textoOpcional(JsonNode data, String campo) {
        JsonNode n = data.get(campo);
        return n == null || n.isNull() || n.asString().isBlank() ? null : n.asString();
    }

    public static long entero(JsonNode data, String campo) {
        JsonNode n = data.get(campo);
        if (n == null || !n.isIntegralNumber()) {
            throw new MensajeInvalidoException("el campo " + campo + " debe ser un entero");
        }
        return n.asLong();
    }

    public static boolean booleano(JsonNode data, String campo) {
        JsonNode n = data.get(campo);
        if (n == null || !n.isBoolean()) {
            throw new MensajeInvalidoException("el campo " + campo + " debe ser true o false");
        }
        return n.asBoolean();
    }

    public static BigDecimal decimal(JsonNode data, String campo) {
        JsonNode n = data.get(campo);
        if (n == null || !n.isNumber()) {
            throw new MensajeInvalidoException("el campo " + campo + " debe ser numérico");
        }
        return n.decimalValue();
    }

    /** null si no viene o viene null; si viene con otro tipo (por ejemplo "30.5" como texto), el mensaje es inválido. */
    public static BigDecimal decimalOpcional(JsonNode data, String campo) {
        JsonNode n = data.get(campo);
        if (n == null || n.isNull()) {
            return null;
        }
        if (!n.isNumber()) {
            throw new MensajeInvalidoException("el campo " + campo + " debe ser numérico o null");
        }
        return n.decimalValue();
    }

    public static OffsetDateTime fecha(JsonNode data, String campo) {
        String valor = texto(data, campo);
        try {
            return OffsetDateTime.parse(valor);
        } catch (DateTimeParseException e) {
            throw new MensajeInvalidoException("el campo " + campo + " no es una fecha ISO 8601 con zona", e);
        }
    }

    public static OffsetDateTime fechaOpcional(JsonNode data, String campo) {
        return textoOpcional(data, campo) == null ? null : fecha(data, campo);
    }

    /** Fecha sin zona (AAAA-MM-DD), como expiration_date de Documentación. */
    public static LocalDate fechaLocal(JsonNode data, String campo) {
        String valor = texto(data, campo);
        try {
            return LocalDate.parse(valor);
        } catch (DateTimeParseException e) {
            throw new MensajeInvalidoException("el campo " + campo + " no es una fecha AAAA-MM-DD", e);
        }
    }

    /** null si no viene o viene null; si viene con otro tipo, el mensaje es inválido. */
    public static LocalDate fechaLocalOpcional(JsonNode data, String campo) {
        return textoOpcional(data, campo) == null ? null : fechaLocal(data, campo);
    }
}
