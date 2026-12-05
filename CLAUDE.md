# FIS — Ordering System (OS)

## 1. Project Introduction

**Custom website development ordering platform** for small and medium-sized businesses, built by a professional outsource software team.

## 2. Overview

The FIS project aims to build a web platform that allows customers to easily order and track their entire website development process — from initial idea to finished product — through a transparent, systematic workflow.

## 3. Order Process

1. **Requirements gathering** — The customer describes their needs, goals, and desired website features.
2. **Confirmation & Sign-off** — The customer approves the requirements, scope and price, then signs the contract before work begins (stage `CONFIRM`, formerly `SIGN_OFF`, see §7).
3. **Design & Development & Deployment** — The team designs the UI/UX, implements the solution, and deploys it in one unified phase.
4. **Handover** — The completed product is delivered along with documentation and usage guides.

## 4. Add-on Services

- **Hosting & Server** — Consulting and infrastructure support suited to the business's scale.
- **Maintenance & Technical Support** — Post-handover support to ensure continuous system operation.

## 5. Target Customers

Small and medium-sized enterprises (SMEs) that need to build or upgrade their online presence but do not have an internal technical team.


## 6. Project Structure

```
controller/   # REST controllers (@RestController)
service/      # Business logic interfaces + implementations
repository/   # Spring Data JPA repositories
entity/       # JPA entities (@Entity)
dto/          # Request/response DTOs
config/       # Spring configuration classes (Security, etc.)
exception/    # Custom exceptions + global error handler
```

## 7. Project Lifecycle — Business Rules

Specs live outside this repo: `../openapi.yaml` (API contract), `../database.md` (schema), `../system-designs/` (SD per epic), `../decisions.md` (settled decisions).

