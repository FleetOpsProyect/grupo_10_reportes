# Demo del MS Reportes Operativos (Grupo 10)

Demo local completa: la API real + Postgres (base de lectura) + LocalStack (SNS/SQS)
+ **un mock por cada microservicio fuente**. No depende de que los demás equipos tengan
algo desplegado.

## Levantar (2 comandos)

```bash
# 1. Stack completo: API + Postgres + LocalStack + 7 mocks + tablero (front)
export COMPOSE_FILE=docker-compose.yml:docker-compose.local.yml:demo/docker-compose.demo.yml
docker compose up --build -d

# 2. Eventos de ejemplo (HU-03 a HU-09) en las colas
./demo/sembrar-eventos.sh
```

La API tarda ~30-60 s en estar lista (compila la imagen la primera vez). Comprobar con:

```bash
./demo/verificar.sh
```

`verificar.sh` comprueba contenedores, `/readyz`, el **tablero** (front), que el reporte
salga **sin fuentes caídas** y que las colas queden vacías. Si falla algo, mira
`docker compose logs reporting-api`.

**Tablero visual (front):** `http://localhost:4298` — página con todos los KPIs del
contrato en tarjetas, el indicador de `fuentes_no_disponibles` y el selector de rango;
consume el mismo `GET /reportes/disponibilidad` vía proxy de nginx (sin tocar el código
del microservicio).

## La demo en vivo (~3 min)

```bash
./demo/demo.sh
```

Guion paso a paso (también sirve para practicar):

| Paso | Qué se muestra | Qué decir |
|---|---|---|
| 1 | `GET /readyz` y `/docs` | Salud y contrato OpenAPI publicado |
| 2 | `GET /reportes/disponibilidad?rango=MES_ACTUAL` | Reporte completo: estado actual por HTTP, período por eventos, `fuentes_no_disponibles: []` |
| 3 | `./demo/evento-vivo.sh combustible` y reconsultar | **Modelo híbrido en vivo**: el tanqueo recién publicado (SNS→SQS→proyección) aparece en `costo_total_combustible` |
| 4 | `docker stop g10-mock-telemetria` y reconsultar | **Resiliencia**: una fuente cae, sus KPIs van a `null` (nunca a 0) y aparece en `fuentes_no_disponibles`; el resto sigue completo |
| 5 | `?rango=TRIMESTRE` | Contrato de errores: 400 `RANGO_INVALIDO` con el JSON común |

Paso 3 alternativo: `./demo/evento-vivo.sh vehiculo` (VH-002 bloqueado → cambia
`porcentaje_tiempo_disponible_periodo` y el top de fuera de servicio) o
`./demo/evento-vivo.sh incidente` (sube `incidentes_graves`).

### Detalles para el expositor

- **Caché desactivada** en la demo (`REPORTES_CACHE_TTL_S=0`): cada consulta recalcula,
  por eso el cambio se ve al instante. En producción el caché dura 60 s.
- El paso 4 tarda <1 s: con una fuente caída el timeout no se alcanza; la llamada falla
  de inmediato (conexión rechazada) y el Circuit Breaker la cuenta.
- Si quieres mostrar el **503**, apaga todos los mocks **y la base** (mejor con
  `docker compose stop`, que usa nombres de servicio y también alcanza a `postgres`):
  ```bash
  docker compose stop postgres mock-vehiculos mock-asignaciones mock-mantenimiento \
      mock-telemetria mock-notificaciones mock-incidentes mock-combustible
  ```
  → la siguiente consulta responde `503 FUENTES_NO_DISPONIBLES`. Después:
  `docker compose start` con los mismos servicios.
  **Detalles a mencionar**: al volver, el Circuit Breaker sigue abierto hasta30 s
  (`REPORTES_CB_ESPERA_S`), así que las primeras respuestas siguen parciales; con
  `REPORTES_CB_FALLOS=5` hace falta media docena de intentos fallidos seguidos para
  abrirlo de verdad.
- **Idempotencia**: `./demo/sembrar-eventos.sh` se puede correr otra vez; los `event_id`
  fijos ya aplicados se ignoran (mira los logs: `repetido, se ignora`).
- **DLQ**: un evento con `event_type` desconocido o un `data` mal formado va a la DLQ sin
  perderse. Para mostrarlo: `./demo/evento-vivo.sh` no lo hace; se puede publicar a mano
  un JSON sin `data` y ver el mensaje en `reporting_queue_dlq`.

## Cómo está armado

| Archivo | Qué hace |
|---|---|
| `demo/docker-compose.demo.yml` | Extiende el compose del repo con 7 mocks (uno por fuente) y la suscripción de Documentación en LocalStack |
| `demo/mocks/servidor.py` | Mock HTTP con el JSON que la API espera de cada fuente (los alias de `reporting.resumen.fuentes`) |
| `demo/front/` | Tablero visual (HTML + nginx con proxy hacia la API): puerto 4298 |
| `demo/localstack/init-demo-documentos.sh` | Suscribe `fleetops_document_events` → `reporting_queue` (solo en local; en AWS se crea fuera del repo) |
| `demo/sembrar-eventos.sh` | Publica ~44 eventos de ejemplo en los 7 topics (los 6 de init-aws.sh + fleetops_document_events de la demo; HU-03 a HU-09), con `event_id` fijos (idempotente) |
| `demo/evento-vivo.sh` | Publica UN evento con `occurred_at = ahora` para verlo llegar en vivo |
| `demo/demo.sh` | El guion de la demo, paso a paso, con pausas |
| `demo/verificar.sh` | Chequeo pre-expo: contenedores, `/readyz`, reporte completo, colas vacías |

Los mocks son **contenedores separados a propósito**: así se puede apagar solo uno
(paso 4) y ver el Circuit Breaker de esa fuente sin tumbar el resto.

## Después de la demo

```bash
docker compose down            # para los contenedores (conserva la base)
docker compose down -v         # borra también la base: la próxima vez hay que re-sembrar
```

Para volver al modo normal del repo (sin mocks), quita la variable `COMPOSE_FILE`:

```bash
unset COMPOSE_FILE
```

## Troubleshooting

| Problema | Causa / solución |
|---|---|
| `fuentes_no_disponibles` trae todas las fuentes | No corriste `sembrar-eventos.sh`, o la API arrancó antes que LocalStack: `docker compose restart reporting-api` |
| El reporte sale parcial solo en Telemetría | Dejaste el mock apagado del paso 4: `docker start g10-mock-telemetria` |
| `Connection to postgres:5432 refused` | Falta `docker-compose.local.yml` en `COMPOSE_FILE` |
| Los eventos no se aplican | `docker compose logs reporting-api | grep -i sqs` y `docker compose logs localstack` |
| Puerto 4297 ocupado | `SERVER_PORT` distinto en `.env`; usa `http://localhost:$SERVER_PORT` |
