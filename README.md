# Pedidos360-MS-Analytics — Analítica, métricas y recomendaciones

> **FullSport360 / Pedidos360** · Microservicio backend · Puerto predeterminado: **8088**

## Descripción

Procesa eventos de interacción de productos y carrito, guarda métricas en DynamoDB, publica actualizaciones mediante WebSocket y ofrece recomendaciones de productos.

Este repositorio forma parte de una arquitectura de microservicios de comercio electrónico. Documentación elaborada a partir del código incluido en la entrega del proyecto; no implica por sí sola que una instancia AWS esté actualmente desplegada.

## Tecnologías

- **Java 21** y **Spring Boot 4.1.2**.
- Spring Web / WebSocket.
- Apache Kafka.
- Amazon DynamoDB (SDK de AWS).
- Microsoft Entra ID / JWT.
- Spring RestClient.

- **Maven** para construcción y **Dockerfile** para contenerización.

## Funcionalidades principales

Procesa eventos de interacción de productos y carrito, guarda métricas en DynamoDB, publica actualizaciones mediante WebSocket y ofrece recomendaciones de productos.

## API

Ruta base y contratos identificados en los controladores del repositorio:

| Método | Endpoint | Responsabilidad |
|---|---|---|
| `GET` | `/api/analytics/metricas` | Consultar métricas agregadas |
| `GET` | `/api/analytics/recomendaciones` | Obtener recomendaciones de productos |
| `WebSocket` | `/ws/metricas` | Recibir actualizaciones de métricas |

> Para verificar formatos exactos de solicitud, respuesta y códigos HTTP, consultar los DTO y controladores correspondientes en `src/main/java/`. Las rutas pueden requerir autorización.

## Datos y persistencia

Tablas DynamoDB `pedidos360_interacciones` y `pedidos360_metricas_producto` configuradas por el servicio; `MetricasRepository` realiza el acceso a los datos.

## Comunicación con otros servicios

Consume el tópico Kafka `tienda.eventos`. Consulta MS-Productos por HTTP para construir recomendaciones y dispone de un tópico productor `tienda.recomendaciones`. El WebSocket `/ws/metricas` permite comunicar métricas al dashboard.

## Seguridad

La configuración de seguridad permite acceso público a `/api/analytics/**` y `/ws/**`; las demás rutas requieren JWT. Revisar el alcance de estos accesos antes de publicar métricas en un entorno abierto.

## Arquitectura del código

```text
src/main/
├── java/          # Controladores, servicios, configuración e integraciones
└── resources/
    └── application.properties
pom.xml           # Dependencias y construcción Maven
Dockerfile        # Imagen de contenedor
```

Los paquetes específicos disponibles varían según el servicio; el repositorio contiene las implementaciones de negocio y comunicación mencionadas anteriormente.

## Configuración para despliegue en AWS

El proyecto incluye un `Dockerfile` y configuraciones en `application.properties` que pueden adaptarse a la infraestructura oficial. Para el despliegue es necesario proporcionar las direcciones de otros servicios, credenciales y conexiones externas según el entorno.

**Propiedades relevantes observadas en el proyecto:** `spring.kafka.bootstrap-servers`, `aws.region`, `aws.dynamodb.endpoint`, `productos.api.url`, `analytics.topico-recomendaciones`.

- Gestionar contraseñas, tokens y secretos fuera del repositorio (por ejemplo, variables de entorno o un gestor de secretos).
- Utilizar direcciones accesibles desde la red de los microservicios para MySQL, RabbitMQ, Kafka u otros servicios que correspondan.
- Configurar correctamente IAM, permisos y conectividad para recursos de AWS cuando apliquen.
- Confirmar el despliegue en EC2 u otros servicios con evidencia operativa; el `Dockerfile` no demuestra por sí mismo que un servicio esté publicado.

**Nota:** no se incluyen valores de contraseñas, claves ni URLs privadas en este documento.

## Mantenimiento

Mantener este README actualizado cuando cambien los endpoints, reglas de negocio, dependencias o arquitectura desplegada. Las pruebas de integración y la configuración operativa de AWS deben verificarse en cada entorno.
