# ADR 0001: Hisab Barabar architecture

- Status: Accepted (owner decisions of 2026-12-25)
- Date: 2026-12-25
- Scope: labs-service, api-gateway and the Hisab Barabar widget in the portal
- Contract: [docs/api/hisab-barabar-v1.openapi.yaml](../api/hisab-barabar-v1.openapi.yaml) (OpenAPI 3.1, phase 1)

## Context

Hisab Barabar is the first app in labs-service: a Splitwise-style expense splitter with groups, expenses split equally, by
exact amount, by percent or by shares, payments, and balances with simplified debts. The portal shows it as a card in the
Applications tab. The requirements are:

- R1 A signed-in user's people, groups, expenses and payments are stored in the database.
- R2 A guest gets every feature that needs no identity, and nothing is stored on the server (no Redis, no session).
- R3 The backend lives in labs-service and both modes feel the same.
- R4 A saved person can be linked to a real account, but only when both sides approve; otherwise it stays one-sided.
- R5 A report can be shared.
- R6 What someone owes can be emailed to anyone, with no recipient verification, capped so the free tiers survive.
- NFR No security flaws or leaks, efficient, clean: money rules written once and easy to test.

What exists today:

- The service implements an older model: a global user table keyed by email, numeric ids, decimal amounts and PATCH. Any
  signed-in user can create a user row for any email and attach it to a group without that person's consent. The API
  returns a `registered` flag (an account oracle) and every member's email. A missing `email_verified` claim counts as
  verified.
- The production tables are empty (no users, groups, expenses or settlements), so the model can be rebuilt with no data
  migration. That window closes with the first real user.
- The gateway has no route to labs, so the portal cannot reach it, and it authorizes only GET, POST, PUT and DELETE.
- The portal has a widget (Angular Elements) with its own client-side engine and a flag that gives everybody guest mode
  until labs is reachable. It still speaks the old contract: numeric ids, email-keyed people, decimals, PATCH.

Constraints: everything runs on free tiers. Brevo allows 300 mails a day, shared with verification and password-reset
mail. The Upstash free database (500,000 commands a month) also holds the gateway's login sessions, so exhausting it breaks
sign-in. The Postgres is shared, and Cloud Run max instances times the connection pool must stay within the database role's
limit (2 x 5 of 12 today). Guest or mail abuse must never break sign-in or the shared database.

## Decision

### 1. An owner-scoped private ledger

