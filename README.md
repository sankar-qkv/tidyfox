# Tidyfox

**Work in progress.** Not ready for daily use yet.

Tidyfox is an Android app that tidies up the documents piling up on your phone: lecture PDFs, slide decks, notes, scanned pages. It finds what is taking up space, groups related files, and helps you archive or clean them up, safely.

## The privacy promise

- **Fully offline.** The app has no internet permission at all; the build checks this. Nothing it reads can leave your phone.
- **Nothing is deleted outright.** Trashed files sit in `Tidyfox/.trash/` for 30 days, and every change is journaled so it can be undone.
- **You see everything first.** No file is moved, archived or trashed until you have reviewed the list and confirmed it.
- **Honest labels.** Android records when a file was modified, not when it was opened, so Tidyfox says "not modified since", never "not opened since".

## What works today

- Scans shared storage (with all-files access) or folders you pick (read-only), skipping `Android/data`, `Android/obb` and hidden folders. Rescans only look at what changed.
- Storage overview: totals for PDFs, slides, documents and other files, and the 20 largest files.
- Pick files by hand, then archive them into a verified zip or move them to Tidyfox's trash. Every batch can be undone from Trash and archive.
- Reads the text of PDFs, slides, Word files and notes in the background, page by page, and reads scanned pages and pictures of text with on-device OCR while the phone charges. A read cut short by the system is retried.
- Preview cards for every document: a picture of the first page, a title, the page count and five key phrases, without opening the file. Titles come from the document itself (its title property, the largest text on the first page, the first slide, a heading), skip headers that many files share, and add the subject to generic ones like "Module 3". Open the file in your viewer app or show it in its folder from there.
- Search by word, by meaning and by file name at once. Each result shows the page that matched with the words highlighted, and opens at that page. Word and name search work right away; search by meaning is prepared while the phone charges.

Grouping and suggestions come next.

## Why all-files access?

Documents live all over shared storage (Downloads, WhatsApp, Documents, course folders), not just in the media store, so reading them needs all-files access. Google Play restricts this permission, so Tidyfox is meant for GitHub and F-Droid releases. If you would rather not grant it, pick folders instead: Tidyfox can then show those files but not change them.

## Building

Requires JDK 21 or newer (developed with 25) and the Android SDK (compileSdk 37). Minimum Android version: 11.

```
./gradlew test assembleDebug
```

The first build downloads the search model (about 120 MB) and checks it against a pinned SHA-256. The app itself never downloads anything.

## License

GPL-3.0. See [LICENSE](LICENSE).

Search by meaning uses [multilingual-E5-small](https://huggingface.co/intfloat/multilingual-e5-small) and [ONNX Runtime](https://github.com/microsoft/onnxruntime), both under the MIT licence.
