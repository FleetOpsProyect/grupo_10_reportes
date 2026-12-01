## Qué cambia

<!-- Resumen en 2-4 líneas: qué hace este PR y por qué. -->

## Historia de usuario

- HU: <!-- HU-0X · título, o "infraestructura" si no aplica -->
- Criterios de aceptación cubiertos:
  - [ ] <!-- criterio 1 -->
  - [ ] <!-- criterio 2 -->

## Fuentes y contrato

- Endpoints / eventos que se usan: <!-- solo los que ya existen en FleetOps_Endpoints_y_Eventos.xlsx -->
- Campos del contrato de respuesta que llena: <!-- o "ninguno" -->
- ¿Pide algo nuevo a otro equipo? <!-- debe ser "No" -->

## Cómo se probó

- [ ] `./mvnw verify` en verde (pruebas JUnit + JaCoCo)
- [ ] Probado en local contra Neon `develop` <!-- qué se llamó y qué respondió -->
- [ ] Después del despliegue: verificado en `https://reportes-ms.isroot.in`

## Despliegue

- Variables o secretos nuevos en el environment `production`: <!-- o "ninguno" -->
- Migraciones Flyway: <!-- V<n>__... o "ninguna" -->
- Cambios manuales en AWS (Security Group, IAM, SQS): <!-- o "ninguno" -->

## Checklist

- [ ] Sin secretos, credenciales ni IPs en el código o en los logs
- [ ] README y `package-info.java` actualizados si cambió la estructura
- [ ] Un KPI cuya fuente falla queda en `null`, nunca en 0
