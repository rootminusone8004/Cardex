# App Usage Techniques

## How to Start the App
  1. Locate the Cardex icon on your Android device.
  2. Tap the icon to open the app.

## Navigating the App

### Cards Page
This is the first page you see. It lists every saved card, newest first.
  - The pill next to the app name shows how many cards you have saved.
  - Type in the search bar to filter cards. The search looks at name, job title, company, phones, emails, notes and all the text read from the card. Tap the cross to clear it.
  - Tap a card to open it.
  - Tap the round phone button on a card to call its first number.
  - Swipe a card to the right to delete it. A dialog asks you to confirm.
  - Tap the **Scan card** button at the bottom right to scan a new card.
  - The buttons at the top right open **Git sync** (the Git logo) and the **language** choice (the translate button).

### Language
  - Tap the translate button at the top right of the cards page to choose **System default**, **English** or **বাংলা**.
  - On Android 13 and newer you can also set Cardex's language in the system settings, under the app's language.

### Scanning a Card
  - The camera opens with an orange card-shaped frame. The first time, Cardex asks for camera permission.
  - The pills at the top show which side you are scanning: **Front** first, then **Back**.
  - Point the camera at the card. When Cardex finds the card's edges, it outlines the card in orange.
  - With **AUTO** on (the orange button right of the shutter), hold the card steady: the outline fills with orange and the photo is taken by itself. Tap **AUTO** to turn this off and take every photo with the shutter.
  - You can always tap the orange shutter button yourself. If no card was found, the part inside the frame is kept.
  - Tap anywhere on the preview to focus there. The lightning button turns the torch on or off.
  - For cards printed upright, tap the frame button left of the shutter to turn the frame.
  - The gallery button imports a photo of the card instead of taking one. Cardex finds the card in it the same way.
  - After each photo you first see the whole photo with the card's outline on it, before anything is cut:
    - If only part of the card was found, drag the round corner handles onto the card's corners, or drag the bar in the middle of a side to move that whole side (a magnifier shows what is under your finger).
    - The full-screen button sets the outline to the whole photo.
    - **Crop** cuts the card out and straightens it, even when it was taken at a slant. **Retake** goes back to the camera.
  - Then you see the straightened card:
    - **Retake** goes back to the camera for the same side.
    - The crop button reopens the outline to adjust it again.
    - The rotate button turns the picture by a quarter turn.
    - **Back side** accepts the front and moves on to the back; **Done** accepts the back and finishes.
  - On the back side, **Skip back** finishes with only the front, for cards with nothing printed on the back.
  - The cross at the top left cancels the scan.

### New Card Page
After scanning, Cardex reads the text on both sides and fills in the form.
  - Both English and Bangla text is read. Bangla digits are turned into ordinary digits for phone numbers.
  - Cards photographed in poor light, with shadows, or as dark cards with light text are cleaned up before reading. A card that was captured sideways or upside down is turned the right way up.
  - Reading can take a few seconds.
  - The scanned image is shown at the top. Use the **Front** and **Back** buttons to switch sides.
  - Check every field and correct anything that was read wrongly. Phones, emails and websites take one entry per line.
  - Add your own notes, such as where you met the person.
  - Tap **Show recognised text** to see everything that was read from the card.
  - Tap **Save** at the top right to save the card. At least a name, company, phone or email is needed.
  - Tap the cross at the top left, or go back, to discard the card. A dialog asks you to confirm.

### Card Page
  - Use the **Front** and **Back** buttons to see both sides of the card.
  - Tap the card photo to share **only the side on show**, as a photo with nothing else.
  - The share button at the top shares **the whole card**: the photos of both sides and the details as text. Pick WhatsApp, Messenger, Telegram, mail or any other app. Some apps, such as WhatsApp, drop the text when two photos are sent together.
  - Tap a phone number to open the dialer, an email to write a mail, a website to open it, or the address to open it in maps.
  - Long-press any of them to copy it.
  - The person-plus button at the top adds the card to your phone's contacts.
  - The pencil button opens the card for editing.
  - The three dots show **Delete**, which removes the card and its images. A dialog asks you to confirm.

### Git Sync
Cardex can keep your cards in a git repository you own and keep several devices in step. It needs Android 8.0 or newer.

