@AGENTS.md

# CLAUDE.md - Course Aura Hub Backend

`AGENTS.md` (imported above) holds the architecture and coding conventions. This file adds commands, a module map, project-specific gotchas and the roadmap.

## Commands

Run build, test, or git commands only when the user asks (see `AGENTS.md`).

```bash
docker compose -f infrastructure/docker-compose.yaml --env-file .env up -d   # Postgres 16 (5432) + pgAdmin (5050)
./mvnw spring-boot:run                # run the API
./mvnw test                           # all tests (needs Docker for Testcontainers)
./mvnw test -Dtest=ClassName          # one test class
```

- Swagger UI: `/swagger-ui.html`
- Demo data: set `DEMO_DATA_ENABLED=true` to run `src/main/resources/demo/seed.sql` once on a local database (`config/DemoDataSeeder`). It empties every table first, then fills all of them.
- Config: `src/main/resources/application.yml` only (no Spring profiles). Secrets come from env vars; `.env.example` lists them. Never read `.env`.

## Module Map (`src/main/java/com/course_aura_hub/`)

| Module | Purpose | Base path |
|---|---|---|
| `auth` | Users, JWT cookies, OAuth2, lockout, rate limiting, `SecurityConfig` | `/api/v1/auth` |
| `course` | Course catalog (admin CRUD, public read), scheduled sale prices | `/api/v1/courses`, `/api/v1/admin/discounts` (ADMIN) |
| `student` | Admin student management | `/api/v1/students` (ADMIN) |
| `enrollment` | Admin enrollments; keeps counters + monthly metrics in sync | `/api/v1/enrollments` (ADMIN) |
| `dashboard` | Admin stats; anonymous catalog events, the enrollment funnel and retention cohorts | `/api/v1/stats`, `/api/v1/stats/funnel`, `/api/v1/stats/retention` (ADMIN), `/api/v1/events` (public) |
| `settings` | Platform settings (single row) | `/api/v1/settings` |
| `learner` | Self-service: my courses, self-enroll, dashboard, achievements, profile, password, wishlist | `/api/v1/me` |
| `certificate` | Completion certificates, PDF download, public verification | `/api/v1/me/certificates`, `/api/v1/me/certificates/{number}/pdf`, `/api/v1/certificates/{number}` (public), Open Badges `/api/v1/certificates/{number}/badge.json` and `/api/v1/badges/**` (public), `/api/v1/me/certificates/{number}/linkedin-url` |
| `curriculum` | Sections, lessons, lesson progress, video resume | `/api/v1/courses/{slug}/curriculum`, `/api/v1/me/lessons` |
| `order` | Checkout, order history, refunds, PDF receipts, `PaymentGateway` port | `/api/v1/me/orders`, `/api/v1/me/orders/{number}/receipt`, `/api/v1/admin/orders`, `/api/v1/admin/orders/{number}/receipt`, `/api/v1/payments/webhooks/{provider}` |
| `subscription` | All-access plans: subscribe by card or provider, enroll in any course while active, renewals, grace period, expiry | `/api/v1/subscription-plans` (public), `/api/v1/me/subscription`, `/api/v1/admin/subscription-plans`, `/api/v1/admin/subscriptions` |
| `coupon` | Discount codes; redemptions are derived from orders | `/api/v1/me/coupons/preview`, `/api/v1/admin/coupons` |
| `notification` | Saved notifications and the live SSE stream | `/api/v1/me/notifications`, `/api/v1/me/notifications/stream` |
| `notification/push` | Browser push (Web Push, VAPID): subscriptions, per-type mutes, delivery after commit | `/api/v1/push/vapid-public-key`, `/api/v1/me/push-subscriptions`, `/api/v1/me/push-preferences` |
| `telegram` | Connects accounts to private chats, sends notifications there, bot commands | `/api/v1/me/telegram`, `/api/v1/telegram/webhook` |
| `cart` | Cart and multi-course checkout | `/api/v1/me/cart` |
| `video` | HLS transcoding of lesson videos (FFmpeg, off by default), signed playlists, WebVTT captions and transcripts | `/api/v1/me/lessons/{id}/media`, `/api/v1/me/lessons/{id}/stream.m3u8`, `/api/v1/me/lessons/{id}/transcript`, `/api/v1/courses/{slug}/lessons/{id}/captions/{lang}` |
| `quiz` | Graded quizzes for QUIZ lessons | `/api/v1/me/lessons/{id}/quiz`, `/api/v1/admin/lessons/{id}/quiz` (ADMIN) |
| `coding` | CODE lessons with coding exercises, run in a Judge0 sandbox and graded against hidden tests | `/api/v1/instructor/lessons/{id}/exercise`, `/api/v1/me/lessons/{id}/exercise`, `/api/v1/me/lessons/{id}/exercise/runs` |
| `review` | Course reviews and ratings | `/api/v1/courses/{slug}/reviews`, `/api/v1/me/courses/{slug}/review` |
| `learner` (leaderboards) | XP leaderboards and weekly lesson goals | `/api/v1/leaderboard`, `/api/v1/me/goals` |
| `discussion` | Lesson questions and answers, staff inbox | `/api/v1/me/lessons/{id}/questions`, `/api/v1/me/questions`, `/api/v1/instructor/questions` |
| `note` | Private lesson notes and video bookmarks | `/api/v1/me/lessons/{id}/notes`, `/api/v1/me/notes` |
| `referral` | Referral codes, claims by new users, member card rewards after the first paid order | `/api/v1/me/referral`, `/api/v1/me/referral/claim`, `/api/v1/admin/referrals` |
| `category` | Managed course categories | `/api/v1/categories` (public), `/api/v1/admin/categories` |
| `assistant` | AI study assistant (Anthropic API, off without a key): streamed answers from a lesson's study text, summaries, quiz drafts | `/api/v1/me/lessons/{id}/assistant/messages` (SSE), `/api/v1/me/lessons/{id}/summary`, `/api/v1/instructor/lessons/{id}/assistant-source`, `/api/v1/instructor/lessons/{id}/quiz/draft` |
| `assignment` | Assignments, submissions and grading | `/api/v1/me/lessons/{id}/assignment`, `/api/v1/instructor/lessons/{id}/assignment`, `/api/v1/instructor/submissions` |
| `live` | Scheduled live classes, join-to-get-link attendance, reminders and a private ICS calendar feed | `/api/v1/instructor/courses/{slug}/live-sessions`, `/api/v1/me/live-sessions`, `/api/v1/me/calendar-token`, `/api/v1/calendar/{token}.ics` (public) |
| `instructor` | An instructor's own courses, and the admin review that publishes them | `/api/v1/instructor`, `/api/v1/admin/course-reviews` |
| `survey` | One feedback survey per course with a built-in NPS question; learners are asked once at half way or completion | `/api/v1/instructor/courses/{slug}/survey`, `/api/v1/me/courses/{slug}/survey` |
| `reminder` | Nudges to return to an unfinished course | `/api/v1/me/reminders` |
| `payout` | Instructor earnings from sales of courses they own, payout requests and admin review, per-course revenue share | `/api/v1/instructor/earnings`, `/api/v1/instructor/payouts`, `/api/v1/admin/payouts`, `/api/v1/admin/courses/{slug}/revenue-share` |
| `privacy` | Personal data export and self-service account deletion | `/api/v1/me/data-export`, `/api/v1/me/account/deletion` |
| `chat` | Direct messages, course channels, private groups (owner/admins/invites), support chat; REST plus STOMP over WebSocket | `/api/v1/me/chat/**`, `/api/v1/admin/chat/**` (ADMIN), WebSocket `/ws/chat` |
| `common` | `ApiResponse`, shared exceptions + `DomainExceptionHandler`, `SecurityUtils`, `DisplayNames`, `cluster/ClusterMessageBus` (Postgres LISTEN/NOTIFY between instances), `ratelimit/SharedRateLimiter` (rate limits shared by every instance), `email/outbox` (queued email with retries; `/api/v1/admin/emails`, ADMIN) | — |
| `config` | Demo data seeder, domain config properties | — |

