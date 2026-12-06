# Changelog

## Unreleased
- Home: storage is a flat card with a progress bar and Recent has a bolder heading. Send, Receive and Files keep their original look.
- Bluetooth and Wi-Fi prompt: opening Send or Receive with Bluetooth or Wi-Fi off shows a popup with a button to turn it on (Android asks you to confirm Bluetooth once, and opens the Wi-Fi switch panel). The popup closes by itself when they are on.
- Receive screen is tighter (smaller beacon and QR) so it no longer scrolls, even when the "Turn on Bluetooth and Wi-Fi" message and button are showing.
- New accept prompt: a bottom card that springs up with the sender's avatar, a preview of the files, and big Decline and Accept buttons. The green dot beside "Visible as" is gone.
- New Receive screen: a pulsing beacon around your phone's avatar, a green "Visible as" chip, and a QR ticket to scan.
- New Send screen: a stack of your files on top, nearby phones as tappable avatars that pop in (skeleton circles while searching), and a **Scan QR code** button pinned at the bottom. Receive fits one screen too.
- Smoother open and close animation for Details, Help and Receive: the content shows while the card grows instead of appearing after it, the wave background stays in Details.
- The page behind a card no longer zooms out, so the wave and edges stay full-screen.
- QR pairing: the Receive screen shows a QR code and the Send screen has a **Scan QR code** button that connects to that phone and starts sending.
- Receiving is more reliable: the phone becomes visible again after every transfer, retries if the radio is busy, clears a stuck transfer, keeps the screen on while receiving, and shows why a file could not be saved.
- Install button now shows progress and the real error message, and opens Android's install screen from the foreground app.

## 1.0
- First public release.
- Send and receive files, photos, videos, music, apps and game data between nearby phones.
- Source released under the MIT License.
