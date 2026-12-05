# Repository Guidelines

## Project Structure & Module Organization

This is a single-module Android project named `NB4A`; `settings.gradle.kts` includes only `:app`. Kotlin and Java sources live in `app/src/main/java`, AIDL contracts in `app/src/main/aidl`, Android resources in `app/src/main/res`, and bundled runtime assets in `app/src/main/assets`. Room schema snapshots are stored in `app/schemas` and should be updated with database migrations. The Go-based core is under `libcore`, with related build scripts in `buildScript/lib`. Shared Gradle setup lives in `buildSrc/src/main/kotlin/Helpers.kt`.

External modules:
- `../sing-box` - proxy core source specified in `libcore`'s `go.mod`, access without sandbox is ALLOWED.
- `../amneziawg-go` - AmneziaWG fork used in `../sing-box`, read-only access unless task requires changes there.
- `../libneko` - used by `libcore`, read-only access unless task requires changes there.

Any `../sing-box` edits are ALLOWED EXPLICITLY when task requires to do so.

## Working with GitHub

Use `gh` CLI tool to interact with repository. Do not try web search.

## Build, Test, and Development Commands

### Android app

- `./gradlew assembleOssDebug` builds a local debug APK for the `oss` flavor.
- `./gradlew assembleFdroidRelease` builds the F-Droid release variant; release signing uses `local.properties` or matching environment variables.
- `./gradlew lintOssDebug` runs Android lint. Lint is configured with all warnings enabled and warnings treated as errors.
- `./gradlew clean` removes Gradle build outputs.
- `bash buildScript/lib/core.docker.sh` rebuilds `libcore` in Docker, as documented in `BUILDING.md`.

Use Android Studio for device runs and debugging, selecting the needed flavor (`oss`, `fdroid`, `play`, `plus`, or `preview`).

Run ALL builds without sandbox and with Android Studio's Java:
- `/opt/android-studio/jbr` - contains `bin` directory with all java-related tools

### Android Virtual Device workflow

Codex is explicitly allowed to use the locally configured Android Virtual Device for deploy-and-test loops. This includes starting the emulator, installing debug builds, driving the UI, changing app configuration, taking screenshots, reading the rendered UI hierarchy, using `adb`, `logcat`, emulator console/serial access, and repeating rebuild/redeploy/retest cycles as needed. Keep device inspection scoped to this app and the active test; do not dump broad unrelated logs or device data.

Debug info:
- Main debug app id: `com.nb4a.plus.debug` (`PACKAGE_NAME=com.nb4a.plus` plus debug suffix `debug`)
- Useful tools: `~/Android/Sdk/emulator/emulator`, `~/Android/Sdk/platform-tools/adb`, `~/Android/Sdk/cmdline-tools/latest/bin/avdmanager`

Use the currently configured AVD only. Before emulator work, verify it exists:
```
export ANDROID_HOME=~/Android/Sdk
export ANDROID_SDK_ROOT=~/Android/Sdk
export JAVA_HOME=/opt/android-studio/jbr
export PATH="$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$ANDROID_HOME/cmdline-tools/latest/bin:$JAVA_HOME/bin:$PATH"

emulator -list-avds
```
If there are more than one AVD's - use the active one. If multiple are active - use the first active. 

To start the configured AVD when it is not already active:
```
nohup "$ANDROID_HOME/emulator/emulator" -avd AVD_NAME > /tmp/nb4a-emulator.log 2>&1 &
adb wait-for-device
while [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" != "1" ]; do sleep 2; done
adb devices -l
```

Build and deploy the debug app without sandbox:
```
JAVA_HOME=/opt/android-studio/jbr ./gradlew installOssDebug
adb shell monkey -p com.nb4a.plus.debug 1
```
If the Gradle install task is unavailable, build then install the APK explicitly:
```
JAVA_HOME=/opt/android-studio/jbr ./gradlew assembleOssDebug
adb install -r app/build/outputs/apk/oss/debug/*.apk
adb shell monkey -p com.nb4a.plus.debug 1
```

Manual checks may use:
```
adb shell input tap X Y
adb shell input swipe X1 Y1 X2 Y2 DURATION_MS
adb shell input text 'escaped_text'
adb shell input keyevent KEYCODE_BACK
adb exec-out screencap -p > /tmp/nb4a-screen.png
adb shell uiautomator dump /sdcard/window.xml
adb pull /sdcard/window.xml /tmp/nb4a-window.xml
adb logcat -c
adb shell pidof com.nb4a.plus.debug
adb logcat -d -v time --pid="$(adb shell pidof com.nb4a.plus.debug | tr -d '\r')"
```
Prefer targeted `logcat` by app pid or relevant tags after clearing the buffer; avoid collecting large unrelated logs. Use screenshots and `uiautomator` XML together to detect obvious rendering, navigation, and layout problems. Low-level `adb shell`, emulator console, and serial-style debugging are allowed when useful, but keep commands focused on the app/debugging task.

