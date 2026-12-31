# Change log

All notable changes to this project are documented in this file.

## [1.3.0] - 01-01-2027

### Added
- encryption is now optional for git sync: turn **Encrypt cards** off when connecting to keep the cards in the repository as readable files, `cards/<id>.json` with the card photos in `images/` as `.jpg`
- a warning when encryption is off, and the sync page shows whether the repository is encrypted
- a clear message when a device connects with encryption on to an unencrypted repository, or the other way round

### Changed
- encryption is chosen once per repository, by the first device that connects to it, and cannot be changed later for that repository; it stays on by default, and encrypted repositories work as before
- Cardex 1.2.0 and earlier refuse an unencrypted repository instead of misreading it

## [1.2.0] - 31-12-2026

### Added
- share a card to WhatsApp, Messenger, Telegram, mail or any other app with the new Share button on the card page: sends the photos of both sides with the card details as text
- tap the card photo to share only the side on show, as a photo alone
- shared photos are named after the card, such as "Rahim Uddin - Front.jpg"

### Changed
- Share replaces Share as text in the card page's menu, which now only holds Delete

## [1.1.0] - 26-12-2026

### Added
- separate **Pull** and **Push** buttons for git sync, in place of Sync now: pull only changes this phone, push only changes the repository
- cards deleted on this phone are deleted from the repository only on a manual push, after you check the list of cards and unlock with the phone's screen lock (fingerprint, face, PIN, pattern or password)
- pull brings back cards deleted on this phone that were not pushed, so a card deleted by mistake can be recovered
- the sync page shows how many deletions are waiting to be pushed

### Changed
- automatic sync no longer sends deletions; it still pulls changes and pushes new and edited cards

### Fixed
- pop-up messages at the bottom of the screen showed dark text on a dark background

## [1.0.1] - 23-12-2026

### Fixed
- git sync no longer crashes the app in release builds: the code shrinker removed parts of the git library that it creates by reflection

## [1.0.0] - 18-12-2026

### Added
- in-app camera to scan the front and back of a visiting card, with the torch, tap to focus and a guide frame for wide or upright cards
- automatic edge detection: the card is outlined live, captured automatically when held steady, and cut out and straightened even when photographed at a slant; also works on imported photos
- check the outline on the full photo before it is cropped: drag corners or whole sides (with a magnifier) when only part of the card was found, or use the whole photo; then review, rotate or retake each side
- on-device text recognition of English and Bangla card text that fills in name, job title, company, phone numbers, emails, websites and address
- reading in poor conditions: shadows, dim or uneven light, faded print and dark cards are evened out before reading; sideways or upside-down cards are turned the right way up
- repair of common recognition slips in phone numbers, emails and web addresses; Bangla digits and labels understood; the company is matched against the email and web domain
- Bangla interface, with an in-app language switch
- optional two-way git sync with your own repository over HTTPS with an access token (Android 8.0 and newer):
  - cards and photos are encrypted on the device with AES-256-GCM, using a key derived from your passphrase with PBKDF2-HMAC-SHA256; altered or moved files are rejected
  - the passphrase is never stored; the derived key and the token are sealed with the Android Keystore and left out of backups
  - the latest change wins, deletions are synced, and an edit made after a deletion on another device keeps the card
  - runs automatically after changes and when the app opens, or on demand with Sync now; waits for a connection and retries network failures
- review page to check and correct the recognised details before saving, with the raw recognised text for reference
- saved cards list with search across every field and the card text
- card page with tap-to-call, email, website and map actions, and long-press to copy
- add a card to the phone's contacts or share it as text
- edit and delete cards; swipe right on the list to delete
