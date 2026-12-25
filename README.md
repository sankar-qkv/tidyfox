<p align="center"><img src="media/banner.png" alt="Tidyfox: tidy your phone by saying what you need. Fully offline."></p>

<p align="center">
  <a href="https://github.com/sankar-qkv/tidyfox/actions/workflows/build.yml"><img src="https://github.com/sankar-qkv/tidyfox/actions/workflows/build.yml/badge.svg" alt="Build status"></a>
  <img src="https://img.shields.io/badge/Android-11%2B-FF9A52" alt="Android 11 or later">
  <img src="https://img.shields.io/badge/internet-never-644F88" alt="Never uses the internet">
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-GPL--3.0-40325C" alt="License: GPL-3.0"></a>
</p>

<h3 align="center">Your Downloads folder is a mess. Tell the fox.</h3>

<p align="center"><a href="https://github.com/sankar-qkv/tidyfox/releases/latest/download/tidyfox.apk"><b>Download for Android</b></a></p>

<p align="center">
  <a href="#-try-saying">Try saying</a> &nbsp;|&nbsp;
  <a href="#-how-it-works">How it works</a> &nbsp;|&nbsp;
  <a href="#-get-the-app">Get the app</a> &nbsp;|&nbsp;
  <a href="#-questions">Questions</a> &nbsp;|&nbsp;
  <a href="#-build-it-yourself">Build it</a>
</p>

<p align="center"><a href="media/demo.mp4"><img src="media/demo-requests.gif" width="880" alt="Tidyfox answering everyday requests: finding a lease agreement, finding files about solar panels, moving train tickets and archiving last year's invoices"></a></p>

## 💬 Try saying

No menus and no keywords to learn. Type it the way you would say it to a friend.

| You say | The fox |
| --- | --- |
| *"Where did I save my lease agreement?"* | finds it, whichever folder it is in |
| *"What do I have about solar panels?"* | reads inside your files, so it even finds `scan_0042.pdf` |
| *"I need the slides from last month"* | knows what slides are, and when last month was |
| *"Which videos are the biggest?"* | puts the largest first |
| *"Please move my train tickets to Documents/Travel"* | lines them up and makes the folder |
| *"Can you archive the invoices from last year?"* | packs them into one zip and checks it |
| *"Get rid of duplicate invoices"* | keeps one of each and trashes the spare copies |
| *"Help me clean up PDFs over 50 MB"* | shows the big ones, you choose which go |
| *"Give better names to my WhatsApp files"* | suggests names you can actually read |

In a hurry? Just **solar panels** works too.

## 🦊 How it works

<table>
  <tr>
    <td align="center" width="25%"><img src="media/home.png" alt="Home page asking: What should we tidy?"><br><b>1. Ask</b><br>In your own words</td>
    <td align="center" width="25%"><img src="media/find.png" alt="Five files found about renewable energy"><br><b>2. Look</b><br>It searches inside files</td>
    <td align="center" width="25%"><img src="media/moved.png" alt="Moved 4 files, with an Undo button"><br><b>3. Agree</b><br>Or undo it afterwards</td>
    <td align="center" width="25%"><img src="media/topic.png" alt="A topic with five files about renewable energy"><br><b>4. Relax</b><br>Files sort into topics</td>
  </tr>
</table>

**The fox has rules:**

- 🔒 **It never goes online.** The app has no internet permission at all, and every build checks this.
- ✋ **It never acts alone.** Nothing is moved, archived or trashed until you have seen the list and said yes.
- ↩️ **It lets you change your mind.** Trash keeps files for 30 days, and moves and archives can be undone.

<details>
<summary><b>Everything it can do</b></summary>
<br>

- **Searches by words, by meaning and by file name** at once, and opens a result at the page that matched. Scanned pages are read too.
- **Groups files into topics** and names them. You can rename any topic.
- **Finds copies**, so you can keep one and trash the rest.
- **Suggests better names** for files like `scan_0042.pdf`.
- **Reminds you** about a new download on the day you said you would be done with it.
- **Shows what takes up space**, largest files first.

</details>

## 📲 Get the app

<p align="center"><a href="https://github.com/sankar-qkv/tidyfox/releases/latest/download/tidyfox.apk"><img src="https://img.shields.io/badge/Download_for_Android-FF9A52?style=for-the-badge&logo=android&logoColor=white" height="44" alt="Download for Android"></a></p>

1. Tap the button on your phone, then open the downloaded file.
2. If Android asks, allow installs from your browser.
3. Open Tidyfox and allow access to your files.

It needs Android 11 or later and about 150 MB of space. If your phone says the app is not compatible, use [the version for older phones](https://github.com/sankar-qkv/tidyfox/releases/latest/download/tidyfox-older-phones.apk).

**Give it a night on the charger.** Finding files by name, type and date works right away. Search by meaning gets ready while the phone is charging.

Want to know about updates? Choose **Watch → Custom → Releases** at the top of this page.

## 🤔 Questions

<details>
<summary><b>Can it see my private files? Where do they go?</b></summary>
<br>

It reads your files on the phone, and they stay there. Without internet permission, Android does not let the app send anything anywhere.

</details>

<details>
<summary><b>What if it trashes something I need?</b></summary>
<br>

Open **Trash and archive** and put it back. Trashed files wait in `Tidyfox/.trash/` for 30 days before they are deleted for good.

</details>

<details>
<summary><b>Why does it ask for access to all files?</b></summary>
<br>

Documents live all over shared storage (Downloads, WhatsApp, Documents, your own folders), not just in the media store, so reading them needs all-files access. Google Play restricts this permission, so Tidyfox is released here on GitHub. If you would rather not grant it, pick folders instead: Tidyfox can then show those files but not change them.

</details>

<details>
<summary><b>Which files and languages does it understand?</b></summary>
<br>

It reads PDF, PowerPoint, Word, text and Markdown files. Search by meaning covers languages written in Latin or Greek letters and the major scripts of India. Files in other scripts are found by word and by name.

</details>

<details>
<summary><b>Why does it say "not modified since" and not "not opened since"?</b></summary>
<br>

Android records when a file was changed, not when you last looked at it. The fox does not guess.

</details>

## 🔧 Build it yourself

<details>
<summary><b>Show the steps</b></summary>
<br>

Requires JDK 21 or newer (developed with 25) and the Android SDK (compileSdk 37). Minimum Android version: 11.

```
./gradlew test assembleDebug
```

For smaller APKs, one per phone type, add `-Ptidyfox.splitApks=true`. With `-Ptidyfox.emulator=true` the app also runs on the Android emulator.

To sign release builds, put a `keystore.properties` file with `storeFile`, `storePassword` and `keyAlias` (and `keyPassword`, if it differs) in the project folder. Git ignores it.

The first build downloads the search model (about 120 MB) and checks it against a pinned SHA-256. The app itself never downloads anything.

</details>

## 💜 Help out

Found a bug, or typed something the fox did not understand? [Tell me about it](https://github.com/sankar-qkv/tidyfox/issues/new). The exact words you typed help the most, but please leave out anything private.

## License

GPL-3.0. See [LICENSE](LICENSE).

Search by meaning uses [multilingual-E5-small](https://huggingface.co/intfloat/multilingual-e5-small) and [ONNX Runtime](https://github.com/microsoft/onnxruntime), both under the MIT licence.