The intended loop after app changes is:
1. Build the relevant debug variant.
2. Start or reuse AVD.
3. Deploy the debug APK.
4. Exercise the changed behavior manually with clicks/text/config changes.
5. Inspect screenshots, UI hierarchy, and targeted logs/metrics.
6. If bugs or incorrect behavior are found, update the code and repeat the loop.

Important: don't test in AVD unless user asks for that.

### libcore

Should be rebuilt without sandbox and only when changes were made either to `libcore` or to `../sing-box` or both.

Host-side `go test` for `libcore` is expected to fail at link time with Cronet/adblock native libraries. Run libcore Go checks inside the dockerized adblock/Cronet environment only.

Use the same image shape as `../sing-box/Makefile.plus`'s `test-adblock-cronet` target. A local copy exists at `libcore/Dockerfile.plus` for discoverability:
```
docker build -f libcore/Dockerfile.plus -t nb4a-libcore-plus:go1.26.6 .
```

Then run libcore tests from the workspace root mount, preparing the adblock bridge/resources in `../sing-box` before testing `libcore`:
```
docker run --rm --platform linux/amd64 \
  -v "$(cd .. && pwd)":/workspace \
  -v "$HOME/.cache/sing-box-adblock/go-build":/root/.cache/go-build \
  -v "$HOME/.cache/sing-box-adblock/go-mod":/go/pkg/mod \
  -v "$HOME/.cache/sing-box-adblock/cargo-registry":/opt/cargo/registry \
  -v "$HOME/.cache/sing-box-adblock/cargo-git":/opt/cargo/git \
  -v "$HOME/.cache/sing-box-adblock/adblock-bridge-target":/workspace/sing-box/common/adblock/bridge/target \
  -w /workspace/NekoBoxForAndroid/libcore \
  nb4a-libcore-plus:go1.26.6 \
  bash -c 'set -eo pipefail
    export PATH=/opt/cargo/bin:/usr/local/go/bin:/go/bin:$PATH
    git config --global --add safe.directory /workspace/sing-box
    git config --global --add safe.directory /workspace/NekoBoxForAndroid
    git config --global --add safe.directory /workspace/adblock-rust
    git config --global --add safe.directory /workspace/adblock-resources
    git config --global --add safe.directory /workspace/uBlock
    cd /workspace/sing-box
    make -f Makefile.plus adblock-rust-build adblock-resources-generate \
      ADBLOCK_RUST_DIR="../adblock-rust" \
      ADBLOCK_RESOURCES_DIR="../adblock-resources" \
      UBLOCK_DIR="../uBlock" \
      ADBLOCK_CARGO_TARGET_DIR="/workspace/sing-box/common/adblock/bridge/target"
    BASE_LDFLAGS="$(cat release/LDFLAGS)"
    export CC=clang CGO_ENABLED=1 GOOS=linux GOARCH=amd64 CGO_LDFLAGS="-fuse-ld=lld"
    export TAGS="$(cat release/DEFAULT_BUILD_TAGS_OTHERS),with_adblock,with_adblock_cronet,with_quic,with_purego,with_naive_outbound,with_awg,with_trusttunnel_cronet"
    CRONET_LIB_DIR="$(go list -f "{{.Dir}}" -tags "$TAGS" github.com/sagernet/cronet-go/lib/linux_amd64)"
    export LD_LIBRARY_PATH="$CRONET_LIB_DIR${LD_LIBRARY_PATH:+:$LD_LIBRARY_PATH}"
    cd /workspace/NekoBoxForAndroid/libcore
    go test -count=1 -tags "$TAGS" -ldflags "$BASE_LDFLAGS -linkmode=external -extldflags \"-fuse-ld=lld -lm -no-pie\"" ./...
  '
```

If `../sing-box` was not changed - simply rebuild like this:
1. Run `bash buildScript/lib/assets.sh` only ONCE in the session.
2. Run this command to rebuild and wait for it to finish:
```
bash buildScript/lib/core.docker.sh
```

After that you can rebuild libcore.

## Coding Style & Naming Conventions

Kotlin uses the official Kotlin style (`kotlin.code.style=official`) with JVM target 1.8. Follow existing package organization under `io.nekohasekai.sagernet`; keep class names in `UpperCamelCase`, methods and properties in `lowerCamelCase`, and XML resources in `lower_snake_case`. Prefer existing helpers and patterns in nearby files before adding new abstractions. Do not commit local secrets from `local.properties`.

### Android app

