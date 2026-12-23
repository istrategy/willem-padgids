# Willem Padgids 🧭🇿🇦

**Willem Padgids** is 'n Afrikaanse historiese pad-metgesel vir Android wat saam met **Waze** werk. Terwyl jy bestuur, spoor Willem jou rysrigting (GPS-kompas + Waze-kennisgewings) op en wanneer jy 'n historiese dorp, slagveld, monument of bergpas nader, vertel **Willem** (`af-ZA-WillemNeural`) outomaties 'n bondige, boeiende stukkie Afrikaanse geskiedenis oor daardie plek.

---

## Hooffunksies

- **Rigting-bewuste Vooruitkyk (Waze-metgesel)**:
  - Hoë-akkuraatheid GPS-rigting en dinamiese vooruitkyk-keël (`±42°–52°`, 2–18 km afhangende van spoed) sodat plekke **voor jou** voorgelees word — nie plekke agter jou nie.
  - Opsionele **Waze `NotificationListenerService`** wat aktiewe Waze-navigasie bespeur, pad-/dorpleidrade uit Waze se banier uittrek, en Willem outomaties saam met Waze kan laat begin.
  - Een-tik **"Waze"**-knoppie en kennisgewingkontroles (*Pouseer / Herhaal / Slaan oor / Stop*).
- **Natuurlike Afrikaanse Stem (`af-ZA-WillemNeural`)**:
  - Gebruik Microsoft Edge Neural TTS (`af-ZA-WillemNeural`) met MP3-kasgeheue (PostgreSQL + skyf) en naatlose vanlyn Android Afrikaans TTS-terugval in swak-sein gebiede.
  - **AudioFocus-bewus**: Dempt musiek (Spotify/radio) sagkens en **pouseer outomaties** sodra Waze 'n draai-aanwysing gee, en hervat daarna.
- **Bondige Geskiedenis (Nie te lank nie)**:
  - Keuse tussen **Kort** (~45 woorde), **Standaard** (~70 woorde), en **Uitgebreid** (~110 woorde), gevoed deur `af.wikipedia.org`, `en.wikipedia.org` en 'n gekureerde Suid-Afrikaanse erfenis-databasis.
- **Ingeboude Roete-Simulator**:
  - Toets werklike Suid-Afrikaanse roetes (*Colesberg → Graaff-Reinet*, *Roete 62: Montagu → Oudtshoorn*, *N3: Van Reenen → Ladysmith*, *Kaapse Wynlande*) direk van die huis af.
- **"Wat is naby my?"**:
  - Werk selfs wanneer jy stil staan om dadelik die geskiedenis van jou naaste dorp of historiese terrein te hoor.

---

## Projekstruktuur

```text
willem-padgids/
├── Makefile                  # Docker- en APK-boubevele (up, down, logs, test, apk)
├── docker-compose.yml        # FastAPI backend + PostgreSQL 16
├── .env.example              # Omgewingsveranderlikes sjabloon
├── backend/
│   ├── Dockerfile
│   ├── requirements.txt
│   ├── app/
│   │   ├── main.py           # FastAPI eindpunte (/health, /api/v1/lookahead, /nearby, /narrate, /audio)
│   │   ├── geo_service.py    # Haversine, rigtingkeël, Wikipedia Geosearch & Waze-leidraad passing
│   │   ├── history_service.py# Bondige Afrikaanse geskiedenis-skrywer (Gemini + Wikipedia terugval)
│   │   ├── tts_service.py    # af-ZA-WillemNeural Edge-TTS + MP3 kasgeheue
│   │   ├── sa_seed_pois.py   # Gekureerde SA historiese dorpe, passe, slagvelde & toetsroetes
│   │   └── database.py       # Async PostgreSQL kasgeheue
│   └── tests/
│       └── test_api.py       # Outomatiese toetse vir rigtingkeël, geskiedenis & MP3-klank
└── android/                  # Inheemse Kotlin + Jetpack Compose Android-toepassing (SDK 36)
    └── app/src/main/java/za/co/itinnovate/willempadgids/
        ├── service/          # DrivingForegroundService, WazeNotificationListener
        ├── audio/            # WillemAudioPlayer (AudioFocus + offline TTS terugval)
        ├── data/             # Models, SettingsStore, TripHistoryStore, WillemApiClient
        └── ui/               # Material 3 donker bestuur-koppelvlak (Ry, Log, Simuleer, Instellings)
```

---

## Vinnige Begin (Docker via Make)

```bash
cp .env.example .env
# Voeg jou GOOGLE_API_KEY in .env by (opsioneel; Wikipedia-terugval werk ook daarsonder)

# Begin FastAPI + PostgreSQL
make up

# Kontroleer houer-status en voer toetse uit
make ps
make test

# Bou getekende Android Release APK (in Docker met Android SDK 36)
make apk
```

---

## API-Eindpunte

| Metode | Eindpunt | Beskrywing |
| --- | --- | --- |
| `GET` | `/health` | Diensstatus, stemnaam, databasis- en KI-status |
| `POST` | `/api/v1/lookahead` | Rigting-gebaseerde soektog + bondige Afrikaanse geskiedenis + Willem MP3 |
| `POST` | `/api/v1/nearby` | Alomrigting *"Wat is naby my?"* soektog |
| `POST` | `/api/v1/narrate` | Genereer of herspeel vertelling vir 'n spesifieke plek |
| `GET` | `/api/v1/audio/{filename}` | Stroom gekasde `af-ZA-WillemNeural` MP3 |
| `GET` | `/api/v1/routes/sample` | Ingeboude Suid-Afrikaanse simulator-roetes |
