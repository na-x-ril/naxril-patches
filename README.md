<p align="center">
  <img src="https://reseam.app/logo.svg" width="96" alt="Reseam">
</p>

<h1 align="center">naxril Patches</h1>

<p align="center">
  Reseam patches for TikTok, ported from
  <a href="https://github.com/na-x-ril/onlynazril-patches">onlynazril-patches</a>
  with adjustments for the Reseam runtime.
</p>

> This is the maintained successor to
> [onlynazril-patches](https://github.com/na-x-ril/onlynazril-patches), which is
> final and unmaintained as of v1.8.0.

<p align="center">
  <a href="https://reseam.app/add/?url=https%3A%2F%2Fgithub.com%2Fna-x-ril%2Fnaxril-patches">
    <img src=".github/assets/add-to-reseam.svg" alt="Add to Reseam">
  </a>
</p>

## Compatibility

| App | Package | Versions |
|---|---|---|
| TikTok | `com.zhiliaoapp.musically` | `48.0.3`, `48.0.4`, `48.1.2`, `48.1.3` |
| TikTok (Asia) | `com.ss.android.ugc.trill` | `46.9.3` |

The bundle targets Reseam engine `1.2.0`.

This is the first public port. Behavior and defaults are being aligned with
onlynazril-patches, so expect changes between minor releases.

## Patches

| Patch | What it does |
|---|---|
| AMOLED theme | Turns every dark surface colour black, keeping alpha. |
| Always auto-translate comments | Translates comments as they load with TikTok's own translator. |
| App refresh rate | Sets the app's preferred display refresh rate: Default, 60, 90, or 120 fps. |
| Copy comments without username | Copies only the comment text, without the author name. |
| Custom font | Shows the app in the system font or a font file you choose. |
| Debuggable app | Marks TikTok debuggable so ADB `run-as` can read its private files. Opt-in only; rebuild without it for daily use. |
| Downloads | Saves videos and photos without the watermark when TikTok exposes the download address. |
| Feature flag overrides | Sets TikTok's server settings and experiments by key. |
| Feed filter | Removes ads, survey cards, LIVE items, drama videos, TikTok Shop posts, and videos outside a view- or like-count range from the feed. |
| Fix login | Makes Google and Facebook sign-in work in the patched app. |
| Handle, time & region | Shows @handles, the region, and the post time on feed videos and comments, including comment polls, and copies a handle on hold. |
| Hide CAPTCHA popups | Skips the risk-control puzzle TikTok shows while browsing. |
| Hide search bar under videos | Hides the suggested search bar under videos. |
| Keep screen on | Keeps the display awake while TikTok is open. |
| Keep the refresh rate | Stops TikTok from lowering your screen's refresh rate. |
| No login required | Stops TikTok from forcing you to sign in before you can browse. |
| Pause image search | Hides the image-search entries TikTok shows while a video is paused. |
| Profile background | Answers the gate that carries the profile background. |
| Remove contacts access popup | Stops the friends onboarding dialog that asks for contacts access. |
| Reseam settings button | Adds a button to the Profile tab that opens Reseam Settings. |
| Resume playback | Continues a video from the position TikTok stored, with start and end skips. |
| Speed up only | Holding the like or comment button only speeds the video up. It no longer likes or opens the comments; a tap still does. |
| Streak reminder | Sends a daily reminder and can message chosen chats automatically when TikTok opens or straight from the alarm. Manual mode still waits for a tap. Recipients can be picked from message contacts. |

Most patches have their own setting. After patching, open the gear on the Profile tab to reach them.
No login required, Always auto-translate comments and Remove contacts access popup are always on and have no setting row.

## Install

1. Install [Reseam Manager](https://reseam.app/download/).
2. Open the Add to Reseam link above, or add this repository as a patch source.
3. Download a clean TikTok APK.
4. Select the patches and patch the APK.
5. Install the patched APK.

Do not use a TikTok APK that already contains another patch bundle. Patch a clean APK, or extensions can stack and cause crashes, jank, or duplicate UI.

Reseam does not distribute TikTok or patched APKs. This repository contains patches only.

## Build

Requirements:

- JDK 17
- Android SDK, with `ANDROID_HOME` set
- Reseam CLI `1.2.0` on `PATH`, or `RESEAM_BIN` pointing to it

```bash
./gradlew bundle
reseam bundle list --verbose build/reseam/naxril.reseam
```

Patch a clean APK:

```bash
reseam patch app.apk \
  --bundle build/reseam/naxril.reseam \
  --trust 47f4f2525f5e1fd4fbc79c2badbe91824bfea7eb8bc55b376dd6bc2552f53775 \
  --preset all \
  --output app-patched.apk
```

## Release

Releases are built by `.github/workflows/release.yml` when a `v*` tag is pushed.

One-time setup:

1. Add the bundle signing key as the repository secret `BUNDLE_SIGNING_KEY_B64`:

   ```bash
   base64 -w0 ~/.reseam/bundle-signing.key
   ```

2. Keep the original key file backed up. Replacing it makes every user trust the bundle again.

Release:

```bash
git tag v0.1.0
git push origin v0.1.0
```

The workflow builds and signs the bundle, publishes `naxril.reseam` and `patches.json` as release assets, and updates the patch list in this README.

## Signing key

Bundles are signed with this Ed25519 public key:

```text
47f4f2525f5e1fd4fbc79c2badbe91824bfea7eb8bc55b376dd6bc2552f53775
```

Reseam Manager shows this key before adding the source. Compare it with the value above.

## Credits

- [onlynazril-patches](https://github.com/na-x-ril/onlynazril-patches): upstream behavior, defaults, and portions of patch logic.
- [HushFeed](https://github.com/SysAdminDoc/hushfeed): the notification quick-reply send path the streak reminder follows.

## Acknowledgments

- [Morphe patches template](https://github.com/MorpheApp/morphe-patches-template) and [Morphe patcher](https://github.com/MorpheApp/morphe-patcher): project scaffold and patch-building tooling used by the upstream project. Morphe does not publish the TikTok patches in this bundle; no Morphe TikTok patch code is included.
- [Reseam](https://reseam.app): engine, patch API, settings runtime, and the template this bundle is built from.
- [crimera/dexscope](https://github.com/crimera/dexscope): APK and DEX inspection during development.
- Android SDK and the open-source tools used to inspect and build APKs.

This project is not affiliated with TikTok, ByteDance, Reseam, Morphe, crimera, or the upstream onlynazril project. "Morphe" is referenced only to describe compatibility and lineage, not as part of this project's name or branding.

## License

AGPL-3.0-or-later. See [LICENSE](LICENSE).

Files derived from GPLv3 projects keep their original copyright and license notices. The source repository is not legal advice; check the upstream notices before redistributing derived files.
