# Health Monitoring Platform

Health Monitoring Platform displays service health checks and Prometheus metrics in one dashboard.

## Quick Start

Use Linux with Docker and BuildKit. Run the Docker commands from the repository root.

1. [Start the IBM mock services](backend/MONITORING.md#ibm-demo) separately.
2. Build the image.

   ```bash
   docker build -f backend/src/main/docker/Dockerfile.jvm -t health-monitor .
   ```

3. Run the monitor.

   ```bash
   docker run --rm --network host health-monitor
   ```

4. Open [http://localhost:8080/](http://localhost:8080/).

Docker includes [services.yaml](services.yaml) in the image at build time.
After editing it, stop the monitor, rebuild the image and run it again.

## Documentation

- [Monitoring and MVP limitations](backend/MONITORING.md)
- [Configuration and Docker overrides](contracts/configuration.md)
- [REST API](contracts/README.md) and [OpenAPI specification](contracts/openapi.yaml)
- [Development and testing](backend/README_BACK.md)
