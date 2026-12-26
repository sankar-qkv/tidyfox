<p align="center"><img src="media/banner.png" alt="Tidyfox: tidy your phone by saying what you need. Fully offline."></p>

<p align="center">
  <a href="https://github.com/sankar-qkv/tidyfox/releases/latest"><img src="https://img.shields.io/github/v/release/sankar-qkv/tidyfox?color=FF9A52" alt="Latest release"></a>
  <a href="https://github.com/sankar-qkv/tidyfox/actions/workflows/build.yml"><img src="https://github.com/sankar-qkv/tidyfox/actions/workflows/build.yml/badge.svg" alt="Build status"></a>
  <a href="https://github.com/sankar-qkv/tidyfox/releases"><img src="https://img.shields.io/github/downloads/sankar-qkv/tidyfox/total?label=downloads&color=FF9A52" alt="Total downloads"></a>
  <img src="https://hits.sh/github.com/sankar-qkv/tidyfox.svg?label=views&color=644F88" alt="Page views">
  <img src="https://img.shields.io/badge/Android-11%2B-644F88" alt="Android 11 or later">
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-GPL--3.0-40325C" alt="License: GPL-3.0"></a>
</p>

Tidyfox is an open-source file organizer for Android that understands requests in everyday language. It finds documents by what they say, and moves, archives or trashes files once you have reviewed and confirmed the list. All processing takes place on the device, and the app has no internet permission.

<p align="center"><a href="media/demo.mp4"><img src="media/demo-requests.gif" width="880" alt="Tidyfox answering everyday requests: finding a lease agreement, finding files about solar panels, moving train tickets and archiving last year's invoices"></a></p>

<p align="center"><a href="https://github.com/sankar-qkv/tidyfox/releases/latest/download/tidyfox.apk"><img src="https://img.shields.io/badge/Download_for_Android-FF9A52?style=for-the-badge&logo=android&logoColor=white" height="44" alt="Download for Android"></a></p>

<p align="center">Free, for Android 11 and later. No account, no ads, no internet access.<br><a href="https://github.com/sankar-qkv/tidyfox/releases/latest">github.com/sankar-qkv/tidyfox/releases/latest</a></p>

## Contents

