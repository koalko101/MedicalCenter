# Service objectives and golden signals

The Grafana dashboard **Medical center service health** is provisioned in the
internal admin panel. It reports the four golden signals: request traffic,
HTTP 5xx errors and availability, request latency, and process/JVM saturation.
The backup panel tracks the last successful encrypted backup. `vmalert` evaluates
the corresponding rules; its service is internal like Grafana.

Initial operational objectives for interactive API requests:

| SLI | Initial SLO | Measurement window |
| --- | --- | --- |
| Availability | 99.9% successful requests (non-5xx) | 30 days |
| Latency | p95 below 500 ms | rolling 5 minutes, sustained 10 minutes |
| Backup freshness | successful backup at least every 20 minutes | 15-minute backup schedule |

At 99.9%, the monthly availability error budget is about 43.8 minutes in a
30.4-day month. File transfer and backup/restore operations are excluded from
the interactive latency objective. These are starting internal SLOs for
Minikube validation, not a contractual SLA. A production SLA needs an agreed
service window, measurement boundary, exclusions, support response, and tested
redundancy. Alert notifications also need the operator's approved email or
webhook endpoint; the current local stack keeps alert and admin services
internal and does not invent an external notification destination.

Requests are scraped from Spring Actuator. Histogram buckets are enabled for
HTTP server request metrics so p95 can be calculated. Database, Vault, and
object-store saturation are not yet independently instrumented; use Kubernetes
resource/restart metrics as service saturation indicators until exporters are
deployed. Do not treat absence of traffic as 100% availability.

Open the panel:

```bash
kubectl port-forward -n monitoring svc/grafana 3000:3000
```

Inspect alert rule evaluations:

```bash
kubectl port-forward -n monitoring svc/vmalert 8880:8880
```

Then browse to `http://localhost:8880` for vmalert status/rules. Set alert
notifications and production SLOs with the service owner before claiming SLA
compliance.
