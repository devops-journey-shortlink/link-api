# link-api

Short Link API. Owns every table and every business rule in the system.

Governing documents: **DOP-001** (what success looks like) - **IRD-001** (how this service is
built) - **IRD-003** (standards shared with `link-web`). Read those before changing anything
here. If a requirement is missing from them, add it to the IRD first rather than guessing in
code.

Stack: Java 21, Spring Boot 3.4.1, Maven wrapper, PostgreSQL 15, Flyway, JUnit 5 +
Testcontainers.

## Endpoints (IRD-001 section 4)

| Method | Path | Success | Errors |
|---|---|---|---|
| POST | `/links` | 201 | 400 `VALIDATION_FAILED`, 422 `EXPIRES_IN_PAST` |
| GET | `/links/{id}` | 200 | 404 `LINK_NOT_FOUND` |
| GET | `/links/{id}/stats` | 200 | 404 `LINK_NOT_FOUND`, 400 `VALIDATION_FAILED` |
| DELETE | `/links/{id}` | 204 | 404 `LINK_NOT_FOUND` |
| GET | `/r/{code}` | 302 | 404 `LINK_NOT_FOUND`, 410 `LINK_EXPIRED`, 410 `LINK_DISABLED` |
| GET | `/actuator/health/liveness` | 200 | - |
| GET | `/actuator/health/readiness` | 200 | 503 when the database is unreachable |

The three management endpoints require the `X-Manage-Token` header. A missing, malformed or
non-matching token answers **404**, never 401 or 403: to a caller without the token, a link that
exists and one that never existed must be indistinguishable.

## Configuration

Every value arrives from the environment (IRD-001 section 2). Nothing has a default that names a
host or carries a credential.

**Required - the service refuses to start without them:**

| Variable | Example |
|---|---|
| `SPRING_DATASOURCE_URL` | `jdbc:postgresql://db:5432/shortlink` |
| `SPRING_DATASOURCE_USERNAME` | `shortlink` |
| `SPRING_DATASOURCE_PASSWORD` | *(secret)* |
| `APP_SHORT_DOMAIN` | `http://localhost:8080` |
| `APP_IP_HASH_SALT` | *(secret)* |

**Optional, with safe constant defaults:** `SERVER_PORT` (8080), `APP_CODE_LENGTH` (7),
`APP_CODE_MAX_RETRIES` (3), `APP_CORS_ALLOWED_ORIGINS` (empty), `APP_REPORT_TIMEZONE`
(`Asia/Ho_Chi_Minh`), `APP_STATS_MAX_RANGE_DAYS` (365), `APP_CLICK_RETENTION_DAYS` (90),
`MANAGEMENT_ENDPOINTS_WEB_EXPOSURE_INCLUDE` (`health`), plus the click-executor and retention
keys listed in `application.yml`.

Failing to start on a missing required variable is deliberate. A service that quietly starts
against the wrong database is worse than one that refuses to start.

## Build and test

```
./mvnw test      # unit tests only, no Docker needed
./mvnw verify    # adds the integration tests against a real PostgreSQL 15 container
```

`verify` is the gate named in the Sprint 1 Definition of Done. It needs a running Docker daemon
because IRD-001 section 1 requires the integration tests to run against real PostgreSQL - half
the decisions in the IRD are enforced by the database and an in-memory substitute would let all
of them through.

### If Testcontainers cannot find Docker

Docker Engine 29 stopped serving the old API versions that docker-java negotiates by default, so
Testcontainers fails with `Could not find a valid Docker environment` even though `docker ps`
works. `pom.xml` pins `docker.api.version` to work around it; on a daemon older than Docker 27,
override it:

```
./mvnw verify -Ddocker.api.version=1.43
```

## Run it without a container

Useful for checking behaviour before the image exists:

```
docker run -d --name pg -e POSTGRES_USER=shortlink -e POSTGRES_PASSWORD=devpass \
  -e POSTGRES_DB=shortlink -p 5432:5432 postgres:15-alpine

SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:5432/shortlink \
SPRING_DATASOURCE_USERNAME=shortlink \
SPRING_DATASOURCE_PASSWORD=devpass \
APP_SHORT_DOMAIN=http://localhost:8080 \
APP_IP_HASH_SALT=change-me-locally \
APP_CORS_ALLOWED_ORIGINS=http://localhost:3000 \
java -jar target/link-api-0.0.1-SNAPSHOT.jar
```

Flyway creates the `shortlink` schema and both tables on first start. No SQL is ever run against
an environment by hand.

## Still to do

- **Dockerfile** - sprint-01 T-03, not written here on purpose. See the requirement list in the
  `docs` repo.
- Four settings in `application.yml` are marked `(GAP)`: they are required by IRD-001 section 7
  and IRD-003 section 9 in words but not yet listed in either environment-variable table. Add
  them to the IRD.
- The client IP comes from `getRemoteAddr()`, which behind the Week 3 ingress will be the proxy
  rather than the visitor. IRD-001 does not yet say whether to trust `X-Forwarded-For`; that
  decision belongs in the IRD before this runs behind a load balancer.
