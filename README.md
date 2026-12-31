# 📇 Cardex

![License: MIT](https://img.shields.io/badge/License-MIT-800000.svg)
&nbsp;&nbsp;
![release: 1.3.0](https://img.shields.io/badge/release-1.3.0-blue.svg)

<img src="fastlane/metadata/android/en-US/images/icon.png" alt="Cardex" width="50">

Cardex is a **visiting card scanner** for Android.
Scan both sides of a card, let the app read the details, and keep every card searchable on your phone.

## 📇 What is it?

- 📷 Scan — Finds the card's edges, captures it when held steady, and straightens it; front and back. You can correct the outline before anything is cropped.
- 🔍 Reads the card — Fills in name, job title, company, phones, emails, websites and address with on-device text recognition, in English and বাংলা, even in poor light.
- ✏️ Reviewable — Check and correct the details before they are saved.
- 🗂️ Searchable — Find a card by any word printed on it.
- 📞 Actionable — Call, email, open the website or the address on a map, or add to contacts.
- 📤 Shareable — Send a card's photos and details to WhatsApp, Messenger, Telegram, mail or any other app; tap the card to send just that side.
- 🔐 Private — Cards stay on your device. No account needed.
- 🔄 Git sync (optional) — Keep cards in your own git repository and in step across devices, end-to-end encrypted with your passphrase, or as readable files if you prefer.
- 🌐 বাংলা — The whole app is available in Bangla.

> Cardex uses Google Play services for text recognition, so it needs a device with Play services.

## 📋 Requirements

| | |
|---|---|
| Android | 7.0 (API 24) or newer; git sync needs 8.0 (API 26) or newer |
| Google Play services | for English text recognition |
| Camera | to scan cards (you can import photos instead) |
| Internet | Cardex itself uses it only for git sync. Google Play services downloads the English text model once, on first use; after that, scanning and reading work offline |

## 🔄 Git sync and encryption

Sync is optional and off until you connect a repository.

- Works with any git host over HTTPS with a personal access token (GitHub, GitLab, Gitea, Bitbucket…).
- Two-way: cards added, edited or deleted on any device reach the others; the later change wins.
- **Pull** and **Push** are separate: pull only changes the phone, push only changes the repository.
- **Protected deletions.** A card deleted on the phone is removed from the repository only on a manual push, after you unlock with the phone's screen lock. Automatic sync never sends deletions, and a pull brings back a card deleted by mistake.
- **End-to-end encrypted, by default.** Every card and photo is encrypted on the device with AES-256-GCM before upload, using a key derived from your passphrase (PBKDF2-HMAC-SHA256). The repository only holds unreadable `.cdx` files. Neither the git host nor anyone with access to the repository can read your cards.
- The passphrase is never stored. The derived key and the token are sealed with a key in the Android Keystore and left out of backups.
- The passphrase cannot be recovered. Keep it safe.
- **Or unencrypted, if you choose.** Turn **Encrypt cards** off when connecting, and the repository holds each card as a readable JSON file and the photos as `.jpg`, so you can browse them on your git host or use them elsewhere. Anyone who can see the repository can then read your cards: use a private repository. The choice is made once per repository.

See [USAGE.md](USAGE.md#git-sync) for setup, and [SECURITY.md](SECURITY.md#how-synced-cards-are-protected) for details.

## 📥 Download

Download the latest APK from the [Releases](https://github.com/rootminusone8004/Cardex/releases/).

## 🧰 Build the app from Source

Want to build Cardex yourself? See the [BUILD\_INFO.md](BUILD_INFO.md) file for full instructions.

## 📖 How to Use

New to Cardex? Check out the [USAGE.md](USAGE.md) file for a quick guide.

## 🤝 Contribute

We welcome your contributions! You can:
- ✨ Add features or fix bugs via a <a href="https://docs.github.com/en/pull-requests/collaborating-with-pull-requests/proposing-changes-to-your-work-with-pull-requests/creating-a-pull-request" target="_blank">pull request</a>.
- 🌍 Help translate Cardex into your language.
- 💡 Suggest ideas or improvements.

## 🧩 Third-party components

- [Tesseract OCR](https://github.com/tesseract-ocr/tesseract) via [Tesseract4Android](https://github.com/adaptech-cz/Tesseract4Android) — Apache-2.0
- Bangla model `ben.traineddata` from [tessdata_fast](https://github.com/tesseract-ocr/tessdata_fast) — Apache-2.0
- Google ML Kit text recognition (Google Play services)
- [JGit](https://www.eclipse.org/jgit/) for git sync — EDL-1.0 (BSD-3-Clause)
- AndroidX WorkManager for background sync — Apache-2.0
- AndroidX Biometric for confirming deletions with the screen lock — Apache-2.0
- [Git Logo](https://git-scm.com/downloads/logos) by Jason Long, used for the sync button — CC BY 3.0

## 🔒 Security

If you find a security vulnerability or have a security concern, please see our [SECURITY.md](SECURITY.md) for guidance on how to report it responsibly.
