package com.fleetops.reporting.application.kpi;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import tools.jackson.databind.JsonNode;

/**
 * Tolerant Reader de los bloques de resumen de las fuentes. Mientras los equipos confirman el JSON exacto
 * (HU-03, criterio 10) acepta las variantes razonables y ignora los campos desconocidos:
 * <ul>
 *   <li>el bloque puede llamarse {@code summary} o {@code resumen};</li>
 *   <li>un conteo por estado puede venir como objeto ({@code {"ACTIVO": 12}}) o como lista
 *       ({@code [{"estado": "ACTIVO", "total": 12}]});</li>
 *   <li>los nombres de estados se comparan sin distinguir mayúsculas.</li>
 * </ul>
 */
public final class LectorResumen {

    private static final List<String> BLOQUES = List.of("summary", "resumen");
    private static final List<String> METADATOS_RESUMEN = List.of(
            "total", "total_vehiculos", "total_elements", "total_records", "page", "size", "total_pages");
    private static final List<String> CLAVES_ITEM = List.of("estado", "status", "tipo", "type", "nombre", "name", "key");
    private static final List<String> VALORES_ITEM = List.of("total", "count", "cantidad", "conteo", "value", "valor");

    private LectorResumen() {
    }

    /** Bloque summary/resumen como objeto. */
    public static Optional<JsonNode> bloque(JsonNode cuerpo) {
        if (cuerpo == null) {
            return Optional.empty();
        }
        return BLOQUES.stream().map(cuerpo::get).filter(n -> n != null && n.isObject()).findFirst();
    }

    /**
     * Valor numérico del primer alias presente (con valor no nulo). Si ese alias trae otro tipo, se rechaza sin probar
     * los alias siguientes: un dato mal formado no se reemplaza en silencio por otro campo.
     */
    public static Optional<Double> numero(JsonNode nodo, List<String> nombres) {
        return primeroPresente(nodo, nombres).filter(JsonNode::isNumber).map(JsonNode::asDouble);
    }

    /**
     * Conteo (entero no negativo) del primer alias presente. Un número con decimales
     * como 1.9 o un negativo como -1 no es un conteo: se trata como dato mal formado y no se trunca ni se publica.
     */
    public static Optional<Long> entero(JsonNode nodo, List<String> nombres) {
        return primeroPresente(nodo, nombres).filter(LectorResumen::esConteo).map(JsonNode::asLong);
    }

    private static Optional<JsonNode> primeroPresente(JsonNode nodo, List<String> nombres) {
        if (nodo == null) {
            return Optional.empty();
        }
        return nombres.stream().map(nodo::get).filter(n -> n != null && !n.isNull()).findFirst();
    }

    /** true si el nodo contiene al menos uno de los alias con valor no nulo. */
    public static boolean tieneAlguno(JsonNode nodo, List<String> nombres) {
        return primeroPresente(nodo, nombres).isPresent();
    }

    private static boolean esConteo(JsonNode n) {
        return n != null && n.isNumber() && n.asDouble() >= 0 && (n.isIntegralNumber() || n.asDouble() % 1 == 0);
    }

    /** Conteos por clave (en mayúsculas) del primer campo encontrado entre los nombres dados. */
    public static Optional<Map<String, Long>> conteos(JsonNode nodo, List<String> nombres) {
        if (nodo == null) {
            return Optional.empty();
        }
        for (String nombre : nombres) {
            JsonNode campo = nodo.get(nombre);
            if (campo == null) {
                continue;
            }
            // Un conteo mal formado (por ejemplo {"ACTIVO": "138"}) no se convierte en 0: se descarta todo el campo,
            // así la fuente cuenta como caída y sus KPIs quedan en null en vez de mostrar cifras falsas.
            Map<String, Long> mapa = new HashMap<>();
            if (campo.isObject()) {
                for (Map.Entry<String, JsonNode> e : campo.properties()) {
                    if (!esConteo(e.getValue())) {
                        return Optional.empty();
                    }
                    mapa.merge(e.getKey().toUpperCase(Locale.ROOT), e.getValue().asLong(), Long::sum);
                }
                return Optional.of(mapa);
            }
            if (campo.isArray()) {
                for (JsonNode item : campo) {
                    Optional<String> clave = CLAVES_ITEM.stream().map(item::get)
                            .filter(n -> n != null && n.isString()).map(JsonNode::asString).findFirst();
                    Optional<Long> valor = entero(item, VALORES_ITEM);
                    if (clave.isEmpty() || valor.isEmpty()) {
                        return Optional.empty();
                    }
                    mapa.merge(clave.get().toUpperCase(Locale.ROOT), valor.get(), Long::sum);
                }
                return Optional.of(mapa);
            }
            return Optional.empty();
        }
        return Optional.empty();
    }

    /**
     * Lee conteos por estado bajo alguno de los alias dados o, si ninguno existe en el bloque, interpreta el propio
     * bloque como mapa plano {@code {"ESTADO": conteo}} (como devuelven Vehículos y Asignaciones en el Gateway).
     */
    public static Optional<Map<String, Long>> conteosOPlanos(JsonNode bloque, List<String> nombres) {
        if (bloque == null) {
            return Optional.empty();
        }
        Optional<Map<String, Long>> anidado = conteos(bloque, nombres);
        if (anidado.isPresent()) {
            return anidado;
        }
        if (nombres.stream().anyMatch(bloque::has) || !bloque.isObject() || bloque.isEmpty()) {
            return Optional.empty();
        }
        Map<String, Long> mapa = new HashMap<>();
        for (Map.Entry<String, JsonNode> e : bloque.properties()) {
            if (METADATOS_RESUMEN.contains(e.getKey().toLowerCase(Locale.ROOT)) || !esConteo(e.getValue())) {
                return Optional.empty();
            }
            mapa.merge(e.getKey().toUpperCase(Locale.ROOT), e.getValue().asLong(), Long::sum);
        }
        return Optional.of(mapa);
    }

    /** Suma los conteos de los estados que coinciden con alguno de los alias (0 si ninguno aparece). */
    public static long sumar(Map<String, Long> conteos, List<String> alias) {
        return alias.stream().map(a -> a.toUpperCase(Locale.ROOT)).distinct()
                .mapToLong(a -> conteos.getOrDefault(a, 0L)).sum();
    }
}
