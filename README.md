# labs-service

The home of the apps I build on the side, shown in their own section of [boredsoftwaredeveloper.xyz](https://boredsoftwaredeveloper.xyz): a Splitwise-style expense splitter, gitbulk (a downloadable `.exe`), and whatever idea comes next. Visitors will be able to like and comment on each app, and to leave ideas and suggestions on a separate board.

**Status: first feature in.** The service starts, validates tokens from the auth service, answers `/actuator/health` and serves the expense splitter (below) from its own schema in the shared Postgres. There is no gateway route yet, so the site cannot reach it. Progress is tracked on the [project board](https://github.com/orgs/boredsoftwaredeveloper/projects/1) (cards starting with "Labs").

**Docs:** the Hisab Barabar [architecture decision record](docs/adr/0001-hisab-barabar-architecture.md) and [API contract](docs/api/hisab-barabar-v1.openapi.yaml) (OpenAPI 3.1).

## Quick start

Needs JDK 21. `common-lib` comes from GitHub Packages, so Gradle needs a token with `read:packages`. Put it in `~/.gradle/gradle.properties`:

```properties
gpr.user=<your GitHub username>
gpr.key=<a personal access token with read:packages>
```

```bash
./gradlew clean check     # compile, test, coverage gate (80% of instructions per class)
./gradlew bootRun         # needs a Postgres: see "Local run" below
```

## Configuration

| Variable | Default | Meaning |
| --- | --- | --- |
| `PORT` | `8084` | HTTP port (Cloud Run sets it) |
| `AUTH_ISSUER` | `http://localhost:8083` | Base URL of the auth service. Tokens must be ES256, issued by it, with audience `bored-api`. Keys are fetched lazily from `/oauth2/jwks`; revoked sessions from `/api/revoked-sessions` |
| `LOG_FORMAT` | empty | Set to common-lib's `CloudLoggingStructuredLogFormatter` for JSON logs (Cloud Run does) |
| `SUPABASE_DB_HOST` | `localhost` | Postgres host. In production the Supabase pooler, `aws-1-ap-southeast-2.pooler.supabase.com` (port `5432`), set in the deploy step |
| `DB_USER` | `labs` | Database login. In production `labs_svc.<project ref>` (the pooler form of the `labs_svc` role), set once on the Cloud Run service |
| `DB_PASSWORD` | empty | Database password. In production the Secret Manager secret `LABS_DB_PASSWORD`, bound in the deploy step |

## Security model

Same as `profile-service` and `stream-service`, so the gateway treats them alike.

- `GET /api/**`, `/actuator/health` and `/actuator/info` are public.
- Everything else needs a valid access token; the controllers added later decide which role (`OWNER` for catalogue changes, any signed-in user for likes, comments and ideas).
- Behind the gateway the user's token arrives in `X-Forwarded-Authorization`, because `Authorization` carries the Google identity token Cloud Run requires. `SecurityConfig` reads the forwarded header first.
- Sessions are stateless, CSRF is off (no cookies are used), and the usual security headers are set.

## Build and deploy

`.github/workflows/ci.yml` builds and tests every pull request. A push to `master` also builds the image, pushes it to Artifact Registry and deploys it to Cloud Run, but only while the repository variable `DEPLOY_ENABLED` is `true`. The Cloud Run service is private (`--no-allow-unauthenticated`); only the gateway's service account may invoke it. Auth to GCP is by Workload Identity, so there are no keys in the repository. The database is the shared Supabase Postgres: the service connects as its own role `labs_svc`, which has no access to the other services' schemas; Flyway keeps its history table in the `labs` schema, and each feature's tables live in a schema of their own (for example `expenses`).

## Layout: one package per feature, plus `common`

```
dev.bored.labs
  config/      service-wide security
  common/      shared by every feature: security/JwtIdentity (who is calling, from the verified token).
               Errors come from common-lib: throw NotFoundException, ForbiddenException,
               UnauthorizedException or InvalidRequestException (dev.bored.common.exception) and its handler answers.
  expenses/    the expense splitter: domain, repo, service, logic, web, security (all of it lives here)
  <next>/      a new feature goes in its own package
```

A feature depends on `common`, never on another feature. Each feature owns a database schema, named on its
entities (`@Table(schema = "expenses", ...)`), and its URLs live under `/api/v1/<feature>/`.

### Expenses feature

A Splitwise-style expense splitter: groups, expenses (equal, exact, percent, shares), payments, balances with
simplified debts, friends and activity. Everything is under `/api/v1/expenses/` (`/me`, `/groups`,
`/groups/{id}/expenses`, `/groups/{id}/settlements`, `/groups/{id}/balances`, `/friends`, `/activity`).
It is personal data, so **every** call needs a token, reads included (`SecurityConfig` makes `/api/v1/expenses/**`
authenticated ahead of the public-GET rule). People are matched by the token's verified `email` claim.
The embeddable widget uses `api-base-url="/api/v1/expenses"`.

### Local run

The service needs a Postgres, and the auth service for tokens. The `local` profile (`application-local.yml`) connects to a Postgres on `localhost` (port `5432`, or `SUPABASE_DB_PORT`) without TLS, as auth-service's does. Tokens come from the auth service on `http://localhost:8083` (`AUTH_ISSUER`), the same as for profile-service and stream-service. The container below is published on 5433, so a Postgres already running on 5432 does not get in the way.

```bash
docker run -d --name labs-db -e POSTGRES_PASSWORD=labs -p 5433:5432 postgres:17-alpine
SUPABASE_DB_PORT=5433 DB_USER=postgres DB_PASSWORD=labs SPRING_PROFILES_ACTIVE=local ./gradlew bootRun   # http://localhost:8084/actuator/health
```

Flyway creates the schema on the first start. The tests need none of this: they run on an in-memory H2.

## Adding a feature

1. Create `dev.bored.labs.<feature>` with its own domain, repo, service and web packages.
2. Name a schema on the entities (`@Table(schema = "<feature>", ...)`) and create it in a Flyway migration,
   `db/migration/<feature>/V<yyyymmdd>_<n>__<feature>_<what>.sql`, with the folder added to `spring.flyway.locations`.
   Hibernate only validates (`ddl-auto: validate`).
3. Controllers under `/api/v1/<feature>/`, with `@PreAuthorize` on writes. If the data is private, add the path to
   `SecurityConfig` as `authenticated()` before the public-GET rule.
4. Throw common-lib's exceptions for errors (no handler per feature) and use `JwtIdentity.current()` for the caller.
5. A route in [api-gateway](https://github.com/boredsoftwaredeveloper/api-gateway) so the site can reach it.
6. Update this README and the architecture notes.

See [CONTRIBUTING.md](CONTRIBUTING.md) before opening a pull request.