- [Features](#features)
- [Example requests](#example-requests)
- [Screenshots](#screenshots)
- [Installation](#installation)
- [Privacy and safety](#privacy-and-safety)
- [Supported files and languages](#supported-files-and-languages)
- [Building from source](#building-from-source)
- [Project structure](#project-structure)
- [Contributing](#contributing)
- [License](#license)

## Features

- **Requests in everyday language.** Type, date, size, place and subject are read from one sentence.
- **Search by words, by meaning and by file name.** Results open at the matching page, and scanned pages are included.
- **Topics.** Files on the same subject are grouped and named automatically.
- **Duplicate detection.** Identical files are listed together, separately from files that are only similar.
- **Name suggestions.** Files such as `scan_0042.pdf` receive a readable name based on their contents, if you accept it.
- **Storage overview.** The largest files are listed first.
- **Reminders.** A new download can be given a date after which you no longer need it.

## Example requests

| Request | Result |
| --- | --- |
| Where did I save my lease agreement? | Finds the document in any folder |
| What do I have about solar panels? | Searches the contents of files as well as their names |
| I need the slides from last month | Filters by file type and date |
| Which videos are the biggest? | Lists videos, largest first |
| Please move my train tickets to Documents/Travel | Prepares the move and creates the folder if needed |
| Can you archive the invoices from last year? | Packs the files into one verified zip archive |
| Get rid of duplicate invoices | Selects the spare copies and keeps one of each |
| Help me clean up PDFs over 50 MB | Lists large PDFs for review |
| Give better names to my WhatsApp files | Suggests a name for each file |

Requests that change files always open a review page first.

## Screenshots

<table>
  <tr>
    <td align="center" width="25%"><img src="media/home.png" alt="Home page with a text field for requests"><br>Home</td>
    <td align="center" width="25%"><img src="media/find.png" alt="Five files found about renewable energy"><br>Search results</td>
    <td align="center" width="25%"><img src="media/moved.png" alt="Confirmation that four files were moved, with an Undo button"><br>Confirmation</td>
    <td align="center" width="25%"><img src="media/topic.png" alt="A topic containing five files about renewable energy"><br>Topic</td>
  </tr>
</table>

## Installation

**Requirements:** Android 11 or later and about 150 MB of free space.

1. Download [tidyfox.apk](https://github.com/sankar-qkv/tidyfox/releases/latest/download/tidyfox.apk) on your phone and open it.
2. If Android asks, allow installs from your browser.
3. Open Tidyfox and grant access to your files.

If Android reports that the app is not compatible, use [tidyfox-older-phones.apk](https://github.com/sankar-qkv/tidyfox/releases/latest/download/tidyfox-older-phones.apk). All versions and their checksums are listed under [Releases](https://github.com/sankar-qkv/tidyfox/releases).

Files can be found by name, type and date immediately. Reading their contents takes longer the first time, and search by meaning is prepared while the phone is charging, so leaving it on the charger overnight is recommended.

## Privacy and safety

- **No network access.** The app does not request the internet permission, and every build verifies this.
- **Explicit confirmation.** No file is moved, archived, renamed or trashed without your approval.
- **Recoverable changes.** Trashed files are kept in `Tidyfox/.trash/` for 30 days. Changes are recorded and can be undone.
- **Accurate labels.** Android records when a file was modified, not when it was last viewed. Tidyfox therefore reports only "not modified since".

### Why the app requests access to all files

Documents are stored in many shared folders, such as Downloads, WhatsApp and Documents, which Android's media library does not fully cover. Google Play restricts this permission, so Tidyfox is distributed through GitHub. As an alternative, you can select individual folders. Tidyfox can then search those files but not change them.

## Supported files and languages

- **Contents:** PDF, PowerPoint (PPTX), Word (DOCX), plain text and Markdown.
- **Search by meaning:** languages written in the Latin or Greek alphabet and the major scripts of India.
- **Other scripts:** files are found by word and by name.

## Building from source

Building requires JDK 21 or newer (developed with JDK 25) and the Android SDK with API level 37.

```
./gradlew test assembleDebug
```

| Option | Effect |
| --- | --- |
| `-Ptidyfox.splitApks=true` | Builds a smaller APK for each processor type |
| `-Ptidyfox.emulator=true` | Adds support for the Android emulator |

To sign release builds, create a `keystore.properties` file in the project folder with `storeFile`, `storePassword`, `keyAlias` and, if it differs, `keyPassword`. Git ignores this file.

The first build downloads the search model (about 120 MB) and verifies it against a pinned SHA-256 checksum. The app itself never downloads anything.

## Project structure

| Module | Responsibility |
| --- | --- |
| `app` | User interface |
| `core` | Shared types and the database |
| `scanner` | Finds files and detects changes |
| `extract` | Reads text from documents and scanned pages |
| `index` | Search by words and by meaning |
| `analyzers` | Requests, topics, copies and name suggestions |
| `actions` | Moving, archiving, trashing and undoing; the only module that changes files |
| `photos` | Photo library scanning, not part of the released features |

## Contributing

Bug reports and suggestions are welcome in the [issue tracker](https://github.com/sankar-qkv/tidyfox/issues). If a request was misunderstood, please include its exact wording and leave out any private information. Pull requests should pass `./gradlew test`.

## License

Tidyfox is licensed under the [GNU General Public License v3.0](LICENSE).

Search by meaning uses [multilingual-E5-small](https://huggingface.co/intfloat/multilingual-e5-small) and [ONNX Runtime](https://github.com/microsoft/onnxruntime), both under the MIT license.