## Gotchas

- **Security matcher order matters** (`auth/config/SecurityConfig.java`). `POST/PUT/PATCH/DELETE /api/v1/courses/**` are ADMIN-only, so learner write endpoints live under `/api/v1/me/**`. Admin-only curriculum and review moderation endpoints sit under `/api/v1/courses/**` so they inherit that rule.
- **User vs Student**: `users` (UUID) is the auth identity. `students` (int id) owns enrollments, progress, reviews and wishlist. They are linked by `students.user_id`. Resolve the current learner through `LearnerAccountService.currentStudent(email)`, which lazily creates and links the student row.
- **JWT principal** is a Spring `UserDetails` whose username is the user's email.
- **Denormalized counters** are maintained in the service layer. Update them whenever related data changes:
  - `courses`: `total_students`, `revenue`, `rating`, `total_lessons`, `total_hours`
  - `course_monthly_metrics`
  - `students.total_spent`
  - Reuse `EnrollmentService.create/delete` instead of re-implementing enrollment side effects.
- **Certificates are permanent**: issue them through `CertificateService` wherever `student_courses.completed` can flip to true (lesson completion and curriculum edits). They are never revoked when a course re-opens. Name, title and instructor are copied onto the row at issue, so read those columns, not `student` or `course`. PDFs (`CertificatePdfRenderer`) shape Khmer with Java2D and draw it as outlines (`CertificateTextOutliner`), because PDFBox can't shape it. That needs fontconfig and freetype in the image. Other scripts missing from the fonts, such as Chinese, get a clear error and print the web page instead.
- **Leaderboard XP is derived, not stored** (`LeaderboardServiceImpl`): 10 per lesson, 20 per quiz passed, 100 per certificate, since Monday or the 1st (UTC). Rankings are cached in memory for a minute per instance. Entries show only a shortened name and avatar; learners can hide through `learner_goals.leaderboard_visible`.
- **Achievements and streaks are derived, not stored** (`LearnerStatsService`, `Achievement` enum). Streak days come from `lesson_progress.completed_at` in the caller's `timeZone`, so un-completing a lesson also removes that day's activity.
- **Payments**: enrollment for paid courses happens only in `OrderService.applyPaymentEvent`, after the gateway verifies the webhook. Keep provider calls outside transactions (`CheckoutFacade`). The `fake` gateway lets anyone with the webhook secret mark orders paid; never enable it in production.
- **Subscriptions** don't change access checks: a subscriber enrolls through `POST /api/v1/me/subscription/enrollments`, which makes a normal free enrollment recorded in `subscription_enrollments`, and ending the subscription removes exactly those. Period payments have `SUB-` numbers; the order webhook hands them to `SubscriptionPaymentHandler` through the `PaymentEventHandler` port, so they use the same provider. A card charge that fails throws, so run it in its own transaction (`SubscriptionFacadeImpl`). Subscription payments are not refundable through admin order refunds, and coupons don't apply to them.
- **Sale prices**: `courses.price` is always the regular price and a sale is never written to it. Use `Course.currentPrice()` for anything a learner sees or pays. Admin course responses keep the regular price, because the edit form saves it back. Catalog sorting by price uses the regular price.
- **Cart**: each course keeps its own `Order`, and an `OrderGroup` ties them to one payment. Webhooks may carry a `GRP-` number instead of an order number. Grouped orders are cancelled together, and a coupon applies to one course in the cart (`CouponService.chooseCourse`).
- **Coding exercises**: learners' code only ever runs in the external sandbox behind `CodeRunner` (Judge0), never in this JVM, and with no transaction open. Hidden tests' inputs, expected outputs and the program's output or stderr on them are never returned, because a program could print its input. A CODE lesson with an exercise can only be completed by passing it (`LessonProgressServiceImpl.requirePassedExercise`).
- **Quizzes**: answers are graded on the server and correct options never reach learners before they pass. A QUIZ lesson with questions can only be completed by passing it; one without questions behaves like any other lesson.
- **Coupons**: price orders only through `CouponService.applyToOrder`, which locks the coupon inside the order's transaction. `Order.amount` is what the learner pays, `listAmount` the price before discount. Orders that reach zero settle without a provider.
- **Notifications**: call `NotificationService` inside the business transaction, so the row commits or rolls back with the change. Pushes happen after commit on the dispatcher's own threads. Open streams are held in memory per instance, so a push only reaches clients on the same server; the REST feed is always complete.
- **File uploads**: browsers PUT straight to storage with a presigned URL (`FileService`), into `uploads/`. `completeUpload` checks the size and first bytes before moving a file to `public/` or `private/`, so never presign a final key. Lesson files stay private: `lessons.content_url` holds a `storage://` reference and `CurriculumAssembler` signs it only for unlocked lessons. Never write a signed URL to the database; route lesson URLs through `FileService.toStoredUrl`. SVG stays disallowed because it can run scripts. Keep storage calls outside transactions.
- **Video streams**: `VideoTranscodeJob` finds VIDEO lessons whose `content_url` differs from `video_source_ref` and transcodes them with FFmpeg into `private/hls/{lessonId}/{jobId}/`, outside transactions. The playlist stays private: `VideoServiceImpl.playlist` signs every segment per request, so only viewers who can watch the lesson get them. Caption files must come from the caller's own `LESSON_CAPTION` upload (`FileService.requireOwned`).
- **Member cards**: change a balance only through `MemberCardServiceImpl.record`, under a lock on the card row, so every change has a ledger row. Keep `charge` and `settle` in one transaction (`OrderService.payWithMemberCard`), with the learner row locked first so parallel checkouts can't both charge. Orders paid this way have provider `member_card` and refund to the card without a gateway. Admins can't approve, create, change, adjust or delete their own card. Only a card with no ledger rows can be deleted; a used card is suspended, because the ledger is the money record.
- **Web Push**: `WebPushNotifier` listens to `NotificationsCreated` after commit, like Telegram, so every notification is pushed without extra code. `WebPushCrypto` encrypts with the JDK (RFC 8291) and `WebPushClient` signs VAPID with JJWT; no push library. The server posts to browser-supplied URLs, so only https endpoints on `app.push.allowed-hosts` are accepted. Expired subscriptions (404/410) are deleted.
- **Telegram**: `TelegramNotifier` listens to `NotificationsCreated`, so anything sent through `NotificationService` reaches connected chats without extra code. Bot replies must only use the account connected to the chat, and every dynamic value must go through `TelegramMessages.escape`. The bot token is part of Telegram URLs, so never log a Telegram client exception's cause.
- **Never expose learner PII** (email, total spent) to non-admins. The `enrolledStudentList` field on course detail is admin-only.
- **Migrations**: check the highest `V####` in `src/main/resources/db/migration/` before adding one. `V0013`, `V0017` and `V0036` seed sample data. Flyway runs each once, so add new seed data in a new migration and never edit an applied one.
- **Study assistant**: only `ClaudeGateway` calls the Anthropic SDK, on the beta endpoint with server-side refusal fallbacks (`fallbacksDefault()`), and never inside a transaction. The system prompt holds the lesson's whole study text (`lesson_ai_sources`) and is prompt-cached, so keep it stable per lesson; it must never contain learner names, emails or quiz answers. Answers stream on the service's own executor; usage counts toward `app.assistant.daily-token-limit`.
- **Email outbox** (`common/email/outbox`): every email goes through `EmailSender`, which saves it to `email_outbox` (in the caller's transaction when there is one) and delivers it after commit through the `EmailTransport` (SMTP, or nothing when mail is off). Failures are retried after `app.mail.outbox.retry-delays`, then marked FAILED; admins list and resend them at `/api/v1/admin/emails`. Call `send` inside the business transaction, never from an after-commit callback: the outbox already waits for the commit, and a row written after commit can be lost. Status changes after delivery run in their own `REQUIRES_NEW` transactions for the same reason. Give emails holding a code or link an `expiresAt`, so they're dropped instead of sent late. Bodies are cleared once an email is sent or expired; `last_error` is only an exception class, never the provider's message. Tests swap the transport for `RecordingEmailSender`, so emails are still recorded right after commit.
- **Rate limits** go through `SharedRateLimiter` (`common/ratelimit`): token buckets in the UNLOGGED `rate_limit_buckets` table, refilled and spent in one atomic upsert, so every instance counts the same requests. Keys are stored as SHA-256 hashes, never raw addresses or user ids. If the database fails it limits in memory on that instance instead of letting everything through. New limits call `tryConsume(key, capacity, period)` with a per-feature prefix (`auth|`, `chat|`, `assistant|`) rather than keeping buckets of their own, and check `RateLimitProperties.enabled()` first. `AuthMaintenanceJob` deletes buckets idle for `app.rate-limit.idle-retention`, which must stay longer than every limit's period.
- **Tests**: `IntegrationTestBase` is shared by every module but lives in `src/test/java/com/course_aura_hub/auth/`. It turns rate limiting off, never reads a developer's `.env` (it points `APP_ENV_FILE` at nothing, because `.env` could switch on demo data, which empties every table), stops the outbox's background polling (call `EmailOutboxService.deliverDue()` instead) and shuts servers down immediately. Each distinct set of test properties starts another Spring context, so reuse `@FakePayments` for payment tests instead of a per-class `@TestPropertySource`.

- **Course access**: decide who manages a course with `CourseAccess` (`@courseAccess` in `@PreAuthorize`), not `isAdmin`: instructors manage only courses with their `owner_id`. Courses without an owner are admin-managed. Only admin approval publishes an instructor's course, so never let the instructor routes set a status. Instructors must never see learner emails or spending.
- **Live sessions**: learners never get `meeting_url` from a listing, only from `join`, which records attendance; calendar events link to the app, not the meeting. Calendar feeds are public URLs authorised by a token stored only as a `TokenHasher` hash.
- **Private file references**: any endpoint that stores a `storage://` value from a caller must call `FileService.requireOwned` first (`CourseAccess.requireUsableFile` for lessons). Stored references get signed links, so skipping this lets someone read another person's private file.
- **Referral rewards**: a referral qualifies on the referee's first paid order (`OrderPaid`) and is undone by its refund (`OrderRefunded`). `ReferralRewardJob` credits the referrer through `MemberCardService.creditTopUp` with reference `REFERRAL-{id}` only after `app.referrals.hold-days`, so a refund never has to take money back. Referrers without a member card stay qualified until they have one.
- **Top-up requests**: a request moves no money. Approval credits the card through `MemberCardService.creditTopUp`, with `TOPUP-{id}` as the ledger reference.
- **Lesson completion event**: `LessonProgressServiceImpl` publishes `LessonCompleted` (with done and total lessons) inside the completing transaction. Surveys listen to it and record each prompt in `survey_prompts`, so a learner is asked once. Survey results are aggregates only; never return a response with who gave it.
- **Required assignments**: a lesson with a required assignment can only be completed by a passing grade, which `AssignmentService.grade` applies through `LessonProgressService.completeForStudent`.
- **Instructor earnings** come from `OrderPaid` and `OrderRefunded`, which `OrderServiceImpl` publishes inside the payment and refund transactions; `EarningServiceImpl` listens to them. Only courses with an `owner_id` earn. A refund before the money is claimed reverses the sale; after that it adds a negative `REFUND` row that comes off the next payout, so never edit a claimed or paid earning. A payout claims every available row under a row lock, and only one payout per instructor can be open.
- **Account deletion** (`AccountPrivacyServiceImpl`) anonymizes instead of deleting rows: orders, member card ledgers and certificates are kept under "Deleted learner". When you add a table holding personal data, add it to both the export queries and the deletion steps.
- **Catalog events** (`POST /api/v1/events`) are public, CSRF-exempt and not audited. They store only an HMAC of the user id, the browser's random id or the address (`app.analytics.visitor-salt`), never the raw value, and are rate-limited per address in `CatalogAnalyticsServiceImpl`.
- **Logging**: the console stays human-readable; `logs/course-aura-hub.log` is Logstash JSON and Alloy ships it to Loki (`docs/logging.md`). `RequestLoggingFilter` logs method, path, status and duration and sets the `requestId` MDC value. Never add query strings, headers, cookies or bodies to it. `docker compose -f infrastructure/docker-compose.yaml down -v` also deletes Postgres data.
- **Chat access is live, never cached** (`ChatEligibility`): an eligible course member is an enabled account enrolled in the course, or its staff (the owner, or any admin for an owner-less course). Refunds and unenrollment publish no event, so every chat call re-checks it; `ChatMaintenanceJob` hourly takes group members who lost access out (`left_reason = INELIGIBLE`) and hands ownership on. Direct conversations and private groups are invisible to staff and admins by role (404); the only way in is a report, through `/api/v1/admin/chat/reports/{id}/context`, which writes an admin audit row. Learners see other learners only as `DisplayNames.shortName` ("Jane L.").
- **Chat locking**: membership changes lock the conversation row (`findByIdForUpdate`) before participant rows, and a send locks it `for no key update` first (`ChatAccess.requireWritable`). Keep that order in new code, or sends and removals deadlock. A group has one active OWNER (partial unique index), so demote and flush before promoting. Read cursors only move forward (`greatest`), and `client_message_id` makes sends idempotent per sender.
- **Chat deletes**: *unsend* (`DELETE /me/chat/messages/{id}`, sender only, within `app.chat.delete-window`) blanks the message for everyone; *delete for me* adds a row to `chat_message_hidden_for` and changes only that user's view. Anything that lists or counts messages for a person (history pages, unread counts, the list preview) must leave those rows out, as the `*Visible*` queries in `ChatMessageRepository` and `ChatViews` do. Replies point at a message in the same conversation (`reply_to_message_id`); a quote of an unsent or hidden message shows only its placeholder text.
- **Chat message extras**:
  - **Edits:** sender only, text messages only, within `app.chat.edit-window`. Every earlier version goes into `chat_message_edits`, which admins see in a report's context.
  - **Pins:** at most `app.chat.max-pins` per conversation. Who may pin is `ChatAccess.canPin`: either side of a direct or support chat, a group's owner and admins, course staff in the course chat.
  - **Pinned conversations:** per person, at most `max-pinned-conversations`, and they come first on the list's first page only.
  - **Search** (`ChatSearchServiceImpl`) uses a `pg_trgm` index with `ILIKE`, because Khmer has no spaces for word search. Escape `%`/`_` (`escapeLike`), and keep its scope to the same eligible, visible messages as the list.
  - **Mentions** keep only people who can read the conversation and notify `CHAT_MENTION` even when the chat is muted.
  - **Answers:** one per question (`chat_answers`); course chats and groups only.
  - **Voice messages** are one audio attachment (`AUDIO_WEBM`/`OGG`/`MP4`, `duration_ms` at most 5 minutes) with the preview "Voice message".
  - **Forwarding** (`POST /me/chat/messages/{id}/forward`, up to 5 targets) goes through the normal send for each target. A file can go with only one message (`uq_chat_attachment_file`), so forwarded files are new copies (`FileService.copyForChat`). `forwarded_from_sender_id` names the first author and is cleared on account erasure.
- **Chat live events** (`ChatDispatcher`) carry ids only: after commit each instance works out, for the users connected to it, who may see the event, and the signal is relayed to the other instances over `ClusterMessageBus` (channel `course_aura_chat`, shared with notifications). Browsers connect straight to the backend with a 60-second single-use ticket (`TokenPurpose.CHAT_SOCKET`), not cookies; the handshake checks the Origin against `app.cors.allowed-origins`, and sessions close after `app.chat.socket-session-lifetime`.

## Roadmap (not yet built)

1. A real payment provider behind `PaymentGateway`; only the dev-only `fake` gateway exists, so paid checkout is off by default.
2. Public instructor profile pages.
3. Recommendations by tags and category.
