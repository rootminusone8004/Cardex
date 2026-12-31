# Security Policy

## Reporting a Vulnerability

If you believe you have found a security vulnerability in this project, **please do not open a public issue**.

Instead, report it responsibly by emailing us at: [rootminusone8004@gmail.com](mailto:rootminusone8004@gmail.com)

We aim to respond to security reports within **7 business days** and will work with you to assess the issue and release a fix as soon as possible.

## Disclosure Policy

We follow a **coordinated disclosure** process. Once a vulnerability is confirmed, we will:

1. Acknowledge receipt of the report.
2. Investigate and confirm the issue.
3. Prepare a fix and plan a release.
4. Credit the reporter (if they wish).
5. Publicly disclose the vulnerability once a patch is available.

## Supported Versions

We currently provide security updates for the following versions:

| Version | Supported |
|---------|-----------|
| 1.3.x | ✅ |
| < 1.3 | ❌ |

Older versions are no longer supported. Please upgrade to the **latest** release.

## How Synced Cards Are Protected

Git sync is optional. Without it, cards and photos never leave the device.

Encryption is on by default. A repository set up with **Encrypt cards** off holds the cards and photos as readable files: anyone who can see the repository, including the git host, can read them, and anyone who can write to it can change them. The protections below apply to encrypted repositories, except for those on the device, in transit and for deletions, which apply to both. Each repository records whether it is encrypted, and Cardex refuses to connect with the other setting, so one repository never mixes encrypted and readable files.

When sync is on:
  - **Encryption on the device.** Each card and photo is encrypted with AES-256-GCM before it is written to the repository. Each file gets a fresh random nonce, and its path is bound in as associated data, so a file that was altered, swapped or renamed is rejected.
  - **Key from the passphrase.** The 256-bit key is derived from the passphrase with PBKDF2-HMAC-SHA256 (310,000 iterations) and a random salt. `cardex.json` in the repository holds the salt, the iteration count and an encrypted check value used to detect a wrong passphrase. It holds no key material.
  - **Image names.** Photos are named by a keyed HMAC of their contents, which reveals nothing about them.
  - **On the device.** The passphrase is never stored. The derived key and the access token are encrypted with an AES key in the Android Keystore that cannot be exported, and the sync settings and repository cache are excluded from Android backups and device transfers.
  - **In transit.** Only `https://` repository addresses are accepted, and a token placed in the address is refused.
  - **Deletions.** Cards deleted on the device are removed from the repository only by a manual push, after the user confirms the list and unlocks with the device's screen lock. Background sync never sends deletions, so a card deleted by mistake, or by someone using an unlocked phone briefly, stays in the repository and can be pulled back.

What sync does not hide: the number of cards, the size of each file, and when cards are added, changed or deleted. Anyone who can write to the repository can delete cards or roll them back, though they cannot read or forge them. If the passphrase is lost, the copies in the repository cannot be recovered.

Recommendations: keep encryption on, use a private repository, a token limited to that one repository with read and write access to contents, and a long passphrase that you use nowhere else. If you turn encryption off, a private repository is essential.

## Security Best Practices

To help ensure the security of your deployment, we recommend:
- Always using the **latest stable release**.
- Reviewing and limiting third-party dependencies.
- Keeping your environment and libraries up to date.

## Thank You

We appreciate your help in keeping this project secure!
