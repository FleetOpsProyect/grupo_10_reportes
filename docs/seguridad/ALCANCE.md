# Alcance de las pruebas de seguridad — Microservicio de Reportes (Grupo 10)

Este documento fija qué se prueba, con qué herramientas y bajo qué límites. Las pruebas cumplen la
política de pruebas de penetración de AWS: <https://aws.amazon.com/es/security/penetration-testing/>.

## 1. Objetivo

Detectar vulnerabilidades del microservicio de Reportes con dos enfoques:

- **OWASP ZAP**: análisis basado en reglas, en modo seguro (`-S`). Solo hace análisis pasivo y no lanza ataques activos.
- **Strix**: pruebas con agentes de IA, en modo `quick`, con límite de presupuesto y este alcance como instrucción.

Los hallazgos se reproducen, se corrigen y se vuelven a analizar (ver `INFORME.md`).

## 2. Recursos dentro del alcance

| Recurso | Detalle | Servicio AWS | ¿Permitido sin aprobación? |
|---|---|---|---|
| API pública | `https://reportes-ms.isroot.in` (puerto 443, Caddy → API en 4297 interno) | EC2 | Sí (EC2 está en la lista de servicios permitidos) |
| Contrato OpenAPI | `https://reportes-ms.isroot.in/docs/openapi.json` | EC2 | Sí |
| Código fuente | Este repositorio (rama `develop`) | — | Sí (análisis estático, sin tráfico a AWS) |

Endpoints de la API:

- `GET /reportes/disponibilidad`: reporte consolidado. Parámetros `desde` y `hasta`.
- `GET /docs` y `GET /docs/openapi.json`: documentación.
- `GET /livez` y `GET /readyz`: sondas de salud.

## 3. Fuera del alcance (no se prueba)

- **Microservicios de otros grupos** (vehículos, asignaciones, incidentes, mantenimiento, combustible, telemetría,
  notificaciones, documentación) y sus dominios: no son recursos de nuestro equipo.
  Cada llamada a `/reportes/disponibilidad` consulta a esos servicios. Por eso el número de peticiones a ese
  endpoint se limita (sección 5) y no se envían cargas maliciosas dirigidas a ellos.
- **Amazon SQS y SNS** (`reporting_queue`, `reporting_queue_dlq` y los tópicos de otros grupos): no están en la
  lista de servicios permitidos sin aprobación previa.
- **Amazon Cognito**: el pool de usuarios no es nuestro.
- **Base de datos Neon (PostgreSQL)**: es un proveedor externo. Solo se revisa el código que la consulta.
- **DNS** (dominio `isroot.in`): sin enumeración de zonas, sin secuestro de subdominios ni pharming.
- **Puertos de monitoreo** (Actuator 18001, node_exporter 19100, cAdvisor 18080): se registran como hallazgo de
  revisión manual y no se escanean.
- **API Gateway y Bedrock AgentCore**: no se usan como origen de pruebas.

## 4. Datos de prueba

- No se usan credenciales reales. La API de reportes no exige token para consultar. El token Bearer de Cognito
  solo se reenvía a las fuentes, y en estas pruebas **no se envía ningún token**.
- Rango de fechas de prueba: `desde=2026-11-01`, `hasta=2026-12-01`.
- Las claves de los LLM y de AWS viven en *secrets* de GitHub. Nunca van en el código, en las instrucciones ni en el informe.

## 5. Límites para evitar DoS (obligatorio)

- **Prohibido**: DoS o DDoS (aunque sea simulado), inundar de peticiones, fuerza bruta y escaneos de puertos.
- **ZAP** se ejecuta solo con `-S` (modo seguro): importa el OpenAPI, hace una petición por operación y analiza
  las respuestas de forma pasiva. No usa el escaneo activo.
- **Strix**: modo `--scan-mode quick`, `--max-budget` de pocos dólares, y como máximo **30 peticiones por minuto** a la
  API desplegada (la caché de 60 s del servicio evita que se repitan las consultas a otros grupos).
- Las ejecuciones son manuales (*workflow_dispatch*) y alguien del equipo las supervisa. Si `/readyz` deja de
  responder 200 o aparecen errores en los logs, se cancela la ejecución en Actions.

## 6. Dónde corren

En GitHub Actions (`.github/workflows/seguridad.yml`), en máquinas de GitHub (no en AWS). Los reportes se guardan
como *artifacts* de la ejecución. Strix trabaja sobre la copia del checkout del runner, así que nunca modifica el
repositorio (de todos modos, todo queda comiteado antes de cada ejecución).

## 7. Reporte a AWS

Si alguna vulnerabilidad viene de una herramienta o servicio de AWS, se reporta a AWS Security dentro de las
24 horas siguientes al final de la prueba.