When working with the UI:
- Avoid `is not attached to context` errors when writing new UI code.
- Add compatibility with navbar buttons (shouldn't overlap) when adding new UI.
- Use theme colors instead of hardcoded colors when possible.
- Design new activities to be compatible with different screens and screen orientations.

When adding new UI elements:
- If the target has UI elements with icons then new elements must have proper icons too.
- Add English and Russian translations for all text. Don't use hardcoded strings.
- Any new / edited elements must use Material You.

When working with global app settings:
- Always register new settings in proper categories in `app/src/main/java/io/nekohasekai/sagernet/ui/SettingsPreferenceFragment.kt`
- Always add proper icons and translations for new settings.
- If new setting opens another activity then back nav button / back gesture / any activity that goes back should return to the same global settings category, not to the main global settings with categories.

## Testing Guidelines

There are currently no dedicated `app/src/test` or `app/src/androidTest` directories. When adding tests, use standard Android locations: JVM tests in `app/src/test` and instrumentation tests in `app/src/androidTest`. Name test classes after the unit under test, for example `ProfileManagerTest`. Run relevant checks with `./gradlew testOssDebugUnitTest` for JVM tests and `./gradlew connectedOssDebugAndroidTest` for device tests.

### Manual subscription testing

Use `subs.json` for AVD testing when subscription data is needed. This file is intentionally ignored by git and must never be committed, printed, summarized, or shared. Only read the minimum needed fields locally during a test.

`subs.json` contains an array of objects with:
- `type`: `normal` for stable working servers, or `flaky` for subscriptions that may include dead/down servers.
- `url`: subscription URL to import.

Manual usage in the app:
1. Launch the app on AVD.
2. If the app asks for country on first start, choose `Other`, `Russia`, or `China`; this only affects Routing defaults.
3. Open Groups activity.
4. Put one selected `url` from `subs.json` into the AVD/app clipboard or enter it into the subscription import flow without exposing it in chat or logs.
5. Use import from clipboard in Groups activity.
6. Update the new group servers and verify the behavior under test.

For clipboard/input, prefer a host clipboard bridge if available (`wl-copy` exists on this machine), or use carefully escaped `adb shell input text` only when it will not corrupt the URL. Do not add helper files containing subscription URLs to the repository.

## Commit & Pull Request Guidelines

Use short conventional-style subjects such as `fix: tighten VpnService teardown` or `feat: decouple traffic updates from notification`. Keep commits focused and use `fix:`, `feat:`, `chore:`, or similar prefixes. Pull requests should describe the behavior change, list the variants tested, link related issues when available, and include screenshots for visible UI changes.

## Security & Configuration Tips

Signing values are read from `local.properties` or environment variables including `KEYSTORE_PASS`, `ALIAS_NAME`, and `ALIAS_PASS`. Keep keystore credentials out of commits. Treat bundled assets and generated database schemas as reviewable artifacts, not incidental build output.

---

# Core upgrade & CI workflow (NekoBox+ fork) — added after the 1.15 upgrade

This section documents operational knowledge that is **not** visible from the code. Read it before
touching the proxy core or the build pipeline; almost every expensive mistake so far came from
missing one of these points.

## The core is reconstructed, not cloned

`buildScript/lib/core/get_source_env.sh` pins `COMMIT_SING_BOX` to an **upstream** SagerNet/sing-box
commit and `buildScript/lib/core/core.sh` applies `patches/sing-box.patch` on top of it. There is no
public fork repository: **the fork lives in the patch**.

Consequences:
- Editing `../sing-box` locally changes nothing for CI until `patches/sing-box.patch` is regenerated:
  `git -C ../sing-box diff <pinned-commit> HEAD > patches/sing-box.patch`, keeping the 5-line header
  (`[PATCH] New functionality` / `Base:` / `Target patch commit:`) and the pinned commit in sync.
- Same rule for the other forks (`sing-vmess`, `libneko`, `MasterDnsVPN`, `amneziawg-go`, `utls`,
  `byedpi`): bump `COMMIT_*` in `get_source_env.sh` together with the patch.
- Before committing a regenerated patch, verify it applies:
  `git -C ../sing-box worktree add /tmp/chk <pinned-commit> && git -C /tmp/chk apply --check <patch>`.

## Upgrading the core: checklist

1. **Confirm the feature still exists upstream before choosing a target version.** The singtun (Go
   stack) feature was removed in sing-tun `20261130-…044644`, which made "upgrade" and "keep singtun"
   mutually exclusive for 1.14.7 and produced `unknown stack: go` at runtime. Grep the candidate
   dependency (`sing-tun/stack.go`, `ls | grep stack_go`) *first*.
2. Rebase the fork delta instead of re-merging from scratch:
   `git rebase --onto <newtag> <oldbase> <fork-branch>` — this yields far fewer conflicts than
   re-applying the whole patch (32 vs 75 in the 1.15 case).
3. Resolve conflicts in this order: (a) files upstream **deleted** — delete the fork copy too, the
   feature moved into a library or another package; (b) files upstream **rewrote** — take upstream and
   re-apply only the fork's small deltas; (c) fork-only files — keep, then fix their API calls.
4. Align dependencies to the new tag's `go.mod` (`sing`, `sing-tun`, `sing-quic`, `sing-openvpn`,
   `sing-openconnect`, `tailscale`, `wireguard-go`). A stale pin shows up as `undefined: http.NewReader`,
   `tun.InterfaceChanged` ….
