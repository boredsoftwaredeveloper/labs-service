# labs-service

The home of the apps I build on the side, shown in their own section of [boredsoftwaredeveloper.xyz](https://boredsoftwaredeveloper.xyz): a Splitwise-style expense splitter, gitbulk (a downloadable `.exe`), and whatever idea comes next. Visitors will be able to like and comment on each app, and to leave ideas and suggestions on a separate board.

**Status: skeleton only.** The service starts, validates tokens from the auth service and answers `/actuator/health`. There are no endpoints, no database and no gateway route yet; they arrive with the first feature. Progress is tracked on the [project board](https://github.com/orgs/boredsoftwaredeveloper/projects/1) (cards starting with "Labs").

## Quick start

Needs JDK 21. `common-lib` comes from GitHub Packages, so Gradle needs a token with `read:packages`. Put it in `~/.gradle/gradle.properties`:

```properties
gpr.user=<your GitHub username>
gpr.key=<a personal access token with read:packages>
```

```bash
./gradlew clean check     # compile, test, coverage gate (80% of instructions per class)
./gradlew bootRun         # http://localhost:8084/actuator/health
```

## Configuration

| Variable | Default | Meaning |
| --- | --- | --- |
| `PORT` | `8084` | HTTP port (Cloud Run sets it) |
| `AUTH_ISSUER` | `http://localhost:8083` | Base URL of the auth service. Tokens must be ES256, issued by it, with audience `bored-api`. Keys are fetched lazily from `/oauth2/jwks`; revoked sessions from `/api/revoked-sessions` |
| `LOG_FORMAT` | empty | Set to common-lib's `CloudLoggingStructuredLogFormatter` for JSON logs (Cloud Run does) |

## Security model

Same as `profile-service` and `stream-service`, so the gateway treats them alike.

- `GET /api/**`, `/actuator/health` and `/actuator/info` are public.
- Everything else needs a valid access token; the controllers added later decide which role (`OWNER` for catalogue changes, any signed-in user for likes, comments and ideas).
- Behind the gateway the user's token arrives in `X-Forwarded-Authorization`, because `Authorization` carries the Google identity token Cloud Run requires. `SecurityConfig` reads the forwarded header first.
- Sessions are stateless, CSRF is off (no cookies are used), and the usual security headers are set.

## Build and deploy

`.github/workflows/ci.yml` builds and tests every pull request. A push to `master` also builds the image, pushes it to Artifact Registry and deploys it to Cloud Run, but only while the repository variable `DEPLOY_ENABLED` is `true`. The Cloud Run service is private (`--no-allow-unauthenticated`); only the gateway's service account may invoke it. Auth to GCP is by Workload Identity, so there are no keys in the repository.

## Adding the first feature

1. Persistence: copy the JPA, Flyway and PostgreSQL parts of [profile-service](https://github.com/boredsoftwaredeveloper/profile-service) (dependencies, `spring.datasource`, `db/migration`), with a schema of its own.
2. Controllers under `/api/v1/...`, with `@PreAuthorize` on the writes.
3. A route in [api-gateway](https://github.com/boredsoftwaredeveloper/api-gateway) so the site can reach it.
4. Update this README and the architecture notes.

See [CONTRIBUTING.md](CONTRIBUTING.md) before opening a pull request.
