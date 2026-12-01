package com.fleetops.reporting.application.fuentes;

import java.time.OffsetDateTime;
import java.util.Map;
import java.util.Optional;

/**
 * Lo que se leyó de la base de lectura para un reporte: un resultado por proyección (por ejemplo "flota" o
 * "combustible") y el último evento aplicado. Lo arma {@code integration.persistence} y lo usan los cálculos de KPIs.
 *
 * @param ultimoEventoAplicado occurred_at del evento más reciente aplicado, o null si todavía no hay ninguno
 * @param resultados           resultado de cada proyección, por clave
 */
public record DatosBaseLectura(OffsetDateTime ultimoEventoAplicado, Map<String, Object> resultados) {

    public DatosBaseLectura {
        resultados = resultados == null ? Map.of() : Map.copyOf(resultados);
    }

    public <T> Optional<T> resultado(String clave, Class<T> tipo) {
        Object valor = resultados.get(clave);
        return tipo.isInstance(valor) ? Optional.of(tipo.cast(valor)) : Optional.empty();
    }
}
