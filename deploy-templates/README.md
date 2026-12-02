# payment-service

![Version: 0.1.0](https://img.shields.io/badge/Version-0.1.0-informational?style=flat-square) ![Type: application](https://img.shields.io/badge/Type-application-informational?style=flat-square) ![AppVersion: 0.1.0](https://img.shields.io/badge/AppVersion-0.1.0-informational?style=flat-square)

A Helm chart for Kubernetes

**Homepage:** <https://github.com/epam/dsdp-payment-service>

## Maintainers

| Name | Email | Url |
| ---- | ------ | --- |
| DEV Team |  |  |

## Source Code

* <https://github.com/epam/dsdp-payment-service>

## Values

| Key | Type | Default | Description |
|-----|------|---------|-------------|
| affinity | object | `{}` |  |
| automountServiceAccountToken | bool | `true` |  |
| clusterName | string | `""` |  |
| config.audit.kafka.schemaRegistryUrl | string | `""` |  |
| config.tracing.samplingProbability | float | `0.1` |  |
| container.extraEnvVars | string | `""` |  |
| container.extraVolumeMounts | string | `""` |  |
| container.extraVolumes | string | `""` |  |
| container.livenessProbe | string | `"httpGet:\n  path: /actuator/health/liveness\n  port: {{ .Values.container.port }}\n  httpHeaders:\n    - name: X-B3-Sampled\n      value: \"0\"\nfailureThreshold: 1\ninitialDelaySeconds: 60\nperiodSeconds: 20\nsuccessThreshold: 1\ntimeoutSeconds: 5\n"` |  |
| container.port | int | `8080` |  |
| container.readinessProbe | string | `"httpGet:\n  path: /actuator/health/readiness\n  port: {{ .Values.container.port }}\n  httpHeaders:\n    - name: X-B3-Sampled\n      value: \"0\"\nfailureThreshold: 30\ninitialDelaySeconds: 20\nperiodSeconds: 10\nsuccessThreshold: 1\ntimeoutSeconds: 1\n"` |  |
| container.resources.limits | object | `{}` |  |
| container.resources.requests | object | `{}` |  |
| container.securityContext.runAsUser | int | `1001` |  |
| container.startupProbe | string | `""` |  |
| dnsPolicy | string | `"ClusterFirst"` |  |
| dnsWildcard | string | `""` |  |
| extraInitContainers | string | `""` |  |
| extraTrafficExcludeOutboundPorts | string | `""` |  |
| fullnameOverride | string | `""` |  |
| global.deploymentMode | string | `nil` |  |
| global.deploymentStrategy | string | `"Recreate"` |  |
| global.imagePullSecrets | list | `[]` |  |
| global.imageRegistry | string | `""` |  |
| image.digest | string | `""` |  |
| image.pullPolicy | string | `"IfNotPresent"` |  |
| image.pullSecrets[0] | string | `"regcred"` |  |
| image.repository | string | `"payment-service"` |  |
| image.tag | string | `"latest"` |  |
| ingress.enabled | bool | `false` |  |
| ingress.ingressClassName | string | `""` |  |
| istio.sidecar.enabled | bool | `false` |  |
| istio.sidecar.requestsLimitsEnabled | bool | `true` |  |
| istio.sidecar.resources.limits | object | `{}` |  |
| istio.sidecar.resources.requests | object | `{}` |  |
| kafka.bootstrapServers | string | `""` |  |
| kafka.clusterName | string | `"kafka-cluster"` |  |
| kafka.errorHandler.initialInterval | int | `1500` |  |
| kafka.errorHandler.maxElapsedTime | int | `6000` |  |
| kafka.errorHandler.multiplier | int | `2` |  |
| kafka.numPartitions | int | `15` |  |
| kafka.replicationFactor | int | `1` |  |
| kafka.schemaRegistrySecretName | string | `""` |  |
| kafka.secretName | string | `""` |  |
| kafka.ssl.certType | string | `"PEM"` |  |
| kafka.ssl.enabled | bool | `true` |  |
| lifecycleHooks | object | `{}` |  |
| logLevel | string | `"info"` |  |
| mongodb.appSecretName | string | `"mongodb-app-secrets"` |  |
| mongodb.appSecretPasswordKey | string | `"paymentSvcPass"` |  |
| mongodb.appSecretUserKey | string | `"paymentSvcName"` |  |
| mongodb.autoIndexCreation | bool | `true` |  |
| mongodb.database | string | `"payment"` |  |
| mongodb.databaseOverride | string | `""` |  |
| mongodb.integrationSecretName | string | `"mongodb-connection-details"` |  |
| mongodb.replicaset.enabled | bool | `false` |  |
| mongodb.ssl.enabled | bool | `false` |  |
| nameOverride | string | `""` |  |
| nodeSelector | object | `{}` |  |
| otelExporter.endpoint | string | `"http://jaeger-collector.opentelemetry-operator:4318/v1/traces"` |  |
| podAnnotations | object | `{}` |  |
| podSecurityContext.fsGroup | int | `1001` |  |
| replicas | int | `1` |  |
| schedulerName | string | `"default-scheduler"` |  |
| service.nodePort | string | `""` |  |
| service.port | int | `8080` |  |
| service.type | string | `"ClusterIP"` |  |
| serviceAccount.create | bool | `true` |  |
| serviceAccount.name | string | `"payment-service"` |  |
| serviceMonitor.enabled | bool | `false` |  |
| serviceMonitor.interval | string | `"15s"` |  |
| serviceMonitor.kiali.enabled | bool | `false` |  |
| serviceMonitor.kiali.interval | string | `"15s"` |  |
| serviceMonitor.kiali.port | int | `15090` |  |
| serviceMonitor.kiali.scrapePath | string | `"/stats/prometheus"` |  |
| serviceMonitor.scrapePath | string | `"/actuator/prometheus"` |  |
| terminationGracePeriodSeconds | int | `30` |  |
| tolerations | list | `[]` |  |
| vault.certificateAuthority.private | bool | `false` |  |
| vault.certificateAuthority.secret.key | string | `""` |  |
| vault.certificateAuthority.secret.mountPath | string | `"/etc/x509/vault"` |  |
| vault.certificateAuthority.secret.name | string | `""` |  |
| vault.encryptionRole | string | `"payment-service"` |  |
| vault.key | string | `"payment-service"` |  |
| vault.kubernetesPath | string | `"kubernetes"` |  |
| vault.namespace | string | `""` |  |
| vault.transitPath | string | `"transit"` |  |
| vault.url | string | `""` |  |