1. Create an **empty private repository** on your git host (GitHub, GitLab, Gitea, Bitbucket…), or use one Cardex already syncs to.
2. Create a **personal access token** that can read and write that repository. On GitHub, a fine-grained token with *Contents: Read and write* for just that repository is enough.
3. In Cardex, tap the sync button at the top of the cards page and fill in:
   - **Repository address**: the https address, e.g. `https://github.com/you/cards.git`.
   - **Branch**: `main` unless you want another.
   - **User name** on the git host, and the **access token**.
   - **Encrypt cards**: on by default, and recommended. Leave it on to encrypt everything with a **passphrase**, entered twice. Use the same passphrase on every device. It cannot be recovered: without it the cards in the repository cannot be read.
   - Turn it off to keep the cards in the repository as readable files, without a passphrase. Anyone who can see the repository can then read every name, phone number, email, address and photo, so use a private repository.
   - The choice is made once, by the first device that connects to the repository, and cannot be changed later. Every other device must connect with the same setting. To switch, disconnect and connect to a new repository or branch.
4. Tap **Connect and sync**. Cards already on the device are uploaded, and cards already in the repository are downloaded. Cards deleted on this device are not removed from the repository: push them yourself (see below).

How it works:
  - **Encrypted repository:** every card and photo is encrypted on the device with AES-256-GCM before it is uploaded, using a key derived from your passphrase. The repository only holds unreadable `.cdx` files, plus `cardex.json` (the settings to derive the key) and a README. The number of cards and when they change can still be seen.
  - **Unencrypted repository:** the repository holds the files described under [Repository files](#repository-files), readable by anyone who can see it.
  - The sync page shows whether the connected repository is encrypted.
  - The passphrase is not stored. The derived key and the token are kept on the device, sealed with a key in the Android Keystore, and are left out of backups.
  - **Pull** brings the repository's cards to this phone: new and edited cards, and cards deleted on other devices. It never changes the repository. It also brings back cards you deleted on this phone that were not pushed yet, so use it to recover a card deleted by mistake.
  - **Push** sends this phone's new and edited cards to the repository. It never changes the cards on this phone.
  - **Deleting from the repository.** If you deleted cards on this phone, Push lists them and asks you to confirm, then to unlock with the phone's screen lock (fingerprint, face, PIN, pattern or password). If you cancel, nothing at all is sent. On a phone without a screen lock, only the confirmation is asked. Until you push them, the sync page shows how many deletions are waiting.
  - With **Sync automatically** on, Cardex pulls and pushes shortly after you add, edit or delete a card and when the app opens, whenever there is a connection. It never sends deletions: those always need a manual Push.
  - If a card was changed on two devices, the later change wins. A deletion that was pushed reaches other devices when they pull, unless the card was edited there after it was deleted.
  - **Disconnect** stops syncing and removes the token and key from the device. The cards stay on the device and in the repository.
  - Don't edit the repository's files by hand.

Adding another device: install Cardex, open **Git sync**, and enter the same repository, a token, the same **Encrypt cards** setting and, if encrypted, the **same passphrase**. The cards in the repository are downloaded, and any cards already on that device are added to the repository.

If sync fails, the sync page explains why:
  - **The git host refused the user name or token**: check both, and that the token can read and write this repository. Tokens can expire.
  - **Repository not found**: check the address, and that the token can see the repository.
  - **Could not reach the git host**: Cardex tries again by itself when there is a connection.
  - **Wrong passphrase**: the repository was set up with another passphrase.
  - **Set up again with another passphrase**: someone reset the repository with a new passphrase. Disconnect, then connect again with the new one.
  - **The cards in this repository are encrypted**: turn **Encrypt cards** on and enter the repository's passphrase.
  - **The cards in this repository are not encrypted**: turn **Encrypt cards** off, or use another repository. If this appears while connected, someone reset the repository: disconnect and connect again.

#### Repository files
An unencrypted repository holds:
  - `cardex.json`: `{"app": "Cardex", "format": 1, "encryption": "none"}`, which marks it as unencrypted.
  - `cards/<id>.json`: one file per card, with `uid` (the same as `<id>`), `name`, `jobTitle`, `company`, `phones`, `emails`, `websites` (one entry per line in each), `address`, `notes`, `rawText` (the recognised text), `createdAt` and `updatedAt` (milliseconds since 1970), and `front` and `back`: the name of the photo in `images/` without `.jpg`, or `null`. A deleted card is kept as `{"uid": …, "deleted": true, "deletedAt": …}`.
  - `images/<name>.jpg`: the card photos, named by the first 40 hex digits of their SHA-256.
  - `README.md`.

You can prepare such a repository from cards kept elsewhere, for example a CSV export, and Cardex pulls them in when you connect with **Encrypt cards** off. Give each card a new, unique `uid`. Cards already on the phone are uploaded alongside, so import cards the phone doesn't already have, or they will appear twice. Once Cardex is syncing, don't edit the files by hand.

## Getting Help or Any Issue
  - If you have any issues or need clarification, feel free to drop them in the [issues](https://github.com/rootminusone8004/Cardex/issues) section.
