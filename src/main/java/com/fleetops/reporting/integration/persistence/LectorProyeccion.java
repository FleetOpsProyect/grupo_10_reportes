package com.fleetops.reporting.integration.persistence;

import com.fleetops.reporting.application.VentanaTiempo;

/**
 * Lee una proyección de la base de lectura para una ventana de tiempo. Cada HU de indicadores agrega uno como
 * bean de Spring; {@link AdaptadorBaseLectura} los ejecuta todos dentro de la misma consulta a la base, así la
 * base cuenta como una sola fuente con su propio Circuit Breaker.
 */
public interface LectorProyeccion {

    /** Clave con la que el resultado queda en {@code DatosBaseLectura}, por ejemplo "flota". */
    String clave();

    /** Resultado ya agregado para la ventana (un record de {@code application.kpi}). */
    Object leer(VentanaTiempo ventana);
}
