package com.fleetops.reporting.application.kpi.documentos;

import com.fleetops.reporting.application.Fuente;
import com.fleetops.reporting.application.PeriodoConsulta;
import com.fleetops.reporting.application.ReporteDisponibilidad;
import com.fleetops.reporting.application.fuentes.Consultas;
import com.fleetops.reporting.application.fuentes.DatosBaseLectura;
import com.fleetops.reporting.application.fuentes.ResultadosFuentes;
import com.fleetops.reporting.application.kpi.CalculadorKpi;
import java.util.Optional;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * HU-09 · Documentos por vencer (30 días) y vencidos, de vehículos y conductores, desde proyeccion_documentos
 * (los cuatro eventos de fleetops_document_events). El conteo es estado actual en hora de Colombia, no un
 * acumulado del período; PROPERTY_CARD y los documentos reemplazados nunca cuentan.
 * <p>
 * Si la base de lectura no responde, ambos campos quedan en null y "base_lectura" aparece en
 * fuentes_no_disponibles (HU-09, criterio 5); nunca se inventa un 0.
 */
@Component
@Order(70)
public class CalculadorDocumentos implements CalculadorKpi {

    /** Clave de la proyección de documentos en DatosBaseLectura (LectorDocumentos). */
    public static final String PROYECCION = "documentos";

    @Override
    public void calcular(ResultadosFuentes resultados, PeriodoConsulta periodo, ReporteDisponibilidad reporte) {
        Optional<DocumentosEstado> estado = resultados.dato(Fuente.BASE_LECTURA, Consultas.LECTURA,
                DatosBaseLectura.class).flatMap(d -> d.resultado(PROYECCION, DocumentosEstado.class));
        if (estado.isEmpty()) {
            return;
        }
        reporte.poner("documentos_por_vencer_30d", estado.get().porVencer());
        reporte.poner("documentos_vencidos", estado.get().vencidos());
    }
}