### 7.1 Current implementation (as of today)
- `Project.stage` (`ProjectStage`): `REQUIREMENTS` -> `CONFIRM` -> `BUILD` -> `HANDOVER` (progress 10/30/75/100). `SIGN_OFF` no longer exists (migration 037).
- `Project.step` (`ProjectStep`, nullable): all 10 values of 7.2 exist; each step knows its stage and allowed next steps (`ProjectStep.nextSteps()/canTransitionTo`). `price_confirmation_status` / `PriceConfirmationStatus` are removed.
- All step/stage moves go through `service/ProjectStateMachine` (`transition(...)` -> `INVALID_STEP`; `advanceStage(...)`: REQUIREMENTS -> CONFIRM/`CONFIRM_PRICE_ESTIMATING`, BUILD -> HANDOVER with step null, CONFIRM/HANDOVER -> `INVALID_STAGE_TRANSITION`). Never set `step` ad hoc in services.
- Price: `setPrice` only at `CONFIRM_PRICE_ESTIMATING|WAITING_CONFIRMATION|RE_ESTIMATE` (-> `WAITING_CONFIRMATION`); price-locked steps -> `PRICE_ALREADY_CONFIRMED`; other steps -> `INVALID_STEP`. Customer decision (`PriceDecision`) only at `WAITING_CONFIRMATION`: `CONFIRMED` -> deposit invoice + `CONFIRM_PRICE_CONFIRMED` -> `CONFIRM_CONTRACT_GENERATING` (same tx) and publishes `ContractGenerationRequestedEvent`; `RE_ESTIMATE` -> `CONFIRM_PRICE_RE_ESTIMATE`.
- `Project.status` (`ProjectStatus`): `ACTIVE`, `COMPLETED`, `CANCELLED`.
- **Invoice numbers (BUG-020)**: `INV-{year}-{%04d}` only via `service/InvoiceNumberAllocator.next()` (`InvoiceNumberAllocatorImpl`, `Propagation.MANDATORY`: joins the caller's tx; year from the injected `Clock`, Asia/Ho_Chi_Minh; sequence from `invoice_number_counters` native upsert `... ON CONFLICT (year) DO UPDATE ... RETURNING last_seq`, restarts per year, rollback releases the number). Never derive a number from `count()` (concurrent inserts collide on the unique key). Only caller today: `ProjectServiceImpl.createDepositInvoice`. `projects.code` (`generateProjectCode`) still uses `count()` (known race).
- **Development days (US-40)**: `SetPriceRequest.developmentDays` is required on every set/re-send; bound as `BigDecimal` so Jackson never truncates `5.5`/`5.0`; `service/DevelopmentDays.parse` (whole number, scale <= 0, 1..3650, else 400 `INVALID_DEVELOPMENT_DAYS`) runs first in `setPrice`, before the price checks/lookup/step guards; stored with the price in the same tx (re-estimate overwrites). `ProjectDetail.developmentDays` nullable (old rows null).
- **Contract data lock (US-40)**: `Project.isContractDataLocked()` = stage BUILD/HANDOVER or `ProjectStep.locksContractData()` (`CONFIRM_PRICE_CONFIRMED` + every `CONFIRM_CONTRACT_*`). Admin `PATCH /api/admin/projects/{id}` row-locks + refreshes the project, then `service/ContractDataLock.requireUnchanged` (after the currency check, before anything is applied) rejects the whole request with 400 `CONTRACT_DATA_LOCKED` if any contract field (entity incl. `entityUserPosition`, name, type, description, currentWebsiteUrl, styleDescription, expectedUsers, nda, features, featureSpecs, nonFunctional) differs from the stored value, compared in normalised form; equal values pass. Non-contract fields keep their rules. Price/days only via `PATCH .../price` (`PRICE_ALREADY_CONFIRMED`). `ProjectDetail.contractDataLocked`. Signer info (US-38) is not locked. When adding a contract field to the PATCH, add it to `ContractDataLock.changedFields`.
- `setPrice` validates the price (after the days) (rounded HALF_UP to 2 decimals): null / <= 0.00 -> 400 `PRICE_NOT_POSITIVE` (BUG-006), > 9999999999.99 (`DECIMAL(12,2)`) -> 400 `PRICE_OUT_OF_RANGE`; step/price unchanged on error. Existing rows are not migrated. `submitPriceDecision` takes a row lock via `entityManager.refresh(project, PESSIMISTIC_WRITE)`; a plain `findByIdForUpdate` is not enough there, because open-in-view and `@PreAuthorize` have already cached the entity, so its state would be stale.
- Error mapping (`GlobalExceptionHandler`): `AccessDeniedException` -> 403 `FORBIDDEN_ACCESS`; `HttpMessageNotReadableException` -> 400 `MALFORMED_REQUEST_BODY`; `MethodArgumentTypeMismatchException` -> 400 `INVALID_REQUEST_PARAMETER`; `HttpRequestMethodNotSupportedException` -> 405; `NoResourceFoundException` -> 404 `RESOURCE_NOT_FOUND`; `HttpMediaTypeNotSupportedException` -> 415 `UNSUPPORTED_MEDIA_TYPE`; `MaxUploadSizeExceededException` (multipart size limits, thrown before the controller) -> 400 `FILE_TOO_LARGE`; other `MultipartException` / `MissingServletRequestPartException` -> 400 `MALFORMED_REQUEST_BODY` (BUG-018); anything else -> 500. `POST /api/projects/{id}/references` has no `consumes` and an optional `files` part so no body / no part / only 0-byte parts reach the service -> 400 `NO_FILES_PROVIDED` (BUG-018/019); all parts are validated before any upload. `SecurityConfig` writes JSON 403 for URL-level role denials (`/api/admin/**`) and JSON 401 for unauthenticated requests.
- **Contract generation (US-20, refactored US-36)**: `ContractGenerationListener` (`@TransactionalEventListener(AFTER_COMMIT)`, synchronous) calls `ContractService.generate(projectId)`, a **facade with no tx** (`ContractServiceImpl`): (1) read-only precheck: `ACTIVE` else `PROJECT_NOT_ACTIVE`; step guard `ContractGenerationTx.isGeneratable(step, recordHasFile)` = `CONFIRM_PRICE_CONFIRMED|CONFIRM_CONTRACT_GENERATING`, or legacy `CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN` with no record / record without `file_key`, else `INVALID_STEP`; (2) `ContractRecordService.ensureFor(projectId)` (own `REQUIRES_NEW` tx, before any project lock): returns the project's single `contracts` record or creates it with a number from `contract_number_counters` (native upsert `... ON CONFLICT DO UPDATE ... RETURNING last_seq`), `ContractNumbering.format` = `FP-{year}-{%04d}` (year from the injected `Clock`, Asia/Ho_Chi_Minh, at record creation; sequence restarts per year; null `contractType` -> FIXED_PRICE, other types -> `INVALID_CONTRACT_TYPE`); a lost `uk_contracts_project` race re-reads the winner's record; (3) `ContractGenerationTx.generateLocked(projectId)` (separate bean `ContractGenerationTxImpl`, `REQUIRES_NEW`): `findById` + `entityManager.refresh(project, PESSIMISTIC_WRITE)` (fresh state under the lock, open-in-view safe), re-check ACTIVE + step (record refreshed too) -> `ContractPdfService.render` -> `StorageService.putBytes(StorageKeys.projectContract(projectId), pdf, "application/pdf")` = `project/{projectId}/contract/contract.pdf` (overwrite, private bucket) -> record `file_key`, `sign_date` (today VN), `generated_at` -> only when coming from PRICE_CONFIRMED/GENERATING: step `CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN` via `ProjectStateMachine` + in-app "Contract ready" notification (GENERAL) to the owner; legacy path keeps the step and sends no notification. `projects.contract_file_key` is **deprecated: never written or read** (column kept). Failures roll back only the generation tx: the step stays `CONFIRM_CONTRACT_GENERATING`, the record and number are kept and reused by the retry (`POST /api/admin/projects/{id}/contract/generate` -> `AdminController.generateContract` -> `ContractService.generate` + `getProjectById`; idempotent through the step guard). `ProjectDetail.contractAvailable` = record with `file_key`; `ProjectDetail.contract` (`ContractInfoResponse` `{number, type, signDate, signPlace, generatedAt, signerInfoSubmittedAt, signer}`, `signer` null until US-38-BE-2) is null until a record exists; storage keys are never exposed. Signing / identity verification code does not exist yet (US-21..US-23).
- **R2 storage, two buckets (US-35, SD-epic-3 §11)**: existing bucket `app.r2.bucket` (`R2_BUCKET`) holds avatars `users/avts/{id}.png` (public via `app.r2.public-url`/`R2_PUBLIC_URL`, `avatarUrl` unchanged) and legacy keys (`projects/{id}/references/…`, `contracts/{id}/contract.pdf`: not moved, not deleted, still readable through the API). New private bucket `app.r2.private-bucket` (`R2_PRIVATE_BUCKET`, required: `StorageBucketResolver` fails startup if blank or equal to `app.r2.bucket`) holds every key starting with `project/` (no public host, no presigned URLs; files are streamed by the API). `StorageBucketResolver.bucketFor(key)` is the only routing point; every `StorageServiceImpl` op uses it, callers never pass a bucket, no bucket column in the DB. `getPublicUrl` throws `IllegalArgumentException` for `project/` keys. `getObject`/`getObjectAsBase64`: `NoSuchKeyException` -> 404 `STORAGE_OBJECT_NOT_FOUND`; other S3 errors logged with the bucket name and rethrown (500).
- **Rule: every new project asset key comes from `service/StorageKeys`** (`projectReference(projectId, ext)` = `project/{projectId}/reference/{uuid}{ext}`, `projectContract(projectId)` = `project/{projectId}/contract/contract.pdf`, epic-4 `changeRequestAttachment(projectId, crId, ext)` = `project/{projectId}/change-requests/{crId}/attachments/{uuid}{ext}`, `changeRequestAppendix(projectId, crId)` = `.../change-requests/{crId}/appendix.pdf`; `extensionOf(filename)` keeps only a safe `.[A-Za-z0-9]{1,10}` extension). Reference uploads (create + `POST /api/projects/{id}/references`) use `uploadWithKey(file, StorageKeys.projectReference(...))`; `upload(file, folder)` must not be used for project assets. Never return a storage key or URL for a project asset.
- **Entity position (US-33)**: `ProjectEntityInfo.userPosition` (inside `projects.entity` JSON, no DDL; old rows -> null), API field `entityUserPosition` on create (multipart `data`), admin PATCH and `ProjectDetail`. `ProjectEntityFields.normalizeUserPosition`: trim, blank -> null, > 255 -> `FieldValidationException` = 400 `VALIDATION_ERROR` with `data.fieldErrors.entityUserPosition` (validated before anything is loaded/saved). PATCH: null = keep, blank = clear. Not the profile `displayTitle`. Request validation is manual (no `spring-boot-starter-validation`); new field errors should throw `FieldValidationException`.
- **Feature specs / non-functional requirements (US-34, migration 039)**: `Project.featureSpecs` (`List<FeatureSpec>` `{name, description, acceptance}`, column `feature_specs`) and `Project.nonFunctional` (`List<NonFunctionalRequirement>` `{item, requirement, testMethod}`, column `non_functional`), JSONB NOT NULL DEFAULT `[]`, never null. Separate from the legacy `features` string list (unchanged, still on the create form). Edited only through admin `PATCH /api/admin/projects/{id}` (null = keep, a sent list replaces the whole list, order kept); validated before anything is loaded by `service/ProjectSpecs.normalize` (<=50 entries, name/item trimmed non-blank <=255, other text <=5000 stored unchanged) -> `FieldValidationException(INVALID_PROJECT_SPECS, fieldErrors)` = 400 with `data.fieldErrors` keys like `featureSpecs[2].name`; all errors reported, nothing saved. Activity records old/new entry counts. `ProjectDetail.featureSpecs/nonFunctional` always arrays (owner + ADMIN). `Project.developmentDays` (column `development_days`, nullable): see the US-40 rule below. Lock after price confirmation: see the contract data lock rule below.
- **Currency and money (US-32, SD-epic-3 §8)**: project currency = `projects.budget_currency` (`ProjectMoney.currencyOf`, null -> VND); never converted. Create accepts only `ProjectCurrency` `VND|USD` (request field is a String parsed by `ProjectMoney.parseCreateCurrency`; absent -> VND, stored even without budget; anything else -> 400 `UNSUPPORTED_CURRENCY`). `BudgetCurrency` keeps EUR/SGD/AUD for legacy rows. Admin PATCH: a `budgetCurrency` different from the stored one -> 400 `CURRENCY_NOT_CHANGEABLE` (never applied). `setPrice`: VND price with a fractional part -> 400 `PRICE_DECIMALS_NOT_ALLOWED` (raw value, after load, before step checks); stored price rounded HALF_UP to 2 decimals. Deposit = `ProjectMoney.depositOf` (VND whole HALF_UP, USD 2 decimals), balance = `balanceOf` = price - deposit. `POST /api/invoices/{id}/payos`: non-VND -> 400 `PAYMENT_CURRENCY_NOT_SUPPORTED` first. Server text uses `MoneyFormatter.format/formatWithCode` (VND `50.000.000`, USD/legacy `2.000,00`, + code); never hard-code `$`/VND. `InvoiceResponse.currency`, `ProjectSummaryResponse.currency`, `ProjectDetailResponse.currency` = effective currency. Totals over several projects (`GET /api/admin/dashboard`, `/api/admin/clients`, `/api/invoices/stats`) use `service/CurrencyTotals` (`groupByCurrency` null -> VND, `sum` skips nulls, `mapGroups`): `byCurrency` map (`EnumMap<BudgetCurrency, …>`, keys only for currencies present); the old scalar amount fields are VND only (deprecated). Never add amounts of different currencies.
- **Signer info (US-38-BE-1, migration 040)**: value object `entity/SignerInfo {name, idType, idNumber, phone, email, address, updatedAt}` (`toString` excludes `idNumber`) is mapped as JSON on `User.signerInfo` (`users.signer_info`, profile copy for prefill) and `Contract.signerInfo` (`contracts.signer_info`, immutable snapshot of the last regeneration; a later profile change never touches it). `entity/enums/SignerIdType` `CCCD|PASSPORT|OTHER` carries `title()` ("ID number"/"Passport number"/"Other ID number", derived, never stored) and the ID rule `isValidNumber(raw)` (trimmed; CCCD `^\d{12}$`, PASSPORT `^[A-Za-z0-9]{6,9}$`, OTHER non-blank <= 50). Signer info never changes the account `email`/`fullName`/`phone`. Exposed only on the caller's own profile (`UserProfileResponse.signerInfo` = `SignerInfoResponse` incl. `idTitle`, null if none; `UserProfileResponse` is used only by `/api/users/me*` endpoints); never in admin/client lists; ID number never logged or put in activity/notification text. **JSON columns**: Hibernate's JSON `FormatMapper` is plain Jackson 2 without java.time, so a `LocalDateTime` inside a JSON value object needs `@JsonSerialize/@JsonDeserialize(using = entity/json/IsoLocalDateTimeJson.*)` (ISO-8601 text), as on `SignerInfo.updatedAt`.
- **Deploy**: 037 rewrites and drops data — take a DB backup before deploying; run the SD-epic-3 §7.1 count query on the target DB first.

### 7.2 Target model (epic-3 Contract Signing)
> Agreed target state. Stage/step/price rules above are implemented; contract generation/signing/verification are not yet — implement via epic-3 subtasks (`../database.md`/`../openapi.yaml` sync).

**Stage and step**
- Stage `SIGN_OFF` is renamed `CONFIRM`. Stages: `REQUIREMENTS` -> `CONFIRM` -> `BUILD` -> `HANDOVER`.
- New field `step` (detailed step within a stage) replaces `price_confirmation_status`, which is removed (with `PriceConfirmationStatus`).
- A new application (project) starts at step `REQUIREMENT_ANALYSIS`.
- Steps of stage `CONFIRM`, in order:
  - Price: `CONFIRM_PRICE_ESTIMATING`, `CONFIRM_PRICE_WAITING_CONFIRMATION`, `CONFIRM_PRICE_CONFIRMED`, `CONFIRM_PRICE_RE_ESTIMATE`.
  - Contract: `CONFIRM_CONTRACT_GENERATING`, `CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN`, `CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION`, `CONFIRM_CONTRACT_AWAITING_FIS_SIGN`, `CONFIRM_CONTRACT_SIGNED`.
- On `CONFIRM_PRICE_CONFIRMED` the project auto-moves to `CONFIRM_CONTRACT_GENERATING` and the contract PDF is generated immediately.
- Steps for `BUILD` / `HANDOVER` (and any other stage) will be defined later.

**Price**
- The price is locked once confirmed (`CONFIRM_PRICE_CONFIRMED` onwards): no further edits/re-estimates.

**Contract PDF**
- Generated with JasperReports from a user-supplied template at **`src/main/resources/reports/contract.jrxml`** (classpath `reports/contract.jrxml`). The user places the `.jrxml` there; code must fail clearly if it is missing.
  - Implementation: `service/impl/JasperContractPdfService` (JasperReports **7.1.1** + `jasperreports-pdf`, `jasperreports-fonts`, `jasperreports-jdt`, `jasperreports-json`, `jasperreports-groovy` (template `language="groovy"`); PDFBox 3.0.8). The template must be in **JasperReports 7 JRXML format** (Jaspersoft Studio 7.x; 6.x templates must be converted). Location overridable with `app.contract.template-location` (default `classpath:reports/contract.jrxml`). Compiled once on first use and cached.
  - Missing template -> `CONTRACT_TEMPLATE_MISSING` (500); compile/fill/export error, or a rendered PDF without both placeholders -> `CONTRACT_GENERATION_FAILED` (500). Edit the user's template only where a subtask/SD explicitly authorizes it (US-37-BE-2, SD-epic-3 §10.3).
  - Font: use `fontName="DejaVu Sans"` (bundled by `jasperreports-fonts`, Identity-H, embedded) for Vietnamese text.
  - Data (US-37, SD-epic-3 §10): `service/ContractTemplateDataBuilder.build(project, contract, signerSnapshot|null, signDate)` -> immutable record tree `dto/report/ContractTemplateData` -> Jackson bytes (own `ObjectMapper`, nulls kept) -> `JsonDataSource` (jasperreports-json) passed to `JasperFillManager.fillReport` (the report's JSON query is not executed; fields use `net.sf.jasperreports.json.field.expression`, lists via `$P{REPORT_DATA_SOURCE}.subDataSource("features"|"nonFunctional")`). JSON root holds the template paths `contract{number, signDate dd/MM/yyyy}`, `customer{entityType, entityName, entityAddress, entityTaxId, entityPhone, entityEmail, representativeName, representativePosition, idNumber, idType, idTitle}`, `provider{…}` (always null: Bên B hard-coded), `project{code, name, type (enum name), description, currentWebsiteUrl, styleDescription, expectedUsers, nda (null -> false), price (MoneyFormatter), budgetCurrency (null -> VND), developmentTime (days number only)}`, `invoice{depositAmount (DEPOSIT invoice amount, fallback ProjectMoney.depositOf), finalBalanceAmount (price - deposit)}`, `features[]{name, description, acceptance}`, `nonFunctional[]{item, requirement, testMethod}` (saved order) and the `../input-contract.json` sample paths `entity{type, name, address, taxId, phone, email, userPosition}`, `user{name, idType, idTitle, idNumber, phone, email, address}`. Entity type is sent as stored (no mapping). Missing/blank values are JSON null (never "null" text); lists always arrays. Signer values (`user.*`, `customer.representativeName/idNumber/idType/idTitle`) are null on first generation (`ContractGenerationTxImpl` passes `null`), filled only from the contract snapshot on regenerate (US-38); `entity/SignerInfo` + `entity/enums/SignerIdType` (`title()`: "ID number"/"Passport number"/"Other ID number"). `signDate` = the same date stored in `contracts.sign_date` (Asia/Ho_Chi_Minh). No `signPlace` is sent (overlaid at `sign_place`, US-21).
  - Template rules (US-37-BE-2, SD-epic-3 §10.3 applied to the committed template, which reads the sample paths `entity.*`/`user.*`): variable `customerKind` groups the stored `entity.type` (company = `sole, small, medium, large`; household = `household, shop, store, restaurant`; anything else incl. `individual`/null = individual) and drives every section/caption condition (regroup by editing its two lists only); variable `idTitle` = `user.idTitle` or "ID number" labels both ID rows (never "Số CCCD"; the Bên B "CCCD" row is hard-coded); the signer name (`user.name`, blank `…………` on first generation) is printed in the Bên A "Họ và tên" row, the household "Chủ hộ kinh doanh" row and under "ĐẠI DIỆN BÊN A"; entity name stays in the company/household name rows. `sign_place` is a white single-line text element left of the signature date (x=200, w=76 pt), unique as a whole token.
  - Placeholders: two static text elements with exactly `cus_sign_place` and `fis_sign_place`, each unique, on one line (no wrapping), white/transparent font; signatures are drawn at their first match (`service/PdfPlaceholderLocator`, PDFBox). Test sample: `src/test/resources/reports/contract-sample.jrxml` (JSON data source, Groovy, same field paths).
- Exactly one PDF per project at `project/{projectId}/contract/contract.pdf` (`StorageKeys.projectContract`), stored in the **private** Cloudflare R2 bucket (`app.r2.private-bucket`) and reused/overwritten across all phases (generated -> customer-signed -> FIS-signed). Never expose a public R2 URL for it.
- Signatures are overlaid at hidden text placeholders in the PDF: `cus_sign_place` (customer) and `fis_sign_place` (FIS). Use the first match only, draw the signature image at a fixed size. If the placeholder is not found -> error `SIGN_PLACEHOLDER_NOT_FOUND`.
- Download only through an authenticated API endpoint, allowed for the project owner or an admin.
- View (US-38): `GET /api/projects/{id}/contract` (`controller/ContractController`, owner or ADMIN via `canAccessProject`) streams the record's `file_key` inline (`application/pdf`, `Content-Disposition: inline`, `no-store`); no record/file or missing object -> 404 `CONTRACT_NOT_FOUND` (`ContractService.getContractPdf`). `?download=true` is US-23.
- Regenerate with signer info (US-38): `POST /api/projects/{id}/contract/regenerate` body `SignerInfoRequest`, owner only (`hasRole('CUSTOMER')` + `canAccessProject`, owner re-checked under the lock; ADMIN 403). `service/SignerInfoValidator.normalize` (trim, all required, rules per `SignerIdType`, phone `^\+?[0-9 .-]{8,20}$`, email <=255, name <=255, address <=500) -> 400 `INVALID_SIGNER_INFO` with `fieldErrors` (reasons never echo values). `ContractGenerationTx.regenerate` (`REQUIRES_NEW`): lock project -> owner, ACTIVE, step `CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN` (else `INVALID_STEP`), record with file (else `CONTRACT_NOT_FOUND`) -> render with signer snapshot + signDate today VN -> overwrite same key -> record `signer_info`/`signer_info_submitted_at`/`sign_date`/`generated_at` + owner `users.signer_info` (separate copy; email/full name/phone untouched) + activity "Signer information submitted" (no values). Step unchanged, no notification. Render/upload failure -> 500 `CONTRACT_GENERATION_FAILED`, rollback (nothing written before upload). Never log the ID number (log project id only).

**Signing flow**
1. Customer signs -> `CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION`.
2. Admin verifies identity, recording verifier, verification time and note:
   - **Verify** -> `CONFIRM_CONTRACT_AWAITING_FIS_SIGN`.
   - **Cancel** -> project `status = CANCELLED` with `cancel_reason = "Identity verification failed"`.
3. FIS admin signs -> step `CONFIRM_CONTRACT_SIGNED`, stage moves to `BUILD`.

## 8. Common Commands

```bash
# Build and run tests (needs the throwaway test DB; NEVER the dev DB os_db)
docker compose -f docker/docker-compose.test.yml -p os-test up -d   # os_test_postgres, 127.0.0.1:55433/os_test_db, tmpfs
./mvnw clean verify
docker compose -f docker/docker-compose.test.yml -p os-test down

# Run the application (dev)
./mvnw spring-boot:run

# Package (skip tests)
./mvnw clean package -DskipTests
```

## 9. Conventions
- Write javadoc comments for all public methods and classes with author is `Claude Code`
- Use camelCase for variable and method names, and PascalCase for class names.
- Logging for logic function at the beginning and end with format `functionName - start` and `functionName - end`

## 9.1 Testing rules
- Unit tests: JUnit 5 + Mockito, no Spring context, no DB.
- Spring context tests (`@SpringBootTest`) must use `@ActiveProfiles("test")` (`src/test/resources/application-test.properties`: test DB via `OS_TEST_DB_URL`, dummy R2/PayOS/Google values, no secrets).
- `src/test/java/com/fis/OS/support/TestDatabaseGuard` (registered in `src/test/resources/META-INF/spring.factories`) aborts any test context whose DB is `os_db` or whose name lacks `test`. Do not remove it.

## 10. Do Not
- Create a function longer than 150 lines
- Add dependency without asking
- Push code without asking
