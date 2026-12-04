package com.fleetops.reporting.api;

import com.fleetops.reporting.config.ReportingProperties;
import java.io.IOException;
import java.math.BigInteger;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.RSAPublicKeySpec;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Valida la firma RS256, expiración, emisor ({@code iss}), uso ({@code token_use=id}) y roles
 * ({@code cognito:groups}) de un IdToken JWT de AWS Cognito usando las claves públicas JWKS del emisor.
 */
@Component
public class VerificadorJwtCognito {

    private static final Base64.Decoder B64_URL = Base64.getUrlDecoder();

    private final HttpClient http;
    private final JsonMapper json;
    private final Clock reloj;
    private final String issuerUri;
    private final Set<String> rolesPermitidos;
    private volatile Map<String, PublicKey> claves = Map.of();

    @Autowired
    public VerificadorJwtCognito(HttpClient httpClientFuentes, JsonMapper json, Clock reloj,
                                 ReportingProperties props) {
        this(httpClientFuentes, json, reloj, props.seguridad().issuerUri(), props.seguridad().rolesPermitidos());
    }

    VerificadorJwtCognito(HttpClient http, JsonMapper json, Clock reloj, String issuerUri,
                          List<String> rolesPermitidos) {
        this.http = http;
        this.json = json;
        this.reloj = reloj;
        this.issuerUri = issuerUri == null ? "" : normalizarIssuer(issuerUri);
        this.rolesPermitidos = Set.copyOf(rolesPermitidos);
    }

    public boolean activo() {
        return !issuerUri.isBlank();
    }

    /** Verifica el valor de la cabecera Authorization y valida que pertenezca a un rol permitido. */
    public void verificar(String authorization) {
        if (authorization == null || !authorization.startsWith("Bearer ")) {
            throw new TokenInvalidoException("Falta el token Bearer de Cognito");
        }
        String token = authorization.substring(7);
        String[] partes = token.split("\\.");
        if (partes.length != 3 || partes[0].isEmpty() || partes[1].isEmpty() || partes[2].isEmpty()) {
            throw new TokenInvalidoException("Token JWT mal formado");
        }

        JsonNode header = leerJsonBase64(partes[0], "header");
        if (!"RS256".equals(texto(header, "alg"))) {
            throw new TokenInvalidoException("Algoritmo JWT no soportado");
        }
        String kid = texto(header, "kid");
        if (kid == null || kid.isBlank()) {
            throw new TokenInvalidoException("Token JWT sin identificador de clave (kid)");
        }

        byte[] firma = decodificarBase64(partes[2], "firma");
        byte[] contenidoFirmado = (partes[0] + "." + partes[1]).getBytes(StandardCharsets.US_ASCII);
        PublicKey clave = obtenerClave(kid);
        if (!verificarFirmaRsa(contenidoFirmado, firma, clave)) {
            throw new TokenInvalidoException("Firma del token JWT inválida");
        }

        JsonNode claims = leerJsonBase64(partes[1], "payload");
        validarClaims(claims);
    }

    private void validarClaims(JsonNode claims) {
        String iss = texto(claims, "iss");
        if (!issuerUri.equals(iss)) {
            throw new TokenInvalidoException("Emisor del token JWT no autorizado");
        }
        String tokenUse = texto(claims, "token_use");
        if (!"id".equals(tokenUse)) {
            throw new TokenInvalidoException("Se requiere un IdToken de Cognito");
        }
        JsonNode exp = claims.get("exp");
        if (exp == null || !exp.isIntegralNumber()) {
            throw new TokenInvalidoException("Token JWT sin fecha de expiración");
        }
        Instant expiracion = Instant.ofEpochSecond(exp.asLong());
        if (!expiracion.isAfter(reloj.instant())) {
            throw new TokenInvalidoException("Token JWT expirado");
        }
        Set<String> grupos = extraerGrupos(claims.get("cognito:groups"));
        if (grupos.stream().noneMatch(rolesPermitidos::contains)) {
            throw new AccesoDenegadoException("El rol del usuario no tiene permiso para consultar reportes");
        }
    }

