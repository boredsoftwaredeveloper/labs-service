# Contributing

Thanks for helping. This is a small project with a few rules that keep it easy to review.

## Workflow

1. Branch from `master` (`feat/...`, `fix/...`, `chore/...`) and keep each pull request to one change.
2. Run `./gradlew clean check` before pushing. It is the same command CI runs, and it needs Docker: the tests start a PostgreSQL 17 container through Testcontainers.
3. Open a pull request against `master`. It needs one approval and a green `build` check. Merging to `master` can deploy, so merge only when you mean it.
4. Commit messages start with a type, like the rest of the organisation: `feat:`, `fix:`, `perf:`, `ci:`, `chore:`, `docs:`.

## Rules

- **Minimal diffs.** Do not reformat files, reorder imports or fix unrelated things in the same pull request. If your IDE reformats on save, switch that off or restore the file and re-apply only your change.
- **Tests with the change.** New behaviour needs tests that would fail without it; aim for at least 80% coverage on the code you touch. Unit tests are fast and hermetic: no network, no real clock, no external services. Integration tests extend `AbstractIntegrationTest`, which runs the application against one real PostgreSQL container for the whole run.
- **Public repository.** Never commit secrets, tokens, passwords, keys or certificates, not even for a test. Configuration comes from environment variables.
- **Security first.** Validate input at the boundary, give every endpoint an explicit access rule, and do not put sensitive data in error messages or logs. Report vulnerabilities privately, see [SECURITY.md](SECURITY.md).
- **Java style.** Four-space indentation, Lombok `@RequiredArgsConstructor` instead of hand-written constructors, and `StringUtils` instead of manual null, empty or blank checks.
- **Docs.** Update the README when behaviour, configuration or the deploy process changes.

## Getting `common-lib`

`common-lib` is published to GitHub Packages, which needs a token even for public packages. Create a personal access token with `read:packages` and add it to `~/.gradle/gradle.properties` as `gpr.user` and `gpr.key` (see the README).

## Reviews

[CODEOWNERS](.github/CODEOWNERS) lists who reviews. Reviewers look at correctness, security, tests, and whether the diff contains only what the title says.
