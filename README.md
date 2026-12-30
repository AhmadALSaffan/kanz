<div align="center">

<img src="docs/kanz-icon.png" alt="Kanz app icon" width="16%" />

# Kanz · كنز
### All your money, kept like treasure: a bilingual banking app for Android and iOS, with its own server

[![Kotlin](https://img.shields.io/badge/Kotlin-2.5-7F52FF?style=flat-square&logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![Compose Multiplatform](https://img.shields.io/badge/Compose-Multiplatform-4285F4?style=flat-square&logo=jetpackcompose&logoColor=white)](https://www.jetbrains.com/compose-multiplatform/)
[![Android](https://img.shields.io/badge/Android-API%2026+-3DDC84?style=flat-square&logo=android&logoColor=white)](https://developer.android.com/)
[![iOS](https://img.shields.io/badge/iOS-17+-000000?style=flat-square&logo=apple&logoColor=white)](#ios)
[![Ktor](https://img.shields.io/badge/Ktor-Server%20%C2%B7%20Client-087CFA?style=flat-square&logo=ktor&logoColor=white)](https://ktor.io/)
[![PostgreSQL](https://img.shields.io/badge/PostgreSQL-18-4169E1?style=flat-square&logo=postgresql&logoColor=white)](https://www.postgresql.org/)
[![Docker](https://img.shields.io/badge/Docker-Compose-2496ED?style=flat-square&logo=docker&logoColor=white)](infra/docker-compose.yml)
[![Languages](https://img.shields.io/badge/Languages-English%20%C2%B7%20%D8%A7%D9%84%D8%B9%D8%B1%D8%A8%D9%8A%D8%A9-8E1A2E?style=flat-square)](#arabic-and-english)
[![CI](https://github.com/AhmadALSaffan/kanz/actions/workflows/ci.yml/badge.svg)](https://github.com/AhmadALSaffan/kanz/actions/workflows/ci.yml)

<br />

<img src="docs/hero.jpg" alt="Five Kanz screens: payments and cards in English, home, then sending abroad and insights in Arabic" width="100%" />

</div>

---

## Overview

**Kanz** (كنز, "treasure") is a banking app built with Kotlin Multiplatform and Compose Multiplatform by [AhmadALSaffan](https://github.com/AhmadALSaffan). You send money to friends, split a dinner, pay bills, freeze a card, save for a trip and send money to 197 countries, in Arabic or English.

The screens are shared by Android and iOS. Behind them runs a real backend, written in Kotlin too:

- a **Ktor** server that checks every request again, whatever the app says;
- a **two-sided ledger** in PostgreSQL: every payment is a set of entries that add up to exactly zero;
- live **exchange rates**, scheduled payments, emails and notifications;
- everything in **Docker**, started with one command.

> ⚠️ **Concept app. Not a real bank.** All money is simulated. Kanz never asks for a national ID, a real card number or real bank details.

### The look

Kanz is a treasure box: a keyhole inside an eight-pointed star.

- **Each colour has a job.** Pomegranate is for money and cards, palm green for payments and government, and saffron marks the one thing to notice.
- **Arches everywhere.** Icons, pictures and buttons share the shape of a doorway.
- **Numbers roll.** When your balance changes, only the digits that changed turn over, up for more and down for less.
- **Drawers under the header.** The family account slides out from under Home and opens into its own screen.

---

## Screenshots

Every screen below is shown in **English** and **Arabic**. Arabic is mirrored, not only translated. They come from the demo account.

### First run

| | Welcome | Your PIN | Good morning | Home |
|:---:|:---:|:---:|:---:|:---:|
| **English** | <img src="docs/screens/en/welcome.jpg" width="170"> | <img src="docs/screens/en/pin.jpg" width="170"> | <img src="docs/screens/en/unlock.jpg" width="170"> | <img src="docs/screens/en/home.jpg" width="170"> |
| **العربية** | <img src="docs/screens/ar/welcome.jpg" width="170"> | <img src="docs/screens/ar/pin.jpg" width="170"> | <img src="docs/screens/ar/unlock.jpg" width="170"> | <img src="docs/screens/ar/home.jpg" width="170"> |

### Send money

Pick a friend, type the amount, check it and approve it with your PIN or fingerprint.

<div align="center">
<img src="docs/gifs/send.webp" alt="Typing an amount, checking it, entering the PIN and seeing the receipt" width="30%" />
</div>

| | Send | Amount | Check and send | Receipt |
|:---:|:---:|:---:|:---:|:---:|
| **English** | <img src="docs/screens/en/send.jpg" width="170"> | <img src="docs/screens/en/amount.jpg" width="170"> | <img src="docs/screens/en/review.jpg" width="170"> | <img src="docs/screens/en/receipt.jpg" width="170"> |
| **العربية** | <img src="docs/screens/ar/send.jpg" width="170"> | <img src="docs/screens/ar/amount.jpg" width="170"> | <img src="docs/screens/ar/review.jpg" width="170"> | <img src="docs/screens/ar/receipt.jpg" width="170"> |

### Send abroad, and share an account

197 countries with their flags, live rates, and a list you can search by country or currency.

| | Send abroad | Choose a country | Family account |
|:---:|:---:|:---:|:---:|
| **English** | <img src="docs/screens/en/abroad.jpg" width="170"> | <img src="docs/screens/en/countries.jpg" width="170"> | <img src="docs/screens/en/family.jpg" width="170"> |
| **العربية** | <img src="docs/screens/ar/abroad.jpg" width="170"> | <img src="docs/screens/ar/countries.jpg" width="170"> | <img src="docs/screens/ar/family.jpg" width="170"> |

### Cards

| | Cards | Limits and controls | New virtual card |
|:---:|:---:|:---:|:---:|
| **English** | <img src="docs/screens/en/cards.jpg" width="170"> | <img src="docs/screens/en/limits.jpg" width="170"> | <img src="docs/screens/en/new-card.jpg" width="170"> |
| **العربية** | <img src="docs/screens/ar/cards.jpg" width="170"> | <img src="docs/screens/ar/limits.jpg" width="170"> | <img src="docs/screens/ar/new-card.jpg" width="170"> |

### Payments and government

| | Payments | Bills | Government | Passport renewal |
|:---:|:---:|:---:|:---:|:---:|
| **English** | <img src="docs/screens/en/payments.jpg" width="170"> | <img src="docs/screens/en/bills.jpg" width="170"> | <img src="docs/screens/en/government.jpg" width="170"> | <img src="docs/screens/en/passport.jpg" width="170"> |
| **العربية** | <img src="docs/screens/ar/payments.jpg" width="170"> | <img src="docs/screens/ar/bills.jpg" width="170"> | <img src="docs/screens/ar/government.jpg" width="170"> | <img src="docs/screens/ar/passport.jpg" width="170"> |

### Insights, budgets and goals

| | Insights | Budgets | Savings goals | A goal |
|:---:|:---:|:---:|:---:|:---:|
| **English** | <img src="docs/screens/en/insights.jpg" width="170"> | <img src="docs/screens/en/budgets.jpg" width="170"> | <img src="docs/screens/en/goals.jpg" width="170"> | <img src="docs/screens/en/goal.jpg" width="170"> |
| **العربية** | <img src="docs/screens/ar/insights.jpg" width="170"> | <img src="docs/screens/ar/budgets.jpg" width="170"> | <img src="docs/screens/ar/goals.jpg" width="170"> | <img src="docs/screens/ar/goal.jpg" width="170"> |

### Activity and your account

| | Activity | Notifications | Profile | Security |
|:---:|:---:|:---:|:---:|:---:|
| **English** | <img src="docs/screens/en/activity.jpg" width="170"> | <img src="docs/screens/en/notifications.jpg" width="170"> | <img src="docs/screens/en/profile.jpg" width="170"> | <img src="docs/screens/en/security.jpg" width="170"> |
| **العربية** | <img src="docs/screens/ar/activity.jpg" width="170"> | <img src="docs/screens/ar/notifications.jpg" width="170"> | <img src="docs/screens/ar/profile.jpg" width="170"> | <img src="docs/screens/ar/security.jpg" width="170"> |

<a id="arabic-and-english"></a>
### One tap between Arabic and English

The whole app turns around at once: layout, icons, motion and text. Amounts, card numbers and Latin names keep their own direction.

<div align="center">
<img src="docs/gifs/languages.webp" alt="Switching the profile and home screens from English to Arabic" width="30%" />
</div>

---

## Features

- 🏠 **Home**: a balance that updates by itself while you look at it, hidden with one tap, with your family account, goals and latest activity below
- 💸 **Send and request**: by name, Kanz ID or QR code. Split a bill between friends and see who has paid
- 🌍 **Send abroad**: 197 countries, real exchange rates refreshed daily, and a price that is checked again when you confirm
- 👨‍👩‍👧 **Family account**: a shared balance where the owner gives each person full access or view only
- 💳 **Cards**: freeze, daily limits, where a card works, a PIN that hides itself, and extra virtual cards with a monthly limit
- 🧾 **Bills**: pay several at once, pay automatically a day before the due date, and see what changed since last month
- 🏛️ **Government reminders**: passports, licences and traffic fines that you write down yourself, with a warning before they expire
- 📊 **Insights and budgets**: six months of spending, the top categories, and a limit for each one
- 🎯 **Savings goals**: deposit, withdraw, save every month, and an honest guess of the date you'll get there
- 🔎 **Activity**: search and filter everything, and export it as CSV
- 🖼️ **Signed profile picture**: the server signs it (ECDSA P-256) and the app shows it only if the signature is right
- 🔐 **Security**: a PIN for each phone, fingerprint or Face ID, automatic lock, a list of your devices, and card screens that can't be captured
- ✈️ **Offline**: your last data is kept encrypted on the phone and shown with its time
- ♿ **For everyone**: large text, screen readers and a version with reduced motion

---

## Architecture

```mermaid
flowchart LR
    subgraph phone["App · Kotlin Multiplatform"]
        direction TB
        ui["Screens<br/>Compose Multiplatform"] --> vm["ViewModels<br/>state · events · effects"]
        vm --> domain["Domain<br/>rules · repository interfaces"]
        data["Data<br/>Ktor client · Room · key vault"] --> domain
    end
    subgraph docker["Server · Docker"]
        direction TB
        api["Ktor API"] --> services["Services<br/>ledger · bills · cards · goals"]
        services --> db[("PostgreSQL")]
        jobs["Scheduler<br/>auto-pay · reminders · rates"] --> services
    end
    core["core<br/>money · rules · requests"]
    data -- HTTPS --> api
    phone -.-> core
    docker -.-> core
```

- **One set of rules.** `core` holds the money type, the limits and the requests. The app uses it to help you, and the server uses it to decide.
- **MVVM, one direction.** A screen draws an immutable state and sends events. It never talks to the network or the database.
- **A plain domain.** No Compose, Ktor or Room inside it, so the rules are tested without a phone.

### How a payment works

```mermaid
sequenceDiagram
    participant A as App
    participant S as Server
    participant D as PostgreSQL
    A->>S: Transfer + PIN + idempotency key
    S->>S: Who is it? Is it their account? Is the PIN right?
    S->>D: Lock both accounts
    S->>D: Two ledger entries that add up to zero
    D-->>S: Committed together, or not at all
    S-->>A: Receipt and new balance
    Note over A,S: The network failed? The same key gives the same receipt, never a second payment
```

- Money is a whole number of halalas. There are no fractions to lose.
- The server's database user can't change or delete ledger entries.

What is protected, what is missing and the last review: **[docs/SECURITY.md](docs/SECURITY.md)**.

---

## Tech Stack

| Layer | Technology |
|---|---|
| Language | Kotlin 2.5, in the app, the server and the shared code |
| UI | Compose Multiplatform 1.13 with its own design system |
| App | Navigation Compose, Koin, Coroutines and Flow, Ktor Client |
| On the phone | Room for encrypted snapshots, Android Keystore and iOS Keychain |
| Server | Ktor 3.6 on Netty, Exposed, HikariCP, Flyway |
| Database | PostgreSQL 18 |
| Security | Argon2id, JWT with rotating refresh tokens, ECDSA P-256, rate limits |
| Infrastructure | Docker Compose, Mailpit for local email, Tailscale Funnel for a public address |
| Tests | 64 tests with kotlin.test. The server tests use a real PostgreSQL |
| CI | GitHub Actions: Android, server and iOS builds, Trivy image scan, Gitleaks |
| Min / target | Android 8 (API 26) / iOS 17 |

---

## Getting Started

### Prerequisites

- [Docker Desktop](https://www.docker.com/products/docker-desktop/)
- Android Studio (a recent stable release) and JDK 21
- Windows only: Git Bash, for the scripts

### 1. Clone

```bash
git clone https://github.com/AhmadALSaffan/kanz.git
cd kanz
```

### 2. Start the server

```bash
sh infra/scripts/setup.sh   # writes infra/.env with random secrets
sh infra/scripts/up.sh      # builds and starts the server, the database and the inbox
```

- The API runs at `http://localhost:8080`. It is described in [`openapi.yaml`](server/src/main/resources/openapi.yaml).
- Sign-up codes arrive in the local inbox at `http://localhost:8025`. Fill in `SMTP_*` in `infra/.env` to send real emails.

### 3. Run the app

```bash
./gradlew :app:androidApp:installDebug
```

An emulator finds the server by itself. For a phone on a cable, run `adb reverse tcp:8080 tcp:8080` first. To use another server, add its address to `local.properties` (git-ignored):

```properties
kanz.url=https://your-server.example
```

### 4. Try the demo

Tap **Try the demo**, or sign in with:

| Email | Password |
|---|---|
| `demo@kanz.test` | `Kanz@2027` |

Each visitor gets a private copy with six months of activity, deleted later. New accounts start at zero. The password is public, so never use it anywhere else.

<a id="ios"></a>
### iOS

Open `app/iosApp` in Xcode on a Mac and run it on a simulator. GitHub Actions does the same on every push. Kanz has not been tested on a real iPhone.

### Tests

```bash
./gradlew :server:test                         # needs Docker
./gradlew :app:shared:testAndroidHostTest
./gradlew :app:shared:iosSimulatorArm64Test    # needs a Mac
```

---

## Project Structure

```text
app/
├── androidApp/         the Android shell
├── iosApp/             the iOS shell (Xcode)
└── shared/             everything both apps share
    ├── designsystem/   colours, type, motion, icons, components
    ├── domain/         repository interfaces and rules
    ├── data/           API client, encrypted cache, session
    ├── feature/        one folder per feature
    ├── navigation/     routes and transitions
    └── platform/       camera, biometrics, notifications, key storage
core/                   money, rules and requests shared with the server
server/                 the Ktor server, migrations and API description
infra/                  Docker Compose, backup and restore scripts
docs/                   security notes and the pictures on this page
```

---

## Contributing

Pull requests are welcome. For major changes, please open an issue first.

1. Fork the repo
2. Create your feature branch: `git checkout -b feature/your-feature`
3. Commit your changes: `git commit -m "feat: add your feature"`
4. Push the branch: `git push origin feature/your-feature`
5. Open a Pull Request

---

## Credits

- Elephant Rock in AlUla, by [Hatem Boukhit](https://unsplash.com/photos/a-large-rock-formation-in-the-middle-of-a-desert-0nKLqQFGq2s), and the [laptop](https://unsplash.com/photos/macbook-pro-on-white-table-6r1Yffz3SUM) and [house](https://unsplash.com/photos/modern-house-with-white-walls-t4FMbSdmeR0) photos: Unsplash License.
- [Rain on a blue umbrella](https://commons.wikimedia.org/wiki/File:Rain_on_a_blue_umbrella.jpg), by CorraleH: CC0.
- Fonts: Readex Pro and IBM Plex Sans Arabic, under the SIL Open Font License 1.1, with the riyal sign added.
- Flags: [flagcdn.com](https://flagcdn.com/), public domain.
- [Rates by Exchange Rate API](https://www.exchangerate-api.com).
- Mastercard and its symbol are trademarks of Mastercard. This is a non-commercial portfolio project and isn't affiliated with or endorsed by Mastercard.

---

<div align="center">
  Built with ❤️ by <a href="https://github.com/AhmadALSaffan">Ahmad AlSaffan</a>
</div>
