/**
 * Acceso a la base de lectura propia (Neon PostgreSQL, CQRS), que guarda lo que pasó en cada período.
 * <p>
 * Va aquí lo común: la tabla eventos_procesados (idempotencia), el contrato {@link
 * com.fleetops.reporting.integration.persistence.LectorProyeccion} y el adaptador que lee todas las proyecciones
 * en una sola instantánea. El lector de cada proyección está en el paquete de su microservicio, en
 * {@code integration.microservicios}. Las tablas se crean con migraciones Flyway en src/main/resources/db/migration.
 * El estado actual (flota hoy, órdenes abiertas, rutas en curso, alertas pendientes, documentos) se consulta por
 * HTTP y no se guarda.
 */
package com.fleetops.reporting.integration.persistence;