Every row belongs to exactly one account (`owner_sub`, the token's `sub`; auth-service's integration tests assert that `sub`
is the account's UUID). People are the owner's own records: a name (up to
60 characters) and an optional email. They are never a shared directory, and an email match never links or merges anything.
This replaces the global, email-keyed user table. Child tables use composite foreign keys `(owner_sub, parent)`, so even an
application bug cannot point a row at another owner's person or group. The foreign keys that point at `person` and
`group_member` are deferred to commit, so deleting a group or an owner can cascade through them in any order; they are
still enforced. Row level security is enabled with no policies, so
any future exposure through the database's data API is deny by default. Public ids are random UUIDs, and a foreign or
unknown id answers 404, which makes probing useless.

### 2. One engine, one contract

Money rules exist once, in Java (`SplitCalculator`, `DebtSimplifier`, `PairwiseDebts`). The widget, the guest store and the
emails only present results. The wire contract is the OpenAPI file above, binding for the service and the widget:

- Integers on the wire: money in minor units (`amountMinor`, `netMinor`), percent in basis points (0 to 10000) and shares
  as integers. The server never parses decimals. The maximum amount is 100,000,000,000 minor units.
- UUID ids, dates as `YYYY-MM-DD`, and one error body (`status`, `error`, `message`, `timestamp`, `path`) from common-lib.
- PUT only, no PATCH: the gateway authorizes GET, POST, PUT and DELETE, and the CORS defaults have no PATCH. Groups and
  expenses carry a `version`, and a stale one is 409.
- Rounding is largest remainder: leftover minor units go to the largest fractional remainders, ties to the earlier
  participant in list order. The participants keep the order they were sent in, in the answer and in an export. Money is
  `long` arithmetic only, so the largest product (an amount of 1e11 times a weight of 1e6) stays inside 63 bits.
- A new group always includes the owner's own person, so it is never empty. Other people from the owner's address book can
  be listed at creation (`memberIds`) or added later.
- Lists are keyset-paged, and every list and count is capped. Items of one day are ordered by the time they were made, then
  by id: ids come from sequences that hand out 50 at a time, so they only ascend inside one instance. Balances are
  aggregates over integers (the `member_net` view, read through JPA); only debt simplification runs in Java, on per-person
  nets. The service reads and writes through JPA only: a test fails the build when the main code mentions JDBC or native
  SQL, or when a repository method does not take the owner.

### 3. Guests keep their data in the browser; the server only calculates

A guest gets every feature that needs no identity. The browser stores the guest's ledger and calls two anonymous,
stateless endpoints for every number: `POST /guest/split` (owed amounts of one expense) and `POST /guest/compute` (balances,
simplified debts and totals of a whole ledger). There is no Redis, no session and no stored guest data. The calls carry
opaque client-chosen refs and amounts, never names, emails or descriptions, and bodies are never logged. Each call is capped
(128 KB body, which a full ledger of the other caps needs with room to spare: 15 people, 5 groups, 150 expenses of four
people and 75 payments with UUID refs measure about 62 KB; 15 people, 5 groups, 15 members per group, 150 expenses and 75
settlements per ledger). The gateway adds a
per-IP rate limit and keeps the CSRF token and Origin checks. After signing in, "Keep my guest data" posts the ledger to
`POST /import`, which revalidates it fully, with fresh ids and caps, keeps the optional contact emails the guest typed (E1)
and has its own 128 KB body limit. Guests cannot send email or create share links.

Rejected: a guest ledger in Redis (it stores personal data and ties sign-in to the 500,000-command quota), and a browser-only
guest with the rules copied into TypeScript (two engines drift: the earlier client already disagreed with the server on
EXACT and PERCENT handling and on the amount cap, 9e15 against 1e11).

### 4. Person links need consent from both sides

The owner can ask to link a saved person to a real account. The request is addressed to an email, never to an account, and
the answer is always the same 202 PENDING, so labs is not an account oracle. The other side sees the requester's name
snapshot and a masked email, and accepts with the verified email of their current token (strict `email_verified`). A link
grants nothing by itself. States: PENDING, then ACTIVE, DECLINED, EXPIRED (30 days) or CANCELLED; an ACTIVE link is REVOKED
by either side at any time. There is one open link per person and one active link per owner and counterpart account, and
never an automatic link from an email match. An unanswered link changes nothing for the other side.

### 5. Per-group shares with strict editors

A group stays owned by one account and is stored once. The owner shares chosen groups with a linked person as VIEWER or
EDITOR. One `AccessPolicy` decides on every request, live (owner, else an active link plus a share), so a revoke takes
effect at once and no access list is cached. A caller without access gets 404. The scope is strict:

- A viewer sees the group, its expenses, settlements and balances. An editor can also add expenses and record payments in
  which they are payer or payee, and can change or delete only the entries they created. Every editor write is attributed
  and appears in activity.
- Only the owner manages members, the name, the currency, deletion, shares, report links and statement emails. Nobody but
  the owner ever sees an email, and group routes return a person id and a label only.

### 6. Reports are frozen snapshots with expiry

Sharing a report stores a snapshot (balances, simplified transfers, expenses, settlements; names only, no emails, ids or
account data). It expires after 7, 30 or 90 days and can be revoked. The link token is 32 random bytes and only its SHA-256
is stored. It travels in the URL fragment, so it never reaches a server or a log. An unknown, expired or revoked token
answers the same 404, with `no-store`, `noindex` and `no-referrer`. The public read never touches the live ledger.

### 7. Statement emails go from signed-in users to any address, with caps

A signed-in user can email what someone owes to any address, with no recipient verification. The mail is plain text with a
fixed subject and template, no free text, the sender's name and verified email, and only the recipient's own lines. Caps
(configurable): 10 per sender per day, 3 per recipient per day and 100 per day in total, counted in Postgres with no Redis.
Over a cap is 429 and reveals nothing about the recipient. The total leaves 200 of Brevo's 300 a day for sign-in and
password-reset mail. Opt-out is one click (a POST, keyed by a peppered HMAC of the address, so no plaintext list exists),
and a kill switch (`LABS_MAIL_ENABLED`) turns sending off.

### 8. The widget stays an Angular Elements widget in a portal popup

Hisab Barabar keeps the existing Angular Elements widget and opens it in a reusable popup over the Applications tab of the
portal. It is not ported into portal routes. The price is accepted: a second Angular runtime with its own toolchain.

## Consequences

Good:

- Money rules exist once, in Java, with golden test vectors shared with the widget's tests. There is no decimal parsing.
- Guest mode stores nothing on the server and uses no Redis, so guest abuse cannot break sign-in or use up the Upstash quota.
- Cross-owner access is structurally impossible (composite keys, owner-scoped queries), not just a coding convention.
- Contract first: the service, the gateway and the widget can be built in parallel against one file, and the empty tables
  mean the rebuild needs no data migration.

Bad:

- Guest mode needs connectivity: with no network a guest cannot calculate a number. The first call after idle also waits for
  a Cloud Run cold start. Mitigation: the widget sends an empty-ledger `POST /guest/compute` when the popup opens.
- The two anonymous endpoints are a new abuse surface. They need their own caps, a per-IP limit at the gateway and tests, and
  they cost labs CPU for every guest edit (the widget debounces its calls).
- The widget is a second Angular runtime (about 80 kB gzipped, loaded only when the popup opens) with its own toolchain,
  so it needs its own CI job and Dependabot entry (P3).
- It is a hard break: `/friends`, `POST /groups/{id}/members`, every PATCH, numeric ids, `registered` and emails in
  responses are gone. Nothing in production uses them, but the widget speaks the old contract until P6.
- Sharing is the largest security surface (links, editors, public report reads, outgoing mail) and needs its own review. Mail
  deliverability depends on the sender domain staying renewed (it renews in January).

## Security controls

| Threat | Control |
| --- | --- |
| Reading or changing another owner's data (IDOR) | `owner_sub` on every row, composite foreign keys, owner-scoped queries, 404 for foreign ids, a cross-owner test matrix in CI |
| Account or personal data enumeration | Link requests go to an email with one uniform answer; no `registered` flag, no lookup endpoints; contact emails are returned masked and only to their owner |
| Exposure without consent | A link grants nothing; access is a per-group grant checked live; instant revoke; never an automatic link |
| Privilege escalation through group routes | One `AccessPolicy` chokepoint, an access object required by every group-scoped method, an architecture test, a per-role test matrix |
| Editor tampering or flooding | Editors change only their own entries; every write is attributed; `version` checks; a per-user write limit and a per-group cap; the owner can revoke |
| Revocation race (an editor writes while access ends) | Write transactions take `SELECT ... FOR SHARE` on the share row, so a revoke waits for the write and every later request is refused |
| Forged identity when accepting a link | Strict `email_verified == true` and the email taken from the current token; `Caller` (the identity of the verified token, `sub` today) fails closed on a missing or malformed claim |
| Report link leak | 256-bit token, SHA-256 at rest, URL fragment, expiry, revoke, snapshot only, `no-store`, `noindex`, `no-referrer` |
| Email used as a spam or phishing relay | Signed-in senders only, fixed template, no free text, sender identity shown, caps of 10, 3 and 100 a day, opt-out, kill switch |
| Free-tier exhaustion (Brevo, Upstash, database) | Mail cap leaves 200 of 300 a day for auth mail; guests are stateless and add no Redis use; pool sizing is bounded |
| Database or CPU abuse | Counts and sizes capped (16 KB body, 128 KB on `POST /import` and on guest calls), bounded algorithms, paged lists, per-IP limits on anonymous paths |
| CSRF | The gateway's CSRF token and Origin check on every unsafe method, guest POSTs included; PUT, never PATCH |
| XSS (report page, emails) | Angular escaping, no `innerHTML`, plain-text mail |
| Import tampering | Full revalidation with the normal rules, fresh ids, account limits |
| Stale authorization | No cached access list; the common-lib revoked-session check stays |
| Personal data in logs | Never log names, emails, descriptions, amounts or guest bodies; recipients only as HMAC; tokens never in a path or query |
| Guest data on a shared computer | A "Clear data" action; names and emails leave the browser only if the guest signs in and imports |
| Forgotten data | `DELETE /data` hard-deletes everything the account owns, including links, shares and report snapshots |

## Identity-rule amendment (E1 to E3)

The platform identity rule says, in short: the caller's identity comes only from the verified token, ownership is the
token's `sub`, no account identity (`sub`, the account's email or name, the verified flag, `registered` or `linked` flags)
appears in any DTO, path, query or header, and an architecture test rejects DTO components named `email` or `name` outside
auth-service. Hisab Barabar follows the intent: identity comes from the token only, ownership is `sub`, and `GET /me`
carries ledger preferences, not identity. It collides with the letter, because a splitter stores other people's names and
optional emails. The owner approved these exceptions on 2026-12-25:

