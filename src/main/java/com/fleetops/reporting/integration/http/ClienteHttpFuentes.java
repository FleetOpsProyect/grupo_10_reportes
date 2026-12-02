package com.fleetops.reporting.integration.http;

import com.fleetops.reporting.application.fuentes.FuenteFallidaException;
import com.fleetops.reporting.config.ReportingProperties;
import java.io.IOException;
import java.net.ConnectException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Cliente HTTP de las fuentes (Adapter). Hace un GET, propaga X-Correlation-Id y Authorization (si llegó un Bearer
 * válido), valida que la respuesta traiga los campos que necesitamos e ignora los demás. Cualquier problema se
 * convierte en {@link FuenteFallidaException}; el timeout llega como {@link HttpTimeoutException}.
 */
@Component
public class ClienteHttpFuentes {

    public static final String CABECERA_CORRELACION = "X-Correlation-Id";
    public static final String CABECERA_AUTORIZACION = "Authorization";
    /** Tope de filas que se recorren por paginación cuando una fuente no expone bloque summary. */
    static final int MAX_ELEMENTOS_PAGINADOS = 1_000;
    private static final Logger log = LoggerFactory.getLogger(ClienteHttpFuentes.class);

    private final HttpClient http;
    private final JsonMapper json;
    private final Map<String, String> urls;
    private final Duration timeout;

    public ClienteHttpFuentes(HttpClient httpClientFuentes, JsonMapper json, ReportingProperties props) {
        this.http = httpClientFuentes;
        this.json = json;
        this.urls = props.fuentes();
        this.timeout = props.timeout();
    }

    public JsonNode consultar(ConsultaHttp consulta, String correlationId) throws HttpTimeoutException {
        return consultar(consulta, correlationId, null);
    }

    public JsonNode consultar(ConsultaHttp consulta, String correlationId, String authorization)
            throws HttpTimeoutException {
        String fuente = consulta.fuente().codigo();
        long inicio = System.nanoTime();
        String resultado = "error";
        try {
            JsonNode primera = pedirJson(consulta, correlationId, authorization);
            validar(consulta, primera);
            JsonNode cuerpo = consulta.paginado()
                    ? completarPaginas(consulta, primera, correlationId, authorization)
                    : primera;
            resultado = "ok";
            return cuerpo;
        } catch (HttpTimeoutException e) {
            resultado = "timeout";
            throw e;
        } finally {
            log.atInfo()
                    .addKeyValue("correlation_id", correlationId)
                    .addKeyValue("fuente", fuente)
                    .addKeyValue("consulta", consulta.id())
                    .addKeyValue("latencia_ms", (System.nanoTime() - inicio) / 1_000_000)
                    .addKeyValue("resultado", resultado)
                    .log("Consulta a la fuente {} ({}): {}", fuente, consulta.id(), resultado);
        }
    }

