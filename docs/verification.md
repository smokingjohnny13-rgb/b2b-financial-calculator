# NotaBigDeal 2.0.0 · Build and verification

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

- 255 Android tests across 35 suites passed with zero skips. They cover calculations, edit cancellation and confirmation, switching deals, local persistence, keyboard handling, CSV and PDF reports, and English and Russian help.
- 2,343 Kotlin results were checked with the repository's Python reference calculations. The cases include payment extensions, discounts, loan payments and import VAT.
- Eight Firestore tests passed in the emulator. They check owner access, isolation, invalid fields, older payloads and versioned snapshots. They do not authenticate a real customer.
- During the network check, six rate sources returned usable observations. The PLN endpoint did not respond and the KZT response had no usable current value. Check the timestamp before applying a cached observation, or enter the contract rate manually.

### Stable upgrade

On an Android 15 emulator, the signed 1.7.1 APK (code 130) launched successfully. Installing 2.0.0 (code 201) in place preserved the first installation timestamp. The updated app launched and remained running during the smoke check. This check covers package compatibility and startup. Saved-deal round trips were verified separately with synthetic data.

[Android tests](https://github.com/smokingjohnny13-rgb/b2b-financial-calculator/actions/runs/52979078432/job/164033520297) · [Firestore](https://github.com/smokingjohnny13-rgb/b2b-financial-calculator/actions/runs/52979078432/job/164033520747) · [Signed APK](https://github.com/smokingjohnny13-rgb/b2b-financial-calculator/actions/runs/52979078432/job/164033520752) · [Upgrade rerun](https://github.com/smokingjohnny13-rgb/b2b-financial-calculator/actions/runs/52980510044)

The first upgrade job timed out before Android connected. The successful run used the same APK, verified by checksum, with an explicit emulator port and device selection.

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
sha256sum NotaBigDeal-v2.0.0.apk
apksigner verify --verbose --print-certs NotaBigDeal-v2.0.0.apk
zipalign -c -P 16 4 NotaBigDeal-v2.0.0.apk
```

The stable app uses package `com.aistudio.bigdeal.xvrkqp`. Builds marked NotaBigDeal Test use a separate package ending in `.qa` with isolated storage. Use the stable APK to update an existing stable installation.