    private synchronized PublicKey obtenerClave(String kid) {
        PublicKey clave = claves.get(kid);
        if (clave != null) {
            return clave;
        }
        claves = cargarJwks();
        clave = claves.get(kid);
        if (clave == null) {
            throw new TokenInvalidoException("Clave de firma (kid) desconocida");
        }
        return clave;
    }

    private Map<String, PublicKey> cargarJwks() {
        URI uri = URI.create(issuerUri + "/.well-known/jwks.json");
        try {
            HttpResponse<String> resp = http.send(
                    HttpRequest.newBuilder(uri).GET().header("Accept", "application/json").build(),
                    HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() < 200 || resp.statusCode() > 299) {
                throw new TokenInvalidoException("No se pudo obtener las claves públicas de Cognito");
            }
            JsonNode root = json.readTree(resp.body());
            JsonNode keys = root == null ? null : root.get("keys");
            if (keys == null || !keys.isArray()) {
                throw new TokenInvalidoException("Respuesta JWKS de Cognito inválida");
            }
            Map<String, PublicKey> mapa = new HashMap<>();
            KeyFactory kf = KeyFactory.getInstance("RSA");
            for (JsonNode k : keys) {
                String kty = texto(k, "kty");
                String kid = texto(k, "kid");
                String n = texto(k, "n");
                String e = texto(k, "e");
                if ("RSA".equals(kty) && kid != null && n != null && e != null) {
                    RSAPublicKeySpec spec = new RSAPublicKeySpec(
                            new BigInteger(1, decodificarBase64(n, "módulo JWKS")),
                            new BigInteger(1, decodificarBase64(e, "exponente JWKS")));
                    mapa.put(kid, kf.generatePublic(spec));
                }
            }
            return Map.copyOf(mapa);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new TokenInvalidoException("Verificación de token interrumpida");
        } catch (IOException | GeneralSecurityException | JacksonException e) {
            throw new TokenInvalidoException("No se pudo validar las claves públicas de Cognito");
        }
    }

    private static boolean verificarFirmaRsa(byte[] datos, byte[] firma, PublicKey clave) {
        try {
            Signature sig = Signature.getInstance("SHA256withRSA");
            sig.initVerify(clave);
            sig.update(datos);
            return sig.verify(firma);
        } catch (GeneralSecurityException e) {
            return false;
        }
    }

    private JsonNode leerJsonBase64(String segmento, String parte) {
        byte[] bytes = decodificarBase64(segmento, parte);
        try {
            JsonNode nodo = json.readTree(bytes);
            if (nodo == null || !nodo.isObject()) {
                throw new TokenInvalidoException("Segmento " + parte + " del JWT inválido");
            }
            return nodo;
        } catch (JacksonException e) {
            throw new TokenInvalidoException("Segmento " + parte + " del JWT no es JSON válido");
        }
    }

    private static byte[] decodificarBase64(String valor, String parte) {
        try {
            return B64_URL.decode(valor);
        } catch (IllegalArgumentException e) {
            throw new TokenInvalidoException("Segmento " + parte + " del JWT no es Base64URL válido");
        }
    }

    private static Set<String> extraerGrupos(JsonNode nodo) {
        Set<String> grupos = new HashSet<>();
        if (nodo == null || nodo.isNull()) {
            return grupos;
        }
        if (nodo.isArray()) {
            for (JsonNode item : nodo) {
                if (item != null && item.isString()) {
                    grupos.add(item.asString());
                }
            }
        } else if (nodo.isString()) {
            grupos.add(nodo.asString());
        }
        return grupos;
    }

    private static String texto(JsonNode nodo, String campo) {
        JsonNode v = nodo == null ? null : nodo.get(campo);
        return v != null && v.isString() ? v.asString() : null;
    }

    private static String normalizarIssuer(String uri) {
        String limpio = uri.trim();
        return limpio.endsWith("/") ? limpio.substring(0, limpio.length() - 1) : limpio;
    }

    static final class TokenInvalidoException extends RuntimeException {
        TokenInvalidoException(String mensaje) {
            super(mensaje);
        }
    }

    static final class AccesoDenegadoException extends RuntimeException {
        AccesoDenegadoException(String mensaje) {
            super(mensaje);
        }
    }
}