    private JsonNode pedirJson(ConsultaHttp consulta, String correlationId, String authorization)
            throws HttpTimeoutException {
        URI uri = construirUri(consulta);
        HttpRequest.Builder peticion = HttpRequest.newBuilder(uri)
                .GET()
                .timeout(timeout)
                .header("Accept", "application/json");
        if (correlationId != null) {
            peticion.header(CABECERA_CORRELACION, correlationId);
        }
        if (authorization != null && !authorization.isBlank()) {
            peticion.header(CABECERA_AUTORIZACION, authorization);
        }
        try {
            HttpResponse<String> respuesta = http.send(peticion.build(), HttpResponse.BodyHandlers.ofString());
            if (respuesta.statusCode() < 200 || respuesta.statusCode() > 299) {
                throw new FuenteFallidaException("respondió HTTP " + respuesta.statusCode());
            }
            return leer(respuesta.body());
        } catch (HttpTimeoutException e) {
            throw e;
        } catch (ConnectException e) {
            throw new FuenteFallidaException("conexión rechazada", e);
        } catch (IOException e) {
            throw new FuenteFallidaException("error de red: " + e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new FuenteFallidaException("llamada interrumpida", e);
        }
    }

    /**
     * Si el endpoint respondió listado paginado {contenido, total} sin summary y faltan páginas dentro del tope
     * razonable, acumula el resto de páginas para no subestimar totales. Si supera el tope, devuelve la primera
     * página tal cual para que el calculador detecte que está incompleta y deje el KPI en null.
     */
    private JsonNode completarPaginas(ConsultaHttp consulta, JsonNode primera, String correlationId,
                                      String authorization) throws HttpTimeoutException {
        if (traeCampoRequerido(consulta, primera)) {
            return primera;
        }
        JsonNode contenidoInicial = primera.get("contenido");
        long total = primera.get("total").asLong();
        if (contenidoInicial.size() >= total || total > MAX_ELEMENTOS_PAGINADOS || contenidoInicial.isEmpty()) {
            return primera;
        }
        ArrayNode acumulado = json.createArrayNode();
        java.util.Set<String> idsVistos = new java.util.HashSet<>();
        agregarSinDuplicados((ArrayNode) contenidoInicial, idsVistos, acumulado);
        int pagina = 1;
        while (acumulado.size() < total) {
            Map<String, String> params = new LinkedHashMap<>(consulta.parametros());
            params.put("page", Integer.toString(pagina));
            ConsultaHttp siguiente = new ConsultaHttp(consulta.fuente(), consulta.id(), consulta.ruta(), params,
                    consulta.camposRequeridos(), consulta.numerico(), true);
            JsonNode respuesta = pedirJson(siguiente, correlationId, authorization);
            if (!esListadoPaginado(respuesta) || respuesta.get("total").asLong() != total) {
                throw new FuenteFallidaException("la página " + pagina + " es inconsistente con el listado inicial");
            }
            ArrayNode items = (ArrayNode) respuesta.get("contenido");
            if (items.isEmpty()) {
                break;
            }
            agregarSinDuplicados(items, idsVistos, acumulado);
            pagina++;
        }
        ObjectNode combinado = json.createObjectNode();
        combinado.set("contenido", acumulado);
        combinado.put("total", total);
        return combinado;
    }

    private static void agregarSinDuplicados(ArrayNode items, java.util.Set<String> idsVistos, ArrayNode destino) {
        for (JsonNode item : items) {
            if (item != null && item.isObject()) {
                JsonNode id = item.has("id") ? item.get("id")
                        : (item.has("ruta_id") ? item.get("ruta_id") : item.get("route_id"));
                if (id != null && id.isString() && !idsVistos.add(id.asString())) {
                    throw new FuenteFallidaException("elemento duplicado entre páginas del listado");
                }
            }
            destino.add(item);
        }
    }

    private URI construirUri(ConsultaHttp consulta) {
        String base = urls.get(consulta.fuente().codigo());
        if (base == null || base.isBlank()) {
            throw new FuenteFallidaException("no tiene URL configurada (FUENTE_*_URL)");
        }
        String query = consulta.parametros().entrySet().stream()
                .map(e -> codificar(e.getKey()) + "=" + codificar(e.getValue()))
                .collect(Collectors.joining("&"));
        String sinBarra = base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
        return URI.create(sinBarra + consulta.ruta() + (query.isEmpty() ? "" : "?" + query));
    }

    private JsonNode leer(String cuerpo) {
        try {
            JsonNode nodo = json.readTree(cuerpo);
            if (nodo == null || !nodo.isObject()) {
                throw new FuenteFallidaException("la respuesta no es un objeto JSON");
            }
            return nodo;
        } catch (JacksonException e) {
            throw new FuenteFallidaException("la respuesta no es JSON válido", e);
        }
    }

    /** Al menos uno de los campos requeridos debe venir y con el tipo esperado (HU-02, criterio 4). */
    private static void validar(ConsultaHttp consulta, JsonNode cuerpo) {
        if (traeCampoRequerido(consulta, cuerpo)) {
            return;
        }
        if (consulta.paginado() && esListadoPaginado(cuerpo)) {
            return;
        }
        throw new FuenteFallidaException("la respuesta no trae " + String.join(" ni ", consulta.camposRequeridos())
                + (consulta.numerico() ? " numérico" : " como objeto"));
    }

    private static boolean traeCampoRequerido(ConsultaHttp consulta, JsonNode cuerpo) {
        return consulta.camposRequeridos().stream()
                .map(cuerpo::get)
                .anyMatch(campo -> campo != null && (consulta.numerico() ? campo.isNumber() : campo.isObject()));
    }

    private static boolean esListadoPaginado(JsonNode cuerpo) {
        JsonNode contenido = cuerpo.get("contenido");
        JsonNode total = cuerpo.get("total");
        return contenido != null && contenido.isArray()
                && total != null && total.isIntegralNumber() && total.asLong() >= 0;
    }

    private static String codificar(String valor) {
        return URLEncoder.encode(valor, StandardCharsets.UTF_8);
    }
}
