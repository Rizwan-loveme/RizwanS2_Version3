# :whatsapp — built-in WhatsApp Web

Package `com.srizwan.whatsapp`. A WebView client of <https://web.whatsapp.com> with the permissions and notifications a browser tab does not get on Android.
Own code, no third-party source, nothing fetched at build time. Resources are prefixed `wa_`.
"WhatsApp" is a trademark of WhatsApp LLC; this module only opens the official web page and is not made or endorsed by WhatsApp.

Opened from: the Start menu, the Home screen icon, the terminal, and `rizwans2://whatsapp` (alias `rizwans2://wa`).
`rizwans2://whatsapp?phone=8801XXXXXXXXX&text=Hello` opens that chat. A tap on a message notification opens the screen and runs the page's own
click handler for that notification, which opens the chat.

## Files

| File | Job |
|---|---|
| `WhatsAppActivity.kt` | The screen: top bar (back, title + unread count, reload, menu), the page, permission dialogs, file picker, fullscreen video |
| `WaWeb.kt` | Owns the one WebView of the process (so it lives on when the screen is closed): settings, desktop user agent, link handling, downloads |
| `WaScripts.kt` | The injected JavaScript: `Notification` / service-worker `showNotification` bridge, "granted" notification permission, blob downloads |
| `WaBridge.kt` | The `WaAndroid` JavaScript interface (ignored unless the loaded page is `web.whatsapp.com`) |
| `WaNotifier.kt` | Channels, message notifications (grouped), the "running" notice, download-finished notice |
| `WaService.kt` | Foreground service (`specialUse`) that keeps the page alive in the background so notifications arrive |
| `WaBootReceiver.kt` | Optional start after the phone restarts |
| `WaDownloads.kt` | Saves downloads to `Downloads/WhatsApp Web` (MediaStore on Android 10+) |
| `WaPrefs.kt` | The switches below |

## What is covered

- **Notifications**: Android's WebView has no Web Notifications, so the page's `new Notification(...)` is bridged to real Android notifications (channel "WhatsApp messages", sound, vibration, grouped, large icon when the page sends one). `POST_NOTIFICATIONS` is asked on Android 13+. Notifications are not shown while the screen itself is in front.
- **Background**: a foreground service keeps the process (and so the page and its WebSocket) alive; a notice with Open / Exit buttons is shown. Battery-optimisation exemption is asked once and is in the menu.
- **Camera / microphone** (video, photos, voice notes, calls): the page's `getUserMedia` request is mapped to the Android runtime permissions and granted only for `web.whatsapp.com`.
- **Location sharing**: `ACCESS_FINE_LOCATION` / `COARSE` for the page's geolocation prompt.
- **File upload**: the system file picker (multiple files, images, documents).
- **Downloads**: `blob:` downloads (WhatsApp Web's own) are streamed in 768 KB slices to `Downloads/WhatsApp Web`; plain http(s) downloads use DownloadManager with the page's cookies.
- **Fullscreen video**, **external links** open outside the page, `wa.me` and `api.whatsapp.com/send` links open the chat inside it.
- **Session**: kept by the WebView (cookies, IndexedDB, local storage), so the QR code is scanned once. "Log out and clear WhatsApp data" removes only WhatsApp's origin, not the app's Browser data.

## Menu switches (WhatsApp Web screen, ⋮)

| Switch | Default |
|---|---|
| Desktop layout (wide viewport + zoom instead of the phone-width responsive page) | off |
| Keep running in background (foreground service) | on |
| Show message text in notifications (off: only "New message") | on |
| Start after phone restart | off |

Also: Permissions (status of notifications / camera / microphone / location / battery, request or open app settings), battery exemption, notification settings, log out, exit.

## Limits (not tested on a device here)

- Notifications come from the page's own connection, not Google push. If the phone's battery manager kills the process (some brands do, even with the exemption), they stop until the screen is opened again.
- WhatsApp Web is served a desktop Chrome user agent; if WhatsApp changes its browser check, `WaWeb.desktopUserAgent` is the place to adjust.
- WhatsApp Web calls (voice / video) depend on what the web client offers for the logged-in account.
