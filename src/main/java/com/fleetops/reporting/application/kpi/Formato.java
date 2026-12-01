package com.fleetops.reporting.application.kpi;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Formatos del contrato: porcentajes como texto ("92.0%") y decimales redondeados (mitad hacia arriba). */
public final class Formato {

    private Formato() {
    }

    /** numerador / denominador × 100 con los decimales dados y sufijo "%". Denominador 0 → "0.0%"-style cero. */
    public static String porcentaje(double numerador, double denominador, int decimales) {
        BigDecimal valor = denominador == 0 ? BigDecimal.ZERO
                : BigDecimal.valueOf(numerador).multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(denominador), decimales + 4, RoundingMode.HALF_UP);
        return valor.setScale(decimales, RoundingMode.HALF_UP).toPlainString() + "%";
    }

    public static BigDecimal redondear(double valor, int decimales) {
        return BigDecimal.valueOf(valor).setScale(decimales, RoundingMode.HALF_UP);
    }
}
