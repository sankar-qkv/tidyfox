<p align="center"><img src="media/banner.png" alt="Tidyfox: tidy your phone by saying what you need. Fully offline."></p>

Tidyfox tidies up the files on your Android phone. Say what you need in your own words, and it finds the files, shows you the list, and moves, archives or trashes them once you agree. It works fully offline.

<p align="center"><img src="media/demo.gif" width="880" alt="Tidyfox finding files about renewable energy, then moving tickets into a travel folder and showing topics"></p>

<p align="center"><a href="media/demo.mp4">Watch the full demo</a></p>

## Get the app

**Not released yet.** Version 1.0 is being tested. It will appear under [Releases](https://github.com/sankar-qkv/tidyfox/releases) as an APK that you download on your phone and tap to install. Until then you can [build it yourself](#building).

It needs Android 11 or later and about 150 MB of space.

## What you can ask

- "Find slides from last month"
- "Find renewable energy"
- "Archive invoices from last year"
- "Move tickets to Documents/Travel"
- "Find my largest videos"

## The privacy promise

- **Fully offline.** The app has no internet permission at all; the build checks this. Nothing it reads can leave your phone.
- **Nothing is deleted outright.** Trashed files sit in `Tidyfox/.trash/` for 30 days, and every change is journaled so it can be undone.
- **You see everything first.** No file is moved, archived or trashed until you have reviewed the list and confirmed it.
- **Honest labels.** Android records when a file was modified, not when it was opened, so Tidyfox says "not modified since", never "not opened since".

## What it does

- **Finds files by what is in them.** Search looks at words, meaning and file names at once, and opens a result at the page that matched. Scanned pages are read too, with text recognition on the phone.
- **Groups files into topics.** Files on the same subject are gathered and named automatically. You can rename any topic.
- **Finds copies.** Files with the same content are listed together, so you can keep one and trash the rest.
- **Suggests better names** for files called something like `scan_0042.pdf`.
- **Reminds you.** Say how long you need a new download, and Tidyfox asks again on that day.
- **Archives and trashes safely.** Archives are checked before the originals go, trash keeps files for 30 days, and both can be undone.

It reads PDF, PowerPoint, Word, text and Markdown files. Search by meaning covers languages written in Latin or Greek letters and the major scripts of India; files in other scripts are found by word and by name.

## Why all-files access?

Documents live all over shared storage (Downloads, WhatsApp, Documents, your own folders), not just in the media store, so reading them needs all-files access. Google Play restricts this permission, so Tidyfox is released here on GitHub. If you would rather not grant it, pick folders instead: Tidyfox can then show those files but not change them.

## Building

Requires JDK 21 or newer (developed with 25) and the Android SDK (compileSdk 37). Minimum Android version: 11.

```
./gradlew test assembleDebug
```

For smaller APKs, one per phone type, add `-Ptidyfox.splitApks=true`. With `-Ptidyfox.emulator=true` the app also runs on the Android emulator.

To sign release builds, put a `keystore.properties` file with `storeFile`, `storePassword` and `keyAlias` (and `keyPassword`, if it differs) in the project folder. Git ignores it.

The first build downloads the search model (about 120 MB) and checks it against a pinned SHA-256. The app itself never downloads anything.

## License

GPL-3.0. See [LICENSE](LICENSE).

Search by meaning uses [multilingual-E5-small](https://huggingface.co/intfloat/multilingual-e5-small) and [ONNX Runtime](https://github.com/microsoft/onnxruntime), both under the MIT licence.