5. Compile with the **CI tag set** (see `ci.yml`), then fix every error. Same-tag compile is the only
   honest signal before pushing.

## Verification ladder (cheapest first — do not jump to CI)

| Step | Command | Catches |
|---|---|---|
| 1 | `go build ./...` in `../sing-box` with CI tags | most API drift |
| 2 | `go build -tags with_gvisor,with_quic ./experimental/adblock/` (stub engine, **no** `with_adblock`) | adblock code, which needs Rust resources that only CI has |
| 3 | `go build ./protocol/<area>/...` in `libcore` | libcore per-area breakage |
| 4 | `grep -rn "\.OldFieldName" --include=*.go .` after any struct rename | the class of miss that broke CI twice (`ConnectionOwner.ProcessPath`, `AndroidPackageNames`) |
| 5 | `go mod download <mod>` after editing `libcore/go.mod` | missing `go.sum` entries (the juicity failure) |
| 6 | CI (`gh workflow run` / push) | Android/cgo/cronet-only breakage |

Local `libcore` builds segfault (exit 139) on this machine under memory pressure; prefer steps 2–5 and
let CI do step 6. A full `go build` of `libcore` is **not** a prerequisite for pushing a core patch.

## Build & release policy

- Builds happen on GitHub Actions only (`RwHwGXNEQdNUk/nbplus-build`, branch `singtun-go-stack`).
  Note: the `RwHwGXNEQdNUk/NekoBoxForAndroid` fork has Actions disabled by GitHub — do not retry there.
- Debug builds keep `applicationIdSuffix = "debug"` (`NK_NO_SUFFIX` must stay `0`) and are signed with
  the checked-in `buildScript/debug.keystore`, so consecutive CI APKs install over each other.
- The main package `com.nb4a.plus` is **not** to be replaced unless the user asks explicitly.
- Artifact downloads from the blob host often die mid-transfer; `build-output` branch (published by CI)
  is the reliable path, and `gh api .../artifacts/<id>/zip` returns 403 on the redirect.

## Known API drift (1.14.3 → 1.15.0-alpha.16)

| Area | Change |
|---|---|
| `adapter.ConnectionOwner` | `ProcessPath string` → `ProcessPaths []string`, `AndroidPackageNames` → `PackageNames` |
| `adapter.PlatformInterface` | new `UsePlatformAutoRedirect()` / `CreateAutoRedirect()`; bridge + auto-redirect sessions |
| `adapter.Referrer` | `References() []string` → `([]string, []string)` |
| `option.DefaultHeadlessRule.IPCIDR` | `[]string` → `badoption.Listable[*badoption.Prefixable]` |
| `experimental/cachefile` | rewritten; `NewReadOnly` restored by this fork in `cache.go` (bbolt lock semantics on Android) |
| transports | wireguard/openvpn/openconnect/masque ship their own device stacks; the fork's hand-ported forward engine was dropped |
| `protocol/masque` | `RegisterOutbound` → `RegisterEndpoint` |
| `sing-tun` | Go stack present in `20261126`, removed in `…044644`, restored in `…054406` (1.15) |

## Token & context economy

- Read a file before editing it, but prefer `grep -n` / `sed -n 'a,bp'` over dumping whole files.
- Regenerate patches from git, never paste them into the conversation.
- Long command output: redirect to a file and `grep`/`tail` it; do not echo the whole log.
- Delegate self-contained research or an isolated port to a subagent so its browsing stays out of the
  main context.

## UI taste baseline

- Spacing: 4dp grid, screen padding 16dp, list row height 56/64dp, section gap 24dp.
- Type: Material 3 scale only (`titleLarge` 22sp, `bodyLarge` 16sp, `labelMedium` 12sp); never ad-hoc sizes.
- Colour: `MaterialTheme.colorScheme` tokens only; check contrast ≥ 4.5:1 for body text.
- Motion: 150–300 ms, `decelerate` for entering, `accelerate` for leaving, stagger 30 ms per row;
  the Shizuku menu reference (duration `clamp(max(w,h)/4096*1000, 150, 300)`, alpha 200 ms, translation
  20 % of row height over 275 ms) is the house style for reveals.
- Every new surface must look right in light/dark, portrait/landscape, and with 3-button navigation.
