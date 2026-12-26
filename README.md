# labs-service

The home of the apps I build on the side, shown in their own section of [boredsoftwaredeveloper.xyz](https://boredsoftwaredeveloper.xyz): a Splitwise-style expense splitter, gitbulk (a downloadable `.exe`), and whatever idea comes next. Visitors will be able to like and comment on each app, and to leave ideas and suggestions on a separate board.

**Status: first feature in.** The service starts, validates tokens from the auth service, answers `/actuator/health` and serves the expense splitter (below) from its own schema in the shared Postgres. There is no gateway route yet, so the site cannot reach it. Progress is tracked on the [project board](https://github.com/orgs/boredsoftwaredeveloper/projects/1) (cards starting with "Labs").

**Docs:** the Hisab Barabar [architecture decision record](docs/adr/0001-hisab-barabar-architecture.md) and [API contract](docs/api/hisab-barabar-v1.openapi.yaml) (OpenAPI 3.1).

## Quick start

Needs JDK 21 and, for the tests, Docker: they run on a real PostgreSQL 17 that Testcontainers starts in a container. `common-lib` comes from GitHub Packages, so Gradle needs a token with `read:packages`. Put it in `~/.gradle/gradle.properties`:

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
| `DB_SSL_MODE` | `verify-full` | Checks the database server's certificate and host name against the bundled Supabase root CA. `disable` is for a local Postgres without TLS (the `local` profile sets it); `require` encrypts without checking and is the way back in production |
| `DB_SSL_ROOT_CERT` | `certs/supabase-ca.crt` | The Supabase Root 2021 CA: a public certificate (no private key), copied into the image. SHA-256 `807025ad50d4ed219d2c9c7d299c004f824eb00cf7f65afef607d07b72e6cafa`; valid until 2031-04-26, so replace it before then. Same file as auth-service's |

## Security model

Same as `profile-service` and `stream-service`, so the gateway treats them alike.

- `GET /api/**`, `/actuator/health` and `/actuator/info` are public, except under `/api/v1/expenses/`, which is personal
  data and needs a token for every call. The only public route there is `POST /api/v1/expenses/guest/**`, the anonymous
  calculators.
- Everything else needs a valid access token; the controllers added later decide which role (`OWNER` for catalogue changes, any signed-in user for likes, comments and ideas).
- Behind the gateway the user's token arrives in `X-Forwarded-Authorization`, because `Authorization` carries the Google identity token Cloud Run requires. `SecurityConfig` reads the forwarded header first.
- Sessions are stateless, CSRF is off (no cookies are used), and the usual security headers are set.

## Build and deploy

`.github/workflows/ci.yml` builds and tests every pull request. A push to `master` also builds the image, pushes it to Artifact Registry and deploys it to Cloud Run, but only while the repository variable `DEPLOY_ENABLED` is `true`. The Cloud Run service is private (`--no-allow-unauthenticated`); only the gateway's service account may invoke it. Auth to GCP is by Workload Identity, so there are no keys in the repository. The database is the shared Supabase Postgres: the service connects as its own role `labs_svc`, which has no access to the other services' schemas; Flyway keeps its history table in the `labs` schema, and each feature's tables live in a schema of their own (for example `expenses`).

## Layout: one package per feature, plus `common`

```
dev.bored.labs
  config/      service-wide security (SecurityConfig, and the JSON bodies of 401 and 403)
  common/      shared by every feature: security/Caller (who is calling: the verified token's sub) and web/ (the JSON
               error body, the request size limit, ConflictException, and the handler for the failures that
               common-lib's catch-all would turn into a 500).
               Errors come from common-lib: throw NotFoundException, ForbiddenException,
               UnauthorizedException or InvalidRequestException (dev.bored.common.exception) and its handler answers.
  expenses/    the expense splitter: domain, repo, service, logic, limits, web (all of it lives here)
  <next>/      a new feature goes in its own package
```

A feature depends on `common`, never on another feature. Each feature owns a database schema, named on its
entities (`@Table(schema = "expenses", ...)`), and its URLs live under `/api/v1/<feature>/`.

### Expenses feature

Hisab Barabar, a Splitwise-style expense splitter. The contract is
[docs/api/hisab-barabar-v1.openapi.yaml](docs/api/hisab-barabar-v1.openapi.yaml) and the reasoning is in the
[ADR](docs/adr/0001-hisab-barabar-architecture.md). Every record belongs to one account: the verified token's `sub`
(`Caller.current()`). People are the owner's own address book, never a shared directory, and an email never matches or
links anything. Money is integers in minor units, ids are UUIDs, edits are PUT, and the id of another account is a 404,
the same as an unknown one.

The whole contract is in: `/overview`, `/me`, `/people` (with `/people/balances`), `/groups` and the members of a group, the
expenses and payments of a group, `/groups/{id}/balances`, `/activity`, `/export`, `/import` and `DELETE /data`, plus the two
anonymous guest calculators `POST /guest/split` and `POST /guest/compute`. Everything is under `/api/v1/expenses/`. It is
personal data, so **every** call needs a token, reads included (`SecurityConfig` makes `/api/v1/expenses/**` authenticated
ahead of the public-GET rule); the one exception is `POST /guest/**`, which takes no session, keeps nothing and logs nothing
it was sent. The limits are 200 people, 50 groups, 30 members per group, 5000 expenses (1000 in one group), 2000 payments and
16 KB per request body, 128 KB for an import and for a guest call (`labs.expenses.limits.*`). Writes lock the account's
`ledger_owner` row first, so two requests of one account cannot both get past a limit. Balances all come from the
`member_net` view. Money is whole minor units in `long` arithmetic (`logic/SplitCalculator`, largest-remainder rounding with
the ties going to the earlier participant), and the JSON of the whole API is strict about numbers: `10.5`, `"100"` and `1e2`
are refused, never rounded. The data layer is JPA only; `QueryScopeTest` fails the build when a repository method does not
take the owner, when a hand-written query is native or does not filter by it, or when the main code mentions JDBC or native
SQL. The embeddable widget uses `api-base-url="/api/v1/expenses"`.

### Local run

The service needs a Postgres, and the auth service for tokens. The `local` profile (`application-local.yml`) connects to a Postgres on `localhost` (port `5432`, or `SUPABASE_DB_PORT`) without TLS, as auth-service's does. Tokens come from the auth service on `http://localhost:8083` (`AUTH_ISSUER`), the same as for profile-service and stream-service. The container below is published on 5433, so a Postgres already running on 5432 does not get in the way.

```bash
docker run -d --name labs-db -e POSTGRES_PASSWORD=labs -p 5433:5432 postgres:17-alpine
SUPABASE_DB_PORT=5433 DB_USER=postgres DB_PASSWORD=labs SPRING_PROFILES_ACTIVE=local ./gradlew bootRun   # http://localhost:8084/actuator/health
```

Flyway creates the schema on the first start. The tests need none of this: they start their own PostgreSQL 17 in a container, so Docker has to be running.

## Adding a feature

1. Create `dev.bored.labs.<feature>` with its own domain, repo, service and web packages.
2. Name a schema on the entities (`@Table(schema = "<feature>", ...)`) and create it in a Flyway migration,
   `db/migration/<feature>/V<yyyymmdd>_<n>__<feature>_<what>.sql`, with the folder added to `spring.flyway.locations`.
   Hibernate only validates (`ddl-auto: validate`).
3. Controllers under `/api/v1/<feature>/`, with `@PreAuthorize` on writes. If the data is private, add the path to
   `SecurityConfig` as `authenticated()` before the public-GET rule.
4. Throw common-lib's exceptions for errors (no handler per feature) and use `Caller.current()` for the caller.
5. A route in [api-gateway](https://github.com/boredsoftwaredeveloper/api-gateway) so the site can reach it.
6. Update this README and the architecture notes.

See [CONTRIBUTING.md](CONTRIBUTING.md) before opening a pull request.
