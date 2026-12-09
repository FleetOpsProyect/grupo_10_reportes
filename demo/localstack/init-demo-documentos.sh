#!/bin/bash
# Solo para la demo local: suscribe el topic de Documentacion (G1) a reporting_queue,
# igual que los otros cinco topics de init-aws.sh. Corre DESPUES de init-aws.sh
# (orden alfabetico en ready.d: init-aws.sh < init-demo-documentos.sh).
# En AWS real esta suscripcion se crea fuera del repositorio (ver README, HU-09).
set -e

BASE=http://localhost:4566/000000000000

QUEUE_ARN=$(awslocal sqs get-queue-attributes --queue-url "$BASE/reporting_queue" \
  --attribute-names QueueArn --query 'Attributes.QueueArn' --output text)

TOPIC_ARN=$(awslocal sns create-topic --name fleetops_document_events \
  --query 'TopicArn' --output text)

awslocal sns subscribe --topic-arn "$TOPIC_ARN" --protocol sqs \
  --notification-endpoint "$QUEUE_ARN" \
  --attributes '{"RawMessageDelivery":"true","FilterPolicy":"{\"event_type\":[\"document_registered_event\",\"document_expiring_soon_event\",\"document_expired_event\",\"document_renewed_event\"]}"}'

echo "Suscripcion de fleetops_document_events creada (demo)"
