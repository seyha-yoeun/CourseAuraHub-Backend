# Backend roadmap: TODO

Ideas for making Course Aura Hub ready for real users, from a review of the backend on 2026-12-02.
**No real payments yet:** every money feature here runs on the fake provider (`app.payment.provider=fake`).

**Size:** S = a day or two · M = about a week · L = several weeks.
**Priority:** P0 = before real users · P1 = soon after launch · P2 = when there's time.

Already built (don't redo): drip and sequential lessons, prerequisites, gifts and access codes, recommendations,
streaks and achievements, XP leaderboards, weekly goals, certificates with Open Badges and LinkedIn, learning paths,
subscriptions, member cards, referrals, organizations with seats, live classes, quizzes, coding exercises, assignments,
lesson Q&A, notes, surveys, reminders, AI assistant, HLS video with captions, chat, privacy export and deletion.

---

## 1. Production readiness (P0)

- [x] **Shared rate limits across servers** (M, P0) — done in `feat/shared-rate-limits`
  `auth/config/RateLimitingFilter.java` keeps buckets in memory on each server, so 3 servers allow 3× the login attempts.
  Store the buckets in Postgres (bucket4j's JDBC proxy manager) so every server counts the same attempts.
- [x] **Email outbox with retries** (M, P0) — done in `feat/email-outbox`
  `common/email/SmtpEmailSender.java` logs and drops an email when SMTP fails, verification and password resets included.
  Save each email to an `email_outbox` table in the same transaction, and send it from a job that retries with
  growing delays. Mark it failed after N tries and show failures to admins.
- [x] **Health checks and metrics** (S, P0) — done in `feat/health-metrics`
  Add Spring Boot Actuator:
  - liveness and readiness checks (database, object storage, SMTP)
  - Prometheus metrics
  - a `HEALTHCHECK` in the `Dockerfile`

  Expose these on a separate management port and keep that port off the public security chain.
- [ ] **Tracing** (S, P1)
  Send OpenTelemetry traces to the Alloy collector already in `infrastructure/observability`, and link them to request
  ids in the logs.
- [x] **Scan uploads for malware** (M, P0) — done in `feat/upload-scanning` (ClamAV; videos over 25 MB skipped)
  ClamAV container: a file only reaches READY after a clean scan. This covers chat files, assignment submissions and
  top-up receipts. Infected files are deleted and the uploader is told.
- [x] **Timeouts and circuit breakers for outside services** (S, P0) — done in `feat/outbound-timeouts` (in-house breaker, no Resilience4j)
  Resilience4j around S3, SMTP, Judge0, Anthropic and Telegram, so one slow service can't use up all the request threads.
- [x] **Idempotency keys for money actions** (S, P0) — done in `feat/idempotency-keys` (13 endpoints, matching the frontend)
  An `Idempotency-Key` header on checkout, top-up, refund request and payout request; a repeated request returns the
  first result. Check what `orders` already does first.
- [x] **Fail fast on unsafe production config** (S, P0) — done in `feat/production-config-check` (APP_ENVIRONMENT=production)
  The app has no Spring profiles, so add a setting such as `app.environment=production`. When it's set, refuse to
  start if any of these hold:
  - the JWT secret is missing or weak
  - demo data is on
  - the fake payment provider is on without an explicit flag
  - Swagger is public
  - CORS allows `*`
- [ ] **Caching** (M, P1)
  Caffeine for the catalog, categories, platform settings and public course pages. Each server's cache is cleared
  through `ClusterMessageBus`, as chat events already are.
- [ ] **Security checks in CI** (S, P1)
  Dependabot, OWASP dependency-check or `mvn versions`, a Trivy scan of the Docker image, and a gitleaks secret scan.
- [ ] **Data retention jobs** (S, P1)
  Delete or anonymize old rows after a set time: notifications (e.g. 12 months), auth audit events, chat presence,
  expired one-time tokens, failed uploads. The periods are configurable.
- [x] **Admin page for scheduled jobs** (S, P2) — done as the admin System status page (`feat/admin-system-status`); "run now" left for later
  For each scheduled job: last run, how long it took, its last error, and a "run now" button (only with the cluster
  lock held).

## 2. Payments without real money (P0/P1)

- [x] **Realistic payment sandbox** (M, P0) — done in `feat/payment-sandbox` (+ `feat/fe-payment-sandbox`); unfinished sandbox payments expire after 30 minutes
  Turn `order/payment/FakePaymentGateway.java` into a simulated hosted checkout:
  - choose success, declined, pending or expired
  - a delayed, signed webhook confirms the payment
  - an admin "replay webhook" button

  This tests pending orders, duplicate webhooks and refunds before a real provider exists.
- [x] **Checkout expiry** (S, P1) — done in `feat/checkout-expiry` (+ `feat/fe-checkout-expiry`); `PAYMENT_CHECKOUT_EXPIRY`, 30 minutes by default
  Orders left pending for N minutes expire, release any reserved coupon, and tell the learner.
- [x] **Abandoned cart reminders** (S, P1) — done in `feat/abandoned-cart-reminders`; checked hourly, after 24 hours untouched, at most weekly (`CART_REMINDER_IDLE_AFTER`, `CART_REMINDER_REPEAT`)
  Items left in the cart for 24 hours get one email or push, at most once a week.
- [x] **Price-drop alerts for the wishlist** (S, P1) — done in `feat/price-drop-alerts`; checked every 5 minutes (`WISHLIST_PRICE_ALERT_INTERVAL`), learners opt out with `/api/v1/me/price-alerts`
  When a sale starts on a wishlisted course, tell the people who saved it.
- [ ] **Course bundles** (M, P1)
  A fixed set of courses at a bundle price (learning paths only add up their courses' prices). Refunds are split
  across the courses.
- [ ] **Instructor coupons** (M, P1)
  Instructors make codes for their own courses, within admin limits (maximum discount, dates, usage cap). Earnings use
  the discounted price.
- [ ] **Free trial on subscription plans** (S, P1)
  N days free, ending in either an automatic renewal or expiry, with a reminder 2 days before.
- [ ] **Pricing tiers** (M, P2)
  One course with tiers such as "Standard" and "With mentoring", where the higher tier unlocks assignments being graded
  or office hours.
- [ ] **Installment plans, simulated** (M, P2)
  Pay a course in 2–3 parts; access pauses if a part is late.
- [ ] **Show prices in riel** (S, P2)
  Show prices in KHR next to USD using an exchange rate the admin sets; charges stay in one currency.
- [ ] **Invoices for organizations** (M, P2)
  "Pay later" for buying seats: an invoice with a due date, PDF and reminders, which an admin marks paid.
- [ ] **Partner affiliate links** (M, P2)
  Outside partners (not only users) get tracked links and a commission ledger, paid through the existing payouts.
- [ ] **Later: real providers**
  ABA PayWay and Bakong KHQR behind the same `PaymentGateway` interface. Only once the sandbox flows are proven.

## 3. Accounts and security

- [x] **Signed-in devices and sign out everywhere** (S, P0) — done in `feat/signed-in-devices` (+ `feat/fe-signed-in-devices`); city needs a GeoLite2 database (`GEOIP_DATABASE_PATH`)
  List the `refresh_sessions` rows (device, browser, city from IP, last used), revoke one or all others, and send an
  email or push when a new device signs in.
- [ ] **Passkeys (WebAuthn)** (M, P1)
  Sign in with fingerprint, face or a security key, next to the existing TOTP two-factor.
- [ ] **Sign in with Telegram** (M, P1)
  Telegram is widely used in Cambodia and the bot already exists; verify the login widget's hash.
- [ ] **Phone number sign-in with SMS codes** (M, P2)
  Through a sandbox SMS provider first, with rate limits and a cap per phone number.
- [ ] **Admin "view as this user"** (M, P1)
  Read-only by default, time-limited, always written to `admin_audit_events`, and shown to the user afterwards.
- [ ] **Account recovery without the email** (S, P2)
  A backup email, or a support-checked recovery request.
- [ ] **Consent records** (S, P2)
  Record when someone agreed to marketing email and to the terms, and which version of the terms.

## 4. Learning experience

- [x] **Improve recommendations** (M, P1) — done in `feat/improve-recommendations` (+ `feat/fe-improve-recommendations`); nightly ranking at 02:15 (`RECOMMENDATIONS_PRECOMPUTE_CRON`)
  The `recommendation` module exists. Add:
  - "because you finished X"
  - skipping courses whose prerequisites aren't met
  - mixing in trending courses for new users
  - a nightly precompute
- [x] **Practice mode for quizzes** (S, P1) — done in `feat/quiz-practice` (+ `feat/fe-quiz-practice`); per quiz: off, after passing (default) or always
  Unlimited ungraded attempts, with questions drawn at random from a pool.
- [ ] **Review my mistakes** (M, P1)
  A deck of every quiz question I got wrong, brought back with spaced repetition until I get it right.
- [ ] **Flashcards** (M, P1)
  Decks per lesson, made by the instructor or drafted by the AI assistant; spaced-repetition scheduling (SM-2).
- [ ] **Study planner** (M, P1)
  Pick a finish date, and the system plans lessons per week, fills in weekly goals and sends reminders. When you fall
  behind it plans again.
- [x] **Streak freeze** (S, P2) — done in `feat/streak-freeze` (+ `feat/fe-streak-freeze`); derived from study days, one missed day per Monday–Sunday week; `freezeAvailable` and `frozenDays` on the dashboard streak
  Streaks exist; add one freeze per week that saves a streak on a missed day.
- [x] **Search inside a course's transcripts** (M, P1) — done in `feat/transcript-search` (+ `feat/fe-transcript-search`); `GET /api/v1/me/courses/{slug}/transcript-search`, matches by word in English and Khmer
  "Where does the instructor explain recursion?" returns lessons and the time in the video, using the WebVTT
  transcripts already stored.
- [ ] **Video chapters** (S, P1)
  Timestamped chapters per lesson; drafts generated from the transcript by the AI assistant.
- [ ] **Final exams** (M, P2)
  One attempt, a timer, random question order, a log of tab switches, and a pass mark the certificate needs.
- [ ] **Certificates with distinction** (S, P2)
  "With distinction" when quiz and assignment scores pass a threshold.
- [ ] **Skills** (M, P2)
  Tag courses and lessons with skills, build a skills profile per learner, and award skill badges for learning paths.
- [ ] **Public learner portfolio (opt-in)** (M, P2)
  Certificates, badges, finished courses and showcase projects on one shareable page.
- [x] **Rate a lesson** (S, P1) — done in `feat/lesson-ratings`; `/api/v1/me/lessons/{id}/rating`, report at `/api/v1/instructor/courses/{slug}/lesson-ratings` (flagged from 3 ratings under 70% helpful)
  Thumbs up or down with an optional reason; instructors see which lessons are poorly rated.
- [ ] **Offline download tokens** (M, P2)
  For a future mobile app: signed, expiring download licences per device, with a device limit.

## 5. Assignments and grading

- [x] **Rubrics** (M, P1) — done in `feat/assignment-rubrics` (+ `feat/fe-assignment-rubrics`); `rubric` on the assignment, `rubricScores` when grading
  Criteria with points; graders score each one, and learners see the breakdown.
- [ ] **Peer review** (L, P2)
  Each submission gets N anonymous reviews from other learners using the rubric; the instructor can override.
- [ ] **Group assignments** (L, P2)
  Teams submit together, with a team chat (reuse chat groups).
- [ ] **AI feedback drafts** (M, P2)
  The assistant drafts feedback on a submission; the instructor edits and sends it, never sent automatically.
- [x] **Gradebook export** (S, P1) — done in `feat/gradebook-export` (+ `feat/fe-gradebook-export`); `/api/v1/instructor/courses/{slug}/exports/gradebook.csv`
  A CSV per course: each learner's quiz, assignment and code scores, progress and completion date.

## 6. Instructor tools

- [ ] **Co-instructors and teaching assistants** (L, P1)
  Roles per course: a TA can answer Q&A, grade and moderate the course chat, but not edit content or see earnings.
- [x] **Messages to learner segments** (M, P1) — done in `feat/segment-messages` (+ `feat/fe-segment-messages`); `audience` on announcements (`inactive`, `not_started`, `stuck`, `finished_no_review`), size preview at `/announcements/audience`; emails already carry an unsubscribe link
  Segments such as "inactive for 14 days", "stuck on lesson X" or "finished but didn't review" get a scheduled
  announcement or email, with an unsubscribe link.
- [x] **Scheduled announcements** (S, P1) — done in `feat/scheduled-announcements`; `draft`/`publishAt` on create, `PATCH` and `/publish` on `/api/v1/instructor/courses/{slug}/announcements/{id}`, sent within a minute (`ANNOUNCEMENTS_PUBLISH_INTERVAL`)
  Announcements exist; add publish-at times and a draft state.
- [x] **Video drop-off analytics** (M, P1) — done in `feat/video-drop-off` (+ `feat/fe-video-drop-off`); `GET /api/v1/instructor/courses/{slug}/lessons/{lessonId}/drop-off`, opened from the lesson funnel in course analytics
  Where learners stop watching each video, built from `lesson_watch_positions`.
- [ ] **Import and duplicate a curriculum** (M, P1)
  Import sections and lessons from JSON or CSV, and copy a course as a template.
- [ ] **Shared question bank** (M, P2)
  Questions reused across quizzes, with tags and difficulty.
- [ ] **One-to-one office hours** (M, P2)
  Instructors publish slots, learners book one; the calendar feed and reminders already exist.
- [ ] **Landing page A/B tests** (M, P2)
  Two titles or thumbnails per course, split by visitor, with enrollment conversion measured using the catalog events.
- [ ] **Instructor verification** (S, P2)
  A "verified" badge after an admin checks identity and expertise.

## 7. Organizations (B2B)

- [x] **Assigned training with due dates** (M, P1) — done in `feat/assigned-training` (+ `feat/fe-assigned-training`); managers set, move or remove a deadline on an assigned seat; one reminder 3 days before and one after (`TRAINING_REMINDER_BEFORE`), an overdue report for managers and a "due" list in My learning
- [x] **Org analytics and exports** (M, P1) — done in `feat/org-analytics` (+ `feat/fe-org-analytics`); totals and per-course figures at `/api/v1/me/organizations/{slug}/analytics`, one row per member and course in `/exports/training.csv`. Per organization for now: grouping by team comes with "Teams inside an organization"
- [x] **Teams inside an organization** (M, P1) — done in `feat/organization-teams` (+ `feat/fe-organization-teams`); `/api/v1/me/organizations/{slug}/teams`, assign a course to a whole team, `teamId` on the analytics and the training CSV
- [ ] **Single sign-on per organization** (L, P2)
  OIDC first, then SAML; SCIM to create and remove users.
- [ ] **Org branding** (M, P2)
  Logo, colours and a custom subdomain per organization.
- [ ] **API keys and outgoing webhooks** (L, P2)
  Events such as `enrollment.completed` and `certificate.issued`, signed, with retries.
- [ ] **LTI 1.3** (L, P2)
  So schools can put courses inside Moodle or Canvas.
- [ ] **SCORM and xAPI** (L, P2)
  Import SCORM packages and send xAPI statements.

## 8. Community and engagement

- [ ] **Course forums** (M, P1)
  Topics per course beyond single-lesson Q&A, with upvotes, accepted answers and instructor badges.
- [ ] **Polls** (S, P1)
  In chat groups, course channels and announcements.
- [ ] **Monthly learning challenges** (M, P2)
  "Finish 10 lessons in December", with a badge, a challenge leaderboard and team challenges.
- [x] **Follow an instructor** (S, P1) — done in `feat/follow-instructor` (+ `feat/fe-follow-instructor`); `/api/v1/me/following/{handle}`, public count at `/api/v1/instructors/{handle}/followers`
  Followers are told when the instructor publishes a course or schedules a live class.
- [ ] **Waitlist for upcoming courses** (S, P1)
  "Notify me" on a course that isn't open yet, plus early-bird access when it opens.
- [ ] **Project showcase** (M, P2)
  Learners post projects from a course; others like and comment, with moderation through `content_reports`.
- [ ] **Mentorship** (L, P2)
  Graduates volunteer as mentors and are matched to learners by course and skill, using chat for conversations.

## 9. Trust, safety and moderation

- [ ] **Automatic spam and abuse filter** (M, P1)
  Khmer and English word lists, link spam and posting-rate checks on reviews, Q&A, chat and showcase posts. Suspicious
  posts are held for review.
- [ ] **Limits for new accounts** (S, P1)
  For a new account's first day: fewer chat direct messages, links and reviews.
- [ ] **Review-bombing detection** (S, P2)
  Flag a course that suddenly gets many low ratings from new accounts.
- [ ] **Refund abuse signals** (S, P2)
  Refund rate per user and per course, shown on refund requests.
- [ ] **Video watermark** (M, P2)
  The learner's email faintly over the video (a per-session overlay), to discourage screen-recording piracy.

## 10. Search, language and content

- [x] **Emails and notifications in Khmer** (M, P0) — done in `feat/khmer-emails` (+ `feat/fe-khmer-emails`); Telegram bot command replies are still English
  A language setting per user; translated email templates and notification text. Everything the backend sends is
  English today.
- [ ] **Course details in two languages** (M, P1)
  Title, subtitle and description in English and Khmer, served by the `Accept-Language` header.
- [ ] **Search suggestions and typo tolerance** (M, P1)
  Autocomplete from course titles, instructors and categories using `pg_trgm` similarity.
- [ ] **Searches with no results** (S, P1)
  Log queries that find nothing, so admins see what courses learners want.
- [ ] **Image resizing** (M, P1)
  Thumbnails and cover images resized to standard sizes in WebP after upload, served through a CDN-friendly URL.
- [ ] **Translate captions to Khmer automatically** (M, P2)
  The AI assistant drafts Khmer captions from the English WebVTT; the instructor checks them before they go live.

## 11. Analytics

- [ ] **Subscription revenue metrics** (M, P1)
  Monthly recurring revenue (MRR), churn, trial conversion and lifetime value, from subscriptions and payments
  (fake money for now).
- [ ] **Instructor comparison analytics** (S, P2)
  Completion rate, rating and refund rate against the platform average.
- [ ] **Event outbox** (L, P2)
  Domain events written in the same transaction and published reliably. Outgoing webhooks, analytics and search
  indexing would all use it.

---

## Suggested order

1. Production readiness: shared rate limits → email outbox → health checks → upload scanning → timeouts → idempotency
   → production config check.
2. Payment sandbox and checkout expiry.
3. Signed-in devices, then Khmer emails.
4. Learning: improved recommendations, practice mode, rubrics, gradebook export.
5. Instructor tools: TAs and segment messages; organizations: assigned training and reports.
6. Everything else by priority.
