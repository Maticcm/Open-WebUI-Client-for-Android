# Funding OpenWebUI Mobile

14 December 2026 · Research proposal for maintainers · No change to pricing, distribution or the apps

**Keep every client feature free. Start with voluntary support, offer short deployment reviews to organizations and test demand for a €3.99 store download.** In that order. Someone who already runs Open WebUI should be able to install, upgrade, switch platforms and use their server without ever paying us.

At the project’s current scale, support could cover modest expenses. The middle scenario below yields **about €25 a month** after payment fees. A single €250 deployment review per quarter would add €83 a month on average before labor and tax. That distinction matters when deciding whether to spend development time building checkout.

## What we know

On 14 December at 19:14 UTC, the [repository API](https://api.github.com/repos/Maticcm/OpenWebUI-Mobile) reported **169 stars and 15 forks**. The [release API](https://api.github.com/repos/Maticcm/OpenWebUI-Mobile/releases) returned these lifetime asset counts.

| Android release | Published (UTC) | APK downloads |
|---|---|---:|
| 1.0 | 21 Apr 2025 | 210 |
| 1.1 | 21 Apr 2025 | 265 |
| 1.2 | 29 Apr 2025 | 30,761 |
| 2.0.0 Beta 1 | 12 Dec 2026, 19:08 | 518 |
| **Total** | | **31,754** |

Exclude six checksum downloads. No public IPA appeared in this snapshot. Repeat downloads, updates and automated fetches can all count. We have no measured installs, retention, active users, purchase rates or supporter income. The first 48 hours of a beta cannot establish normal monthly demand. V1 accounts for almost all historical volume and [requires a reinstall to move to V2](../README.md).

To refresh, record UTC time and run these read-only commands. Compare counts per asset ID over 30 days, flag replacements and separate launch weeks from ordinary weeks. Sum positive deltas for unchanged APK assets and counts for genuinely new ones. Never infer unique people from this series.

```sh
gh api repos/Maticcm/OpenWebUI-Mobile --jq '[.stargazers_count,.forks_count]'
gh api --paginate repos/Maticcm/OpenWebUI-Mobile/releases --jq '.[] | .tag_name as $v | .assets[] | select(.name | endswith(".apk")) | [$v,.id,.name,.created_at,.download_count]'
```

The [README](../README.md) and [funding file](../.github/FUNDING.yml) already point to [Ko-fi](https://ko-fi.com/maticcukimikeln). Android calls the same support button from [onboarding](../app/src/main/java/com/maticcm/openwebuiclient/ui/Onboarding.kt) and [Settings](../app/src/main/java/com/maticcm/openwebuiclient/ui/WorkspaceScreens.kt). A first improvement after approval would be to retire the onboarding placement. Keep one quiet destination for people looking for it. Review existing links before submitting any store build.

## How comparable products earn support

Prices are examples in the currencies displayed by the linked sources. Listings demonstrate an offer. They do not establish profit, conversion or permission to distribute our code on the same terms.

| Product | What people can buy | What carries over |
|---|---|---|
| [Conduit](https://conduit.mobile/) | Free Android APK, voluntary support and a [US iPhone listing at $3.99](https://apps.apple.com/us/app/conduit-open-webui-ai/id6749840287). | Closest Open WebUI comparison. Installation convenience has a plausible price. Each one-off sale still leaves years of maintenance. |
| [Immich](https://immich.app/blog/immich-product-keys) | Launched lifetime individual $25 and server $100 keys with the same features for everyone. | A household can support a shared product once. Server keys and redemption would add support work and suggest authority over someone else’s server. |
| [Home Assistant Link](https://www.nabucasa.com/link/) | Formerly Cloud. US $6.50/month or $65/year before tax for managed connectivity and related services. | A recurring bill pays for recurring infrastructure. Our users already provide the server. A mandatory connection subscription would duplicate their costs. |
| [Bitwarden](https://bitwarden.com/pricing/) | Free personal plan, Premium $19.80/year with extras including emergency access and attachments, Families $47.88/year. | A useful free product can coexist with recurring revenue. Its feature boundaries would be a poor fit for a client accessing an existing server. |
| [Obsidian](https://obsidian.md/pricing) | Proprietary local-first comparison. Catalyst from $25 once, optional commercial support $50/user/year, Sync from $4 and Publish from $8/month billed annually. | Separate patronage from paid services. Early builds create extra release work, and anyone should remain able to test our public betas. |
| [Swiftfin](https://apps.apple.com/us/app/swiftfin/id1604098728) and [Infuse](https://firecore.com/infuse) | Free Jellyfin client alongside a commercial player with Pro at $1.99/month, $16.99/year or $99.99 lifetime. | [Buyer reviews](https://apps.apple.com/us/app/infuse/id1136220934?platform=ipad) describe paying for dependable playback across devices. Reliability motivates people to switch. Keep reliability fixes universal. |
| [DAVx⁵](https://www.davx5.com/donate) | GPL client, free F-Droid build, [paid Play distribution](https://play.google.com/store/apps/details?id=at.bitfire.davdroid), optional sponsorship. [Managed pricing](https://www.davx5.com/organizations/pricing/) starts at €1.99/user/month for five users, €1.49 from 20, annual billing before VAT. | Best Android precedent. Organizations can value uniform configuration and support separately from individuals installing a client. |
| [Pal Chat](https://apps.apple.com/us/app/pal-chat-ai-chat-client/id6447545085) | Independent bring-your-own-key AI client. Free with US Pro annual $68.99 or lifetime $99.99. | Multi-provider workflows have a commercial market. A list price this high gives weak guidance for a companion app whose server already supplies models. |

### Community evidence and likely objections

* **“I already paid for the server.”** [Immich’s wording change](https://www.reddit.com/r/immich/comments/1ea8jb9) followed concern that an unpaid install looked unlicensed. Give everyone a normal interface. Never label someone unpaid, display a missing badge or place a reminder next to their server name.
* **“I want this maintained.”** [Home Assistant users](https://www.reddit.com/r/homeassistant/comments/1yhuttw/is_nabu_casa_still_worth_it/) describe paying for easier connectivity and to sustain the team even when they can handle remote access themselves. Others favor doing it themselves. Make recurring support opt-in and explain actual expenses.
* **“What happens when the price changes?”** [Bitwarden discussion](https://www.reddit.com/r/Bitwarden/comments/1uktj0x/premium_is_now_1980_was_15_last_year_and_10_the/) includes supporters reconsidering renewal after increases. Keep the one-time choice prominent, require affirmative consent for increases and give cancellation equal visibility.
* **“Why pay when the source is free?”** Link the free APK beside any store option on the project website. Describe the store’s install, update and re-download workflow accurately. F-Droid can also update apps. Never withhold fixes or delay free releases to manufacture demand.

These are self-selected comments and reviews. They help identify failure modes, with no reliable population percentages. Validate demand with a public, optional discussion offering concrete choices including “I would use the free build.” Count actual voluntary receipts separately from stated interest.

## Decision table

Ranked for this project today. Potential is relative gross opportunity if buyers exist. Complexity covers initial engineering and compliance. Upkeep includes support time. Acceptance and fit are judgments, not survey scores.

| Rank and model | Potential | Complexity | Upkeep | Acceptance | Fit | Main trade-off |
|---|---|---|---|---|---|---|
| 1. One-off contributions | Low–medium | Low | Low | High | High | Existing channel, irregular income |
| 2. Recurring voluntary support | Medium | Low | Low | High | High | More predictable, subject to churn |
| 3. Fixed-scope organization services | High per sale | Medium | Medium | High | High | Valuable without hosting, takes maintainer hours |
| 4. Paid store download | Medium | Medium–high | Medium | Medium–high | Conditional | Easy installation, store terms and signing risk |
| 5. Publicly funded compatibility work | Medium | Medium | Medium | High | High | Everyone gets the result, funding can skew priorities |
| 6. Disclosed company sponsorship | Medium | Low | Medium | Medium | Conditional | Concentration risk and perceived endorsement |
| 7. One-time cosmetic supporter edition | Low–medium | High | High | Mixed | Conditional | Fun recognition, restoration and licensing burden |
| 8. Dedicated branded builds or priority retainer | High per sale | High | High | Mixed | Conditional | Fork drift, rights, incident coverage and lost roadmap time |

### Primary choice · Voluntary support

Offer a **€5 one-time suggestion**, free amount selection and an optional **€3 monthly** contribution. A €10 or €25 gift requires no extra tier. Keep all payments outside the client on eligible channels. No entitlement, receipt upload, account link, supporter lookup or app-side payment dependency. Publish a short quarterly summary of costs covered and work shipped, with names only by affirmative permission.

* [Ko-fi](https://help.ko-fi.com/hc/en-us/articles/360002506494-Does-Ko-fi-take-a-fee) is already discoverable. Free takes 0% on one-off tips, Standard 5%, both take 5% on monthly tips. Check the actual plan. [Payments go through Stripe or PayPal](https://help.ko-fi.com/hc/en-us/articles/360013140633-Supporter-payments-FAQ). The provider and recipient may see contact information. Explain this before leaving the app. [Terms](https://more.ko-fi.com/terms) require 18+. The creator handles disputes, refunds and applicable tax.
* [GitHub Sponsors](https://docs.github.com/en/sponsors/sponsoring-open-source-contributors/about-sponsorships-fees-and-taxes) fits developers and organizations. Personal sponsorships carry no GitHub fee, organizations can pay up to 6%. Use one-time and monthly USD amounts, disclose currency conversion. Verify [region, 2FA and bank or fiscal host](https://docs.github.com/en/sponsors/receiving-sponsorships-through-github-sponsors/setting-up-github-sponsors-for-your-personal-account), [tax forms](https://docs.github.com/en/sponsors/receiving-sponsorships-through-github-sponsors/tax-information-for-github-sponsors) and [terms](https://docs.github.com/en/site-policy/github-terms/github-sponsors-additional-terms). Over 13 and under 18 requires guardian verification through Stripe, subject to local law. Budget for a 60-day initial Stripe Connect delay and subsequent monthly payouts. Check thresholds and publish refund terms before opening.
* [Liberapay](https://liberapay.com/about/faq) offers recurring contributions with processing costs and no platform share. [No contractual rewards](https://en.liberapay.com/about/legal). Consider only on community request. A third checkout fragments bookkeeping and adds little reach at present.

### Supplement 1 · Sell bounded engineering time

Test a **€250 deployment review** covering one staging server, one login method, two agreed client versions and a written checklist. Cap at four hours including follow-up (€62.50/hour before overhead). A **€750 pilot** could cover up to ten hours of managed app configuration, reverse-proxy validation or a reproducible integration test. These are proposed quotes, with no buyer or order assumed. Confirm applicable VAT separately.

Ask administrators which rollout failed, how many devices need setup, who can approve an invoice and whether a written compatibility report would avoid work. Seek two independent requests and one scoped paid pilot before building an enterprise package. Offer scheduled debugging, configuration templates and commissioned upstreamable fixes. Use customer-owned staging and synthetic accounts. Never request production chat databases, private signing keys or persistent administrator access.

Keep deliverables portable. A customer can fund LDAP, MDM or voice compatibility tests that ship publicly. Agree on disclosure, source rights, acceptance tests, time limits and data deletion in writing. Reject exclusive fixes, round-the-clock response commitments and private forks without a maintenance budget. For custom builds, require customer-owned deployment credentials, trademark clearance and GPL compliance. [Open WebUI’s server branding rules](https://docs.openwebui.com/license/) are separate from this client’s license. Never promise rights to remove upstream branding.

### Supplement 2 · Store convenience, subject to clearance

Test **€3.99 once** per store for the same app, including normal updates. Keep GitHub downloads free. A paid listing avoids a custom unlock service. Explain that another store may require a separate purchase and that free distribution remains available. Check demand at €2.99 and €4.99 before listing. Start with one platform only if licensing, support load, device verification and upgrade continuity all pass.

**Defer the supporter edition.** If users want a keepsake, test a freely downloadable supporter wallpaper or icon set with an optional contribution on the project page. A €4.99 paid pack of alternate icons, cosmetic palettes or a hidden-by-default badge would require store billing and restore handling. Keep existing typography, accessibility, custom colors and all server functionality available to everyone. No negative badge state, exclusive settings controls or licensing server.

**Alternative funding experiment.** Publish a small interoperability test plan with costs and invite vendors to fund one public report, for example €300 for a reproducible deployment matrix. [DigitalOcean lists an Open WebUI image with Ollama](https://docs.digitalocean.com/products/marketplace/catalog/open-webui/). Hosting providers, model runtime maintainers and private networking vendors are prospects only. Seek [Tailscale’s OSS plan](https://tailscale.com/opensource) for private lab access or [BrowserStack OSS](https://www.browserstack.com/open-source) for eligible testing after confirming native coverage. In-kind savings are not cash. Disclose funding and negative findings in the report. Sponsors get no placement in chat, preferred model, default endpoint, user access, editorial veto or roadmap control. [Upstream sponsorship](https://docs.openwebui.com/sponsorships/) funds a different project.

## Distribution and compliance gates

These are planning assumptions. Recheck policies for the actual storefront, seller, country and build at submission. Account ownership, residence, legal capacity, existing enrollments and tax status have not been established. Obtain qualified local advice on licensing and tax before charging.

| Channel | Entry costs and requirements | Proposed handling |
|---|---|---|
| Android GitHub releases | No store commission. Maintain release signing, checksums and matching source. [Android developer verification](https://developer.android.com/developer-verification/guides) also affects off-store installs in rollout regions. | Keep direct APK access free, even offline after installation. No Play library. Preserve existing signing identity. Confirm package registration before promising installation everywhere. |
| Google Play | [18+, US$25 once, identity and device checks](https://support.google.com/googleplay/android-developer/answer/6112435). [New personal accounts](https://support.google.com/googleplay/android-developer/answer/14151465) created after 13 Nov 2023 need 12 continuously opted-in testers for 14 days to apply for production. | Decide price **before** listing. [Free to paid requires a new package](https://support.google.com/googleplay/android-developer/answer/6334373). Test signed upgrades from GitHub with existing data in both directions. Review [Play App Signing](https://developer.android.com/studio/publish/app-signing) before enrollment. An upload key alone cannot guarantee compatible installed signatures. |
| F-Droid | Free distribution, no store purchase or commission. [Inclusion review](https://f-droid.org/en/docs/Inclusion_Policy/) covers source, build tools and dependencies. | Audit the entire build including bundled assets. Exclude proprietary billing and tracking. Prefer donation metadata. Investigate reproducible builds with existing signatures. [Different signing keys](https://www.davx5.com/download/) can require uninstalling. Document migration risks before offering it. |
| Apple App Store | [Legal majority, 2FA, seller identity, authority and usually D-U-N-S for organizations](https://developer.apple.com/programs/enroll/). [US$99/year](https://developer.apple.com/programs/whats-included/) or local equivalent. | Hold until physical iPhone QA and licensing review pass. Require the account holder’s [paid agreement, banking and tax setup](https://developer.apple.com/help/app-store-connect/get-started/app-store-connect-workflow). The public seller name matters for individual privacy. |
| Independent iOS | An unsigned IPA has no store checkout. Signing, provisioning and Keychain entitlements remain device-specific. [Free Xcode personal provisioning](https://developer.apple.com/help/account/basics/about-your-developer-account/) has seven-day limits. | Keep test artifacts separate. No promises of perpetual installation, paid signing or shared certificates. [EU alternative distribution](https://developer.apple.com/support/apps-in-the-eu) has separate eligibility, terms and notarization. An unsigned archive alone does not meet those requirements. |

**License review is a release gate.** [GPLv3 §§4–6, 10 and 12](../LICENSE) permit selling copies and support. Preserve notices, provide exact corresponding source including relevant build scripts at no additional charge alongside downloads or with equivalent access and clear directions, and supply installation information when applicable. Recipients retain redistribution and modification rights. Audit fonts, libraries and any linked billing SDK independently. A public repository alone cannot override store restrictions.

Compare store agreements, usage rules and signing restrictions with those rights. In particular, [Apple’s standard EULA and usage terms](https://www.apple.com/legal/internet-services/itunes/us/terms.html) restrict transfer and redistribution. Resolve any conflict for free and paid builds. A custom EULA may leave other restrictions intact. Document any necessary exceptions from all relevant rights holders or decline that channel. Another GPL app appearing in a store does not settle this question.

**Fees and cash timing.** Use 15% for an eligible store example and 30% for stress testing. [Play fees](https://support.google.com/paymentscenter/answer/112622) vary by region, enrollment, install cohort and billing method. Check the first US$1M tier, regional rollout and separate billing component before using an effective rate. [Play payouts](https://support.google.com/paymentscenter/answer/7159355) normally start on the 15th for the preceding month. Apple’s standard commission is 30% with [15% for accepted Small Business participants](https://developer.apple.com/app-store/small-business-program/) subject to the US$1M proceeds rules including related accounts. [Apple payouts](https://developer.apple.com/help/app-store-connect/getting-paid/overview-of-receiving-payments/) depend on thresholds and completed agreements. Do not double-count card processing on standard store billing.

Use the actual eligible person or authorized legal entity for contracts, verified bank details, recovery credentials and tax forms. Grant role-based access to maintainers. Avoid borrowed accounts. Reconcile platform reports, refunds, VAT or sales tax collected by the marketplace, exchange costs and income tax separately. Treat direct gifts, sales and service invoices separately. Never promise deductibility. The direct processor may retain fees after a refund. Keep required accounting records apart from app data.

### Purchase, restoration and refund behavior

1. **Preferred arrangement.** A transfer of support changes nothing in the app. A store download is restored through that store’s purchase history with the same eligible account. Store refunds follow store procedures. Direct support refunds go through the recipient and processor. Never erase local drafts, disable existing chat access or alter server data after a refund.
2. **No payment steering by default.** Review [Play payments guidance](https://support.google.com/googleplay/android-developer/answer/10281818) and [Apple review guidelines §§3.1.1 and 3.2.1](https://developer.apple.com/app-store/review/guidelines/). Personal gifts have narrow conditions including full recipient benefit and no digital consideration. A badge can change the classification. Do not assume Ko-fi qualifies. Omit external payment calls to action from store builds unless specifically permitted in that storefront. No concealed links or browser detours.
3. **If cosmetics are later approved**, use a non-consumable native purchase. On [Play](https://developer.android.com/google/play/billing/integrate), query purchases on reconnect and resume, grant verified purchased items only, acknowledge within three days and handle [refunds and revocations](https://support.google.com/googleplay/android-developer/answer/2741495). On [StoreKit](https://developer.apple.com/documentation/storekit/transaction/currententitlements), check verified current entitlements and transaction updates, finish delivered transactions and offer explicit Restore Purchases. Test pending payments, reinstall, family/account changes, revocation and interrupted restore.
4. **Offline and cross-platform.** Keep last verified cosmetics available offline on the same account until reconciliation. Revocation can be delayed and a fresh install may require connectivity. Accept that limitation for low-value items. Never send a receipt to Open WebUI. Independent stores do not share purchase histories. Without a linking service, promise no universal paid unlock. A freely shareable keepsake avoids this entire problem.

## Financial model

All amounts below are euros after modeled transaction costs and before labor, income tax, chargebacks, currency conversion and fixed costs. These are sensitivity tests. A month with zero receipts is possible in every case.

Use [Stripe Slovenia’s standard EEA card schedule](https://stripe.com/en-si/payments/pricing) as an example geography only. At 1.5% + €0.25, a €5 Ko-fi Free gift leaves €4.675 and a €3 monthly gift after the additional 5% leaves €2.555. Ko-fi Standard reduces the €5 example to €4.425. A €1 one-off leaves €0.735, so tiny card payments lose a large share. Actual settlements round by transaction. International cards, PayPal and FX can differ.

### Voluntary support per month

Use APK events as an exposure proxy. The low case allows a post-launch drop, the middle case puts 518 launch downloads in a slower full month and the high case allows further releases. None extrapolates the first two days linearly. Active users are **independent hypothetical inputs** including prior cohorts. No app reporting is needed.

| Scenario | Monthly APKs × assumed one-off gifts per download | Assumed active users × share currently supporting monthly | Gross | Fees | Net | Of which recurring net |
|---|---:|---:|---:|---:|---:|---:|
| Conservative | 300 × 0.1% = 0.3 | 100 × 0.2% = 0.2 | €2.10 | €0.19 | **€1.91** | €0.51 |
| Moderate | 750 × 0.5% = 3.75 | 500 × 0.6% = 3 | €27.75 | €2.55 | **€25.20** | €7.67 |
| Optimistic | 1,500 × 1% = 15 | 1,500 × 1% = 15 | €120.00 | €11.55 | **€108.45** | €38.33 |

Fractional payments are long-run averages. Multiply one-off count by €4.675 and current recurring count by €2.555, then round the sum. The latter is the existing paying base, not new sign-ups every month. At an illustrative 5% monthly churn, 20 recurring supporters require one replacement a month to stay level. One-off gifts must be earned again each month.

### Paid distribution sensitivity

At €3.99 including illustrative 20% consumption tax, proceeds per sale are €3.99 ÷ 1.20 × (1 − commission). Store buyers are a separate audience assumption. Do not add these to the table above without allowing for people switching channels.

| Monthly paid downloads | Gross | Net at 15% | Net at 30% |
|---:|---:|---:|---:|
| 5 | €19.95 | €14.13 | €11.64 |
| 25 | €99.75 | €70.66 | €58.19 |
| 100 | €399.00 | €282.63 | €232.75 |

For comparison, 25 sales at 15% with the same tax assumption yield €52.95 at €2.99 or €88.36 at €4.99. Holding volume constant isolates price, although actual demand will change. With €100 illustrative annual overhead, 36 sales/year at €3.99 and 15% cover that expense. Budget two hours/month for support and reconciliation at €30/hour and the break-even point rises to 25 sales/month including that overhead. Replace estimates with actual local fees and recorded labor. No licensing host is budgeted.

### Payments required to reach monthly targets

Each column independently reaches the target after variable costs. Round up the target divided by unrounded proceeds. Recurring figures count active monthly payers. Other columns require fresh transactions every month.

| Net target | €5 one-off Free | €5 one-off Standard | €3 monthly | €3.99 store at 15% | €3.99 store at 30% |
|---:|---:|---:|---:|---:|---:|
| €50 | 11 | 12 | 20 | 18 | 22 |
| €100 | 22 | 23 | 40 | 36 | 43 |
| €250 | 54 | 57 | 98 | 89 | 108 |
| €500 | 107 | 113 | 196 | 177 | 215 |
| €1,000 | 214 | 226 | 392 | 354 | 430 |

At 750 APK events a month, 22 one-time gifts imply 2.93 gifts per 100 downloads, almost six times the middle assumption. Relying on user contributions alone for €1,000/month would be difficult to justify today.

## How support could feel in the app

Concepts only. Use existing type, spacing, neutral colors and platform back gestures. Keep the primary action on every product screen focused on the user’s work.

| Location | Proposed copy and behavior |
|---|---|
| Settings → About | One left-aligned row, “Support development”, with a trailing chevron. On eligible builds only. No colored badge, price or red dot. |
| Support detail | “OpenWebUI Mobile is free. Contributions help us test more devices and maintain both apps.” Separate rows for “Give once on Ko-fi” and “Sponsor on GitHub” only when available. Name the external provider and explain that it handles payment details. |
| Optional visibility | “Hide support link” removes the row locally until explicitly restored through an About visibility preference. No timed reappearance, update reset or account sync. No confirmation nag. |
| Optional personalization | If a free keepsake is released, show it alongside ordinary appearance options. No locked preview tiles, public profile markers or permanent toolbar badge. |
| README and release notes | Retain the single footer. An occasional closing line could say “Thanks to contributors who funded physical-device testing” only when documented. Keep download instructions first. |

No checkout prompt on onboarding, sign-in, chat, retry, voice, upgrades or errors. No developer account for users, donation status in requests, model restrictions, ads, sponsored answers, referral IDs, analytics SDKs, tracking pixels or automatic provider requests. Open a system browser only after deliberate input. Verify screen reader labels, large text, dark mode, keyboard focus, permanent dismissal and returning from a cancelled browser session with the draft intact.

## Proposed sequence after approval

1. **First month.** Verify account ownership, processor settings and local obligations. Record a 30-day download baseline and aggregate receipts privately. Keep Ko-fi, confirm Sponsors eligibility and check whether users want a store option. Remove onboarding support placement only after separate UI approval.
2. **Months two and three.** Compare two ordinary months with launch periods. Publish an aggregate cost summary. Ask administrators about deployment problems and offer one bounded pilot if demand exists. Track hours and expenses without linking payment identities to app activity.
3. **Store decision.** Require licensing clearance, a tested upgrade path, refund instructions and credible demand above the break-even estimate. Recalculate for actual local costs. If evidence is weak, retain free releases and voluntary funding. No experimental paid listing merely to measure clicks.
4. **Quarterly review.** Compare net receipts, recurring cancellations, refund costs, support time, sponsor concentration and community objections. If people believe payment is required, remove the confusing placement immediately. If a service consumes more engineering time than it funds, stop taking new work and honor outstanding commitments.

**Approval boundary:** This proposal authorizes no checkout, account enrollment, store submission, outreach, sponsor agreement, feature restriction or UI change.
