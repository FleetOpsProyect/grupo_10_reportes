package com.fleetops.reporting.config;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Nombres de campos y de estados de los bloques de resumen de cada fuente (reporting.resumen.fuentes.*).
 * Viven en configuración hasta que cada equipo confirme su JSON exacto (HU-03, criterio 10): si un equipo usa
 * otro nombre, se cambia la variable sin tocar código.
 */
@ConfigurationProperties("reporting.resumen")
public class AliasResumen {

    private Map<String, Map<String, List<String>>> fuentes = new HashMap<>();

    public Map<String, Map<String, List<String>>> getFuentes() {
        return fuentes;
    }

    public void setFuentes(Map<String, Map<String, List<String>>> fuentes) {
        this.fuentes = fuentes;
    }

    /** Alias de un campo o estado de una fuente; lista vacía si no está configurado. */
    public List<String> de(String fuente, String clave) {
        return fuentes.getOrDefault(fuente, Map.of()).getOrDefault(clave, List.of());
    }

    public static AliasResumen con(Map<String, Map<String, List<String>>> fuentes) {
        AliasResumen alias = new AliasResumen();
        alias.setFuentes(fuentes);
        return alias;
    }
}