- E1 Contact boundary, like the credential boundary: only `POST /people`, `PUT /people/{personId}`, `POST /import` (an
  owner-only write, like `POST /people`), the link request and the statement email accept a contact email. Responses never
  echo it in full: it is masked (`p***@x.com`), and only to its owner. `GET /export` therefore carries masked emails only.
- E2 Content labels: person labels and group names are owner-written content, shown to everyone who can see that group.
  They are stored snapshots, never looked up from accounts (the display-name snapshot pattern the rule already foresees).
- E3 Link requests: the inbox shows the requester's display-name snapshot and a masked email, nothing else.

The architecture test keeps banning DTO components named `email` or `name`, with an explicit allow-list for the E1 to E3
DTOs. A controller test still proves that no response contains any claim value of the caller's token, so the owner's own
person label defaults to "You" instead of the token's name. Statement and invitation emails show the sender's name and
verified email, taken server-side from the token; that is an email, not an API response.

## Work packages

- **P1 Contract (labs-service, this change).** This ADR and the OpenAPI 3.1 file, docs only, linted with Redocly.
  It needs no code and unblocks P4 and P6.
- **P2 Popup (homepage-client).** Hisab Barabar opens in a reusable native `<dialog>` popup over the Applications tab,
  and the deep link keeps working. The widget and its mode logic stay as they are.
