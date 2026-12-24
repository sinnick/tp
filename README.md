# Thread Pocket 🧵

Save Twitter/X threads and articles for distraction-free reading.

## Features

- 📥 Save threads & articles from URL
- 📖 Clean reader interface (no ads, no clutter)
- 🌙 Light / Sepia / Dark themes
- 💾 Stored as Markdown files
- 🗑️ Delete threads you've finished
- 💬 Optional "Incluir respuestas" toggle: also saves the top replies, nested (up to 60 direct replies, 5 per reply, 3 levels deep, ranked by likes; `POST /save` with `{ "url", "replies": true }`)

## Setup

### 1. Install dependencies

```bash
npm install
```

### 2. Install bird CLI

```bash
npm install -g @steipete/bird
```

### 3. Configure Twitter credentials

Copy `.env.example` to `.env` and add your tokens:

```bash
cp .env.example .env
```

Get your tokens from Twitter:
1. Open x.com in browser (logged in)
2. F12 → Application → Cookies → x.com
3. Copy `auth_token` and `ct0` values

### 4. Run

```bash
npm start
```

Or use the CLI directly:

```bash
./save-thread.sh https://x.com/user/status/123456789
```

## Deployment (nginx)

Add to your nginx config:

```nginx
# API
location /tp/api/ {
    proxy_pass http://127.0.0.1:3004/;
    proxy_http_version 1.1;
    proxy_set_header Host $host;
    proxy_read_timeout 150s;  # saving with replies pages through the conversation
}

# Static files (SPA: clean article routes like /tp/a/<id> fall back to index.html)
location /tp/ {
    alias /path/to/thread-pocket/;
    index index.html;
    try_files $uri $uri/ /tp/index.html;
}
```

## Systemd service

```ini
[Unit]
Description=Thread Pocket API
After=network.target

[Service]
Type=simple
WorkingDirectory=/path/to/thread-pocket
ExecStart=/usr/bin/node server.js
Restart=on-failure
Environment=NODE_ENV=production

[Install]
WantedBy=multi-user.target
```

## Android app (`android/`)

Native Kotlin app (Compose + Media3) that syncs the same server, keeps every article
on the phone for offline reading, and turns any article into audio on demand.

- Audio is generated only when you tap **Descargar audio** inside an article, and is
  stored on the phone (`files/audio/`), like Spotify downloads.
- Two engines: ElevenLabs (natural voices, spends credits; the sheet shows the
  estimate and your balance) or the phone's own TTS (free, works offline).
- Background playback with lock-screen and Bluetooth controls, resume position per
  article, speed control, and Android Auto (media app).

Build and install on a USB-connected phone:

```bash
cd android
# local.properties (gitignored):
#   sdk.dir=/path/to/Android/sdk
#   tp.baseUrl=https://your-host/tp/
#   elevenlabs.key=sk_...        # optional default; can also be set in Ajustes
./gradlew :app:assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
```

Android Auto only lists sideloaded media apps after enabling **Unknown sources** in
Android Auto's developer settings (tap the version 10 times to unlock them).

## API

Saving and deleting require the `TP_CLAVE` value from `.env`, sent as `Authorization: Bearer <clave>`.
The Android app sends it in its server URL instead: `https://your-host/tp/api/k/<clave>`.

- `GET /threads` - List saved threads
- `POST /save` - Save a thread (`{"url": "..."}`)
- `DELETE /threads/:filename` - Delete a thread

## License

MIT
