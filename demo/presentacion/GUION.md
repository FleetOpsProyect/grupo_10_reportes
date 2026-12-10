# Guion de la exposición · MS Reportes Operativos (Grupo 10)

**Duración total: ~8:45** (ajustable entre 7 y 10). Presentación:
`G10_presentacion.pptx` (generada con `python3 generar_presentacion.py`).

Las notas de cada diapositiva del .pptx contienen el guion hablado en versión
abreviada (este documento es el texto completo).

| # | Diapositiva | Tiempo | Acumulado |
|---|---|---|---|
| 1 | Portada | 15 s | 0:15 |
| 2 | ¿Qué resuelve? | 45 s | 1:00 |
| 3 | Arquitectura híbrida | 1:30 | 2:30 |
| 4 | Flujo de eventos | 1:15 | 3:45 |
| 5 | Resiliencia | 1:15 | 5:00 |
| 6 | Contrato de la API | 1:00 | 6:00 |
| 7 | HU-03 a HU-09 | 1:15 | 7:15 |
| 8 | Operación y calidad | 1:00 | 8:15 |
| 9 | Demo en vivo | (2 min aparte) | — |
| 10 | Límites y trabajo futuro | 45 s | 9:00 |

## Guion hablado

### 1 · Portada (15 s)
"Somos el Grupo 10 y les presentamos el **MS Reportes Operativos** de FleetOps: un
microservicio que expone un único endpoint con los KPIs gerenciales de toda la flota."

### 2 · ¿Qué resuelve? (45 s)
"El problema: los KPIs gerenciales están **repartidos en siete microservicios** y en el
histórico de eventos. Nosotros los consolidamos en un solo contrato JSON:
`GET /reportes/disponibilidad`, con rango opcional —hoy, semana, mes o personalizado— en
hora de Colombia.

La dificultad está en que distingue dos cosas: el **estado actual** —lo que pasa ahora— y
el **período** —lo que pasó entre dos fechas—, porque salen de fuentes distintas. Y la
respuesta siempre trae todos los campos del contrato; si una fuente falla, sus KPIs van en
`null`."

### 3 · Arquitectura híbrida (1:30) — pieza central
"Acá está el diseño. Todo lo que es **estado actual** —cuántos vehículos hay, cuántas
órdenes abiertas— lo preguntamos **por HTTP**: seis llamadas en paralelo en el camino
normal —más los respaldos si el período no está cubierto—, en un pool propio, con timeout
de tres segundos y un **Circuit Breaker por fuente**.

Todo lo que es **período** —lo que pasó en el mes— lo leemos **de eventos**: catorce tipos de
evento de siete topics de SNS llegan por dos colas SQS y alimentan **nuestra propia base
de lectura**, con una proyección por HU.

Y está el modelo híbrido: si un rango empieza antes de `REPORTES_EVENTOS_DESDE`, no
tenemos eventos de ese período y **el período sale por HTTP como respaldo**. Por eso la
respuesta trae `periodo.cubierto_por_eventos`: el contrato mismo dice de dónde salió cada
cifra."

### 4 · Flujo de eventos (1:15)
"El recorrido de un evento: nace en el microservicio publicador, pasa por **SNS**, que
filtra por el atributo `event_type` —así cada cola solo recibe los eventos que le
interesan—, y llega a nuestras dos colas SQS: una estándar y una FIFO para alertas, donde
el orden por grupo importa.

El consumidor usa **long polling**. Cada mensaje trae un sobre común con un `event_id`,
que es la **clave de idempotencia**: el cambio en la proyección y el registro en
`eventos_procesados` van **en la misma transacción**, así un evento repetido no se aplica
dos veces.

Un mensaje mal formado va a la **DLQ con el motivo** —nunca se pierde—, y un error
transitorio lo reintenta SQS hasta tres veces. Y hay **control de orden**: los eventos
fuera de orden se descartan —con `version_number` en vehículos y `occurred_at` en
documentos—."

### 5 · Resiliencia (1:15)
"Todas las fuentes se consultan en paralelo, cada una con timeout y su propio Circuit
Breaker.

Si una cae, **sus KPIs salen en `null`** y la fuente aparece en `fuentes_no_disponibles`,
pero la respuesta sigue siendo 200 y el resto del reporte sale completo.