- **P3 CI (homepage-client).** Portal and widget tests and the widget build run on every pull request, and Dependabot
  watches the widget. Making the checks required stays an owner decision.
- **P4 Rebuild (labs-service, two pull requests).** A: Postgres tests, the owner-scoped migration, caller from `sub`, limits,
  people, groups, me, overview. B: integer money engine, expenses, settlements, balances, activity, data, guest endpoints.
- **P5 Gateway (api-gateway).** Labs routes for signed-in and guest calls, an anonymous POST rule for `/guest/**` that
  keeps CSRF and Origin, a per-IP guest limit and a labs fallback. It merges only after P4-B is deployed.
- **P6 Widget (homepage-client).** The widget moves to the new contract: UUIDs, integers, PUT only, a thin browser guest
  store that calls the two calculators, and tests fed by the same golden vectors as P4-B. It needs a freeze window.
- **P7 Switch on (homepage-client).** Signed-in mode on in production, a sign-in hand-off, "Keep my guest data" through
  `POST /import`, and a real end-to-end run.
- **P8 Sharing (own plans).** Report snapshot links, statement emails with caps, mutual-consent links, and shared groups
  with strict editors. Each extends the contract with its own operations.

## Open items

- Bounds the owner has not confirmed: the accepted date window (2000-01-01 to 2100-12-31, chosen in P4-B), and the maximum
  of 1,000,000 shares per participant (`x-limits.split`).
- Gateway cost: 4 to 6 Redis commands per authenticated call is an estimate. Measure it in P5, keep to at most 6
  authenticated calls per popup open, poll nothing, and confirm the production CORS overrides allow PUT and DELETE.
- Re-check after the new migration that the database's data API does not expose the `expenses` schema.
- Mail: the account reports a send limit of 300 and the vendor documents 300 a day; confirm before P8 ships mail.
- Review: the threat model was reviewed only by its author, because the independent review was cancelled before it
  returned. Get an independent security review before P8.
- Portal: the native `<dialog>` popup is verified in Chromium at desktop and phone widths, not yet on iOS Safari.
