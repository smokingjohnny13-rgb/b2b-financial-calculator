# NotaBigDeal 2.0.1 · Build and verification

[English guide](../README.md) · [Руководство](../README_RU.md) · [Release history](../CHANGELOG.md)

## Run the Android checks

Use JDK 21, Android SDK 36 and the checked-in Gradle wrapper. For local debug tests without Firebase configuration, supply a test-only sign-in resource in a clean checkout. Skip the resource creation if a real Google Services configuration provides this value.

```bash
mkdir -p app/src/debug/res/values
printf '%s\n' '<resources><string name="default_web_client_id">local-test.apps.googleusercontent.com</string></resources>' > app/src/debug/res/values/ci_sign_in.xml
CHECK_POLICY_RATE_SOURCES=1 bash gradlew --no-daemon --no-configuration-cache :app:testDebugUnitTest
```

The diagnostic checks public reference-rate sources and reports reachability separately. Omit the environment variable to skip external requests. The [financial audit](financial-audit-F01-F14.md) includes a separate Kotlin and Python cross-check.

## What was checked

- 266 Android tests in 36 suites passed with zero skips. They cover calculations, previews, switching deals, local persistence, keyboard handling, CSV and PDF reports, language selection and migration from the old PLN cache.
- 2,343 Kotlin results were checked with the repository's [Python reference](../tools/financial-audit/verify.py). Additional checks covered 36,693 pricing, discount, promotion and customer acquisition scenarios.
- A separate 30,000-case sweep checked P&L recovery at the end of the term. For each of 100 cost values (1,000.01 to 1,001.00) and 100 gross profits (0.05 to 5.00 in steps of 0.05), operating expenses were zero. Investment was set to 80% of gross profit and one cent above and below that amount. The old code misclassified 4,000 cases at equality. Version 2.0.1 matched the decimal reference throughout.
- An additional 2,200 loan schedules covered 42,557 payments, both repayment schemes, five frequencies, grace periods and prepayments. Interest, principal, balances, phase totals and savings were checked against an unmodified schedule and independent accrual calculations.
- Eight Firestore emulator tests passed. The rules and the data schema are unchanged from 2.0.0. No production customer account was used.

### Policy rates

The [Android test job](https://github.com/smokingjohnny13-rgb/b2b-financial-calculator/actions/runs/53036995151) exercised the repository against public sources from a CI runner. All eight sources returned usable observations, including NBP at 3.75% (5 March 2026) and NBK at 15.75% (7 December 2026). Responses depend on network availability. The time of retrieval is separate from the date of the decision.

- PLN uses the [NBP rate table](https://static.nbp.pl/dane/stopy/stopy_procentowe.xml), specifically the entry with ID `ref`. The app accepts an effective date older than two weeks because this file changes when a decision takes effect.
- KZT uses the [NBK decision calendar](https://nationalbank.kz/ru/news/grafik-prinyatiya-resheniy-po-bazovoy-stavke). A future calendar can be open by default. The app selects the relevant year and checks the previous December before the first scheduled January decision. It does not substitute the corridor or a scheduled meeting for a published rate.

### Stable upgrade

On an Android 15 emulator, the signed 2.0.0 APK (code 201) launched successfully. Installing 2.0.1 (code 203) in place preserved the first installation timestamp. The signer matched and the updated app launched without a reported crash. This verifies package compatibility and startup. Saved deals were tested separately with synthetic data.

[Release checks](https://github.com/smokingjohnny13-rgb/b2b-financial-calculator/actions/runs/53036995151) · [Android upgrade](https://github.com/smokingjohnny13-rgb/b2b-financial-calculator/actions/runs/53036995151)

## Firestore

Run the following in a disposable checkout with Node 22 and JDK 21. The demo project uses the emulator only. Production uses the named database specified in [firebase.json](../firebase.json).

```bash
npm install --no-save --no-audit --no-fund @firebase/rules-unit-testing@5 firebase@12 firebase-tools@15
printf '%s\n' '{"firestore":{"rules":"firestore.rules"},"emulators":{"firestore":{"host":"127.0.0.1","port":8085},"ui":{"enabled":false}}}' > ci-firebase.json
./node_modules/.bin/firebase emulators:exec --config ci-firebase.json --only firestore --project demo-no-project "node --test firestore.test.js"
```

Check the active rules of the named database before release. Preserve owner checks and verify support for `moduleInputs`, `ltvAvailable` and `ratioAvailable`. Never include credentials, signing files or real customer records in fixtures.

## Verify the APK

Check the file against the SHA-256 in [CHANGELOG.md](../CHANGELOG.md). Use Android SDK Build Tools to verify the signer and compare the certificate with the previous stable release.

```bash
sha256sum NotaBigDeal-v2.0.1.apk
apksigner verify --verbose --print-certs NotaBigDeal-v2.0.1.apk
zipalign -c -P 16 4 NotaBigDeal-v2.0.1.apk
```

The stable app uses package `com.aistudio.bigdeal.xvrkqp`. Builds marked NotaBigDeal Test use a separate package ending in `.qa` with isolated storage. Use the stable APK to update an existing stable installation.
