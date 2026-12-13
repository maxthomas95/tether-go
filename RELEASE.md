# Releasing Tether Go

This is the source of truth for cutting a Tether Go release. It follows desktop
Tether's process (`RELEASE.md` in the `tether` repository) where that fits an
Android app that is still sideloaded.

## What a release is today

- A **release-signed APK** for sideloading, published as a GitHub
  **pre-release**. Nothing is published to a store.
- From `v0.1.0-beta.5` on, every release is signed with the same Tether Go
  release key (see [Signing](#signing)), so it installs over the previous one
  and keeps saved hosts, keys and sessions. Earlier releases were signed with
  each CI runner's debug key: replacing one of those takes one last uninstall,
  which the release notes explain (the workflow adds it).

## The train

- **`main` is the train.** Everything merges there through a pull request.
- **Betas are save points.** Cut one from main's tip whenever there is
  something to test. They cost nothing and promise nothing.
- **Stable waits for the v0.1 exit gates** in
  `docs/RELEASE_CHECKLIST.md`.

## Versions and tags

- `versionName` in `app/build.gradle.kts` is plain semver (`0.1.0`), with no
  pre-release suffix.
- `versionCode` goes up by one on every release, of any kind.
- Tags: `v{versionName}` for stable, `v{versionName}-{channel}.{N}` for
  pre-releases, where channel is `alpha`, `beta`, `rc` or `hotfix`.
  Lightweight tags, on the squash commit on `main`.
- A beta train keeps its `versionName` and counts `N` up
  (`v0.1.0-beta.3`, `v0.1.0-beta.4`). Start a new `versionName` when the scope
  changes, not for every beta.

## Cutting a release

1. Fetch `github/main` and tags. Check what changed since the last tag and
   that no release-blocking pull request is open.
2. Branch `release/v{version}-{channel}.{N}` from main.
3. Bump `versionCode` (and `versionName` if this starts a new version).
4. In `CHANGELOG.md`, move what is under `## Unreleased` into a new section
   headed exactly `## [{version}-{channel}.{N}] - YYYY-MM-DD` (for stable,
   `## [{version}]`). Leave an empty `## Unreleased` above it. The release
   workflow publishes this section as the release notes and fails if it is
   missing. Preview them with
   `python tools/release/release_notes.py v{version}-{channel}.{N} maxthomas95/tether-go`;
   the script joins the changelog's wrapped lines, which GitHub would
   otherwise show as line breaks.
5. Run `./gradlew test lint assembleDebug assembleRelease`.
6. Push, open a pull request titled `Release v{version}-{channel}.{N}`, and
   wait for the required checks on its exact head. Read the Sonar quality gate
   itself; a finished scan job is not a passing gate.
7. Squash-merge with an explicit subject and body.
8. Tag the merged commit on main and push the tag:

   ```bash
   git fetch github main
   git tag v0.1.0-beta.4 github/main
   git push github v0.1.0-beta.4
   ```

9. The **Release** workflow builds that commit, runs tests and lint, signs
   the APK with the release key, writes `SHA256SUMS`, attests the APK and
   publishes the pre-release. Check the result: tag target, pre-release flag,
   asset names, and

   ```bash
   gh release download v0.1.0-beta.4 --repo maxthomas95/tether-go --dir out
   cd out && sha256sum -c SHA256SUMS
   gh attestation verify tether-go-v0.1.0-beta.4.apk --repo maxthomas95/tether-go
   apksigner verify --print-certs tether-go-v0.1.0-beta.4.apk   # the digest in Signing
   ```

10. Install the published APK on a device and open a session before telling
    anyone it is there.

If the workflow fails after the tag is pushed, fix the cause on main through a
pull request and cut the next number. To retry the same tag without changing
anything, run:

```bash
gh workflow run release.yml --ref v0.1.0-beta.4
```

## What the workflow refuses

- A tag that is not `v{major}.{minor}.{patch}` with an optional
  `-alpha.N`, `-beta.N`, `-rc.N` or `-hotfix.N`.
- A tagged commit that is not on `main`.
- A tag whose version differs from `versionName`.
- A version with no section in `CHANGELOG.md`.
- A missing signing secret, or an APK signed with any certificate other than
  the release key's.

## Signing

- The release key is a PKCS12 keystore, alias `tether-go`, RSA 4096, valid
  until 2056. Its certificate's SHA-256 digest is
  `5ced92c8ff3b28a4d0e6439b0720adba529e40e2e4d540009efc88ced2c83965`, pinned
  in `release.yml` and printed in every release's notes.
- GitHub holds it in the `release` Actions environment as two secrets:
  `TETHER_GO_SIGNING_KEYSTORE` (the keystore, base64) and
  `TETHER_GO_SIGNING_PASSWORD` (its store and key password). Only `v*` tags
  can deploy to that environment, so no branch or pull request workflow can
  read them.
- The `Verified APK build` job runs Gradle without the secrets and uploads an
  unsigned R8 build. The `Sign and attest APK` job checks nothing out and runs
  no project code: it signs with the SDK's `apksigner`, refuses any other
  certificate, then writes `SHA256SUMS` and the attestation. A compromised
  build plugin or dependency never sees the key.
- The maintainer keeps an encrypted backup of the keystore and password
  outside GitHub. Never commit the keystore, add a release signing config to
  Gradle, or sign a build for distribution anywhere but the workflow.
- Never replace the key. Android refuses an update signed with a different
  key, so every user would have to uninstall and lose their saved data. If
  the key leaks, rotate it with a signing lineage (`apksigner rotate`), which
  needs the old key: losing the key and its backup cannot be recovered from.
- To restore the secrets from the backup, run
  `base64 -w0 tether-go-release.p12 | gh secret set TETHER_GO_SIGNING_KEYSTORE --env release`
  and `gh secret set TETHER_GO_SIGNING_PASSWORD --env release`, which prompts
  for the value.
- Debug builds are a separate app, `com.tether.go.dev` ("Tether Go Dev"),
  signed with whichever machine's debug key built them, so they install
  beside a release instead of clashing with it. Install them with
  `adb install --user 0`: plain `adb install` also installs into secondary
  profiles (a work profile, private space or a vendor vault), where a
  leftover copy keeps blocking installs after a launcher uninstall.

## Repository checks

`main` is protected by the `main-protection` ruleset: changes arrive by pull
request, history is linear, and the branch must be up to date with these
checks passing:

| Check | Workflow | What it covers |
| --- | --- | --- |
| `Android build` | `android-ci.yml` | Unit tests, coverage, Android lint, debug APK, unsigned R8 release APK |
| `CodeQL` | `codeql.yml` | Code scanning for Kotlin/Java and workflow files |

Reported on every pull request but not required:

- `SonarQube scan` and the `Gradle checks` aggregate (build plus Sonar quality
  gate). See `docs/SONAR.md`. Review the gate before a release.
- `dependency review`, which fails on a new dependency with a known high
  severity advisory.

Dependabot opens weekly grouped updates for Gradle dependencies and GitHub
Actions. Gradle dependencies reach GitHub's dependency graph through the
`Dependency graph` workflow on main, which is what Dependabot alerts read. It
submits only the dependencies packaged into the APK, so an alert means
something that ships. Advisories against build tooling (the Android Gradle
Plugin and what it pulls in) do not raise alerts; the weekly version updates
are what keep those current.

Before a release, read the open Dependabot alerts and merge or consciously
defer any security update.
