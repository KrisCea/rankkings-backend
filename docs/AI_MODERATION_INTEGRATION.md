# Integración del modelo de moderación IA

La moderación automática vive inicialmente en `social-service`, que ya es dueño de comentarios, reseñas y de la cola de moderación humana. No se agrega otro microservicio de moderación. Los comentarios nuevos y las reseñas se guardan primero; el modelo los lee después, de forma asíncrona. Una predicción no cambia la visibilidad ni el estado de moderación hasta que una persona moderadora la revisa.

## Contrato del consumidor del modelo

El modelo debe ejecutarse en una red privada con acceso directo a `social-service` (estos endpoints no se publican en el API Gateway). En un despliegue por contenedores, configura `SERVICE_BIND_ADDRESS=0.0.0.0` y limita el acceso a la red privada; en desarrollo local el consumidor puede conectar a `http://localhost:8083`. Configura en `social-service` el secreto `AI_MODERATION_SERVICE_KEY`; el consumidor debe enviarlo como `X-Internal-Key`. No reutilices `INTERNAL_SERVICE_KEY`.

Para probar los endpoints manualmente en desarrollo local, abre `http://localhost:8083/swagger-ui/index.html`. En **Authorize**, ingresa el mismo valor de `AI_MODERATION_SERVICE_KEY` y luego ejecuta los endpoints de **AI Moderation**. Swagger solo se deja pasar por el filtro de confianza bajo el perfil `local`; los endpoints del modelo continúan exigiendo su clave y no se exponen en API Gateway.

1. Consulta `GET /internal/ai/moderation/comments?limit=25` periódicamente. `limit` admite de 1 a 100. La respuesta es una lista ordenada de comentarios y reseñas pendientes:

   ```json
   [
     {
       "id": "comment-id",
       "kind": "comment",
       "text": "Texto del comentario",
       "createdAt": "2026-12-03T10:00:00Z",
       "parentId": "parent-comment-id"
     }
   ]
   ```

   `parentId` se omite si no aplica. Los resultados permanecen en la cola hasta que se registre un análisis. Por eso el consumo es al menos una vez: el modelo debe tolerar relecturas y reportar cada `id` una vez.

2. Informa el resultado con `PUT /internal/ai/moderation/comments/{id}/analysis`:

   ```json
   {
     "flagged": true,
     "confidence": 0.94,
     "reason": "Posible acoso",
     "modelVersion": "nlp-v1"
   }
   ```

   `flagged` y `confidence` (entre 0 y 1) son obligatorios; `reason` y `modelVersion` son opcionales. Un comentario marcado aparece en **Moderación → Funciones IA**. `404` significa que el comentario ya no está disponible; `409`, que ya fue analizado.

Las filas existentes al instalar la migración quedan como analizadas para que el modelo procese solamente contenido nuevo. Si luego se desea una carga histórica, se debe planificar explícitamente.

## Revisión humana

Los comentarios y las reseñas se publican sin esperar una aprobación manual. Para comentarios, la cola general no permite aprobar o rechazar los que no tengan una señal de IA o un reporte: la revisión humana se limita a alertas señaladas por IA en **Funciones IA** y al contenido que los usuarios reportan en **Reportes**. Descartar una alerta de IA conserva el comentario visible; confirmar la infracción exige un motivo y lo rechaza. La puntuación y la explicación del modelo se conservan para auditoría.

Los comentarios visibles también se pueden reportar mediante `POST /reports/comments/{commentId}`. Los reportes pendientes aparecen junto a los de publicaciones y cuentas para revisión por una persona moderadora o administradora; reportar un comentario no lo oculta automáticamente.

## Recomendaciones

El modelo de perfiles y sugerencias tiene otro propósito y otro ciclo de vida; no debe mezclarse con la moderación. Cuando se defina su contrato, puede desplegarse como `recommendation-service` independiente que consuma eventos de interacción y entregue recomendaciones. No se añade ese servicio todavía: aún no se han definido los eventos, las señales de preferencia ni la API de resultados.