Detalle importante: **`null` no es cero** — preferimos no publicar una cifra antes que
publicar una falsa. Si fallan todas las fuentes, respondemos **503** con el JSON de error
común. Y la base de lectura es una fuente más: si cae, los KPIs por HTTP siguen saliendo.

En la demo van a ver esto en vivo: voy a apagar un microservicio y el reporte va a seguir
saliendo."

### 6 · Contrato de la API (1:00)
"El contrato es un solo GET con un parámetro `rango` opcional. La respuesta siempre trae
`periodo`, `fuentes_no_disponibles`, `fecha_generacion` y todos los KPIs. Los errores usan
un JSON común con código y mensaje, **sin trazas**.

Propagamos el `X-Correlation-Id` para rastrear una petición de punta a punta, y el JWT
hacia las fuentes que lo necesitan. En producción el endpoint valida el IdToken JWT RS256
de Cognito (roles FLEET_ADMIN y MANAGEMENT) y el puerto 4297 solo escucha en loopback: el
tráfico externo entra por Caddy. Todo el contrato está publicado en **`/docs`** con
OpenAPI."

### 7 · HU-03 a HU-09 (1:15)
"Cada HU de indicadores quedó materializada en **tres piezas**: un `CalculadorKpi` que
hace el cálculo, un `LectorProyeccion` que lee el período y un `ManejadorEvento` que
consume. La tabla muestra qué KPIs calcula cada HU y de qué fuente sale —HTTP, evento o
ambos—.

Los KPIs de las HU que todavía no tienen evento salen en `null`, y **un evento sin
manejador va a la DLQ** en vez de perderse."

### 8 · Operación y calidad (1:00)
"De operación: el pipeline de **CI** corre las pruebas con cobertura y el análisis de
SonarCloud, que **bloquea el merge** si el Quality Gate falla; además CodeRabbit revisa la
lógica de cada PR. El **deploy** construye la imagen, la publica en GHCR y la sube a la
EC2, verificando `/readyz` después. Caddy maneja el HTTPS.

Para **observabilidad**: Actuator en un puerto aparte del de la API, métricas Prometheus y
logs JSON con `correlation_id`. Prometheus y Grafana corren en la máquina de quien
monitorea, no en la EC2."

### 9 · Demo en vivo (~2 min)
Ver `demo/DEMO.md`. La diapositiva muestra dos capturas reales: el tablero
(`http://localhost:4298`) y el contrato (`http://localhost:4297/docs`).

1. `GET /readyz` y `/docs`
2. Reporte completo con `fuentes_no_disponibles: []` (también en el tablero del front)
3. `./demo/evento-vivo.sh combustible` → el KPI cambia en vivo
4. `docker stop g10-mock-telemetria` → KPIs en `null`, el resto completo
5. `?rango=TRIMESTRE` → 400 `RANGO_INVALIDO`

### 10 · Límites y trabajo futuro (45 s)
"Sobre límites: los microservicios de los demás equipos **todavía no están desplegados**,
así que la demo corre con mocks sobre el **contrato real del API Gateway**. Documentación
todavía no publica la renovación de documentos ni el paso diario a vencido; la suscripción
de esos eventos en local la crea un script de la demo y en AWS real se crea fuera del
repositorio. Los alias de los bloques `summary` siguen configurables por variable de
entorno como tolerancia al JSON de cada equipo.

Eso es todo, **preguntas**."

## Recomendaciones de presentación

- **Orden del discurso:** problema → diseño → detalle → garantías → contrato → alcance →
  operación → demo → límites. La diapositiva 3 (arquitectura híbrida) es la que más
  tiempo y énfasis merece: es la idea que debe quedar grabada.
- **La demo separada:** si el tiempo es justo, la demo va después del guion completo o
  para otro momento; los pasos 3 y 4 de la demo son la prueba viva de las diapositivas 3
  y 5.
- **Antes de exponer:** `./demo/verificar.sh` en verde (incluye el front en el puerto
  4298), presentación abierta en modo
  presentador, y `/docs` en otra pestaña del navegador por si preguntan por el contrato.
- **Si preguntan por pruebas:** `mvn verify` con JUnit + JaCoCo, Quality Gate de SonarCloud
  bloquea el merge, y las reglas de `.coderabbit.yaml` revisan la lógica de cada PR.
