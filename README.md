# Kanz

A concept banking app for Android and iOS, with its own server. English and Arabic.

**Not a real bank. All money is simulated.** Kanz never asks for a national ID, a real card number or real bank details.

| Home | Payments | Insights | Send abroad | Arabic |
|---|---|---|---|---|
| ![Home](docs/screens/home.jpg) | ![Payments](docs/screens/payments.jpg) | ![Insights](docs/screens/insights.jpg) | ![Send abroad](docs/screens/abroad.jpg) | ![Home in Arabic](docs/screens/home-ar.jpg) |

## What it does

- **Accounts:** sign up with an email code, a PIN per phone, fingerprint or face, several devices, a signed profile picture
- **Money:** send, request, split a bill, scan a code, a family account with roles, a balance that updates by itself
- **Abroad:** 197 countries with live exchange rates
- **Cards:** freeze, limits, PIN, places of use, extra cards
- **Payments:** bills, auto-pay, top-up, document and traffic fine reminders
- **Planning:** insights, budgets, savings goals
- **Everywhere:** Arabic mirrored layout, saved data when offline, reduced motion, large text

New accounts start at zero. The demo has six months of data.

## Try the demo

Tap **Try the demo**, or sign in with `demo@kanz.test` and `Kanz@2027`. This password is public: never use it anywhere else.
Every visitor gets a private copy that is deleted later.

## How it is built

```mermaid
flowchart LR
    A[Android app] --> S
    I[iOS app] --> S
    S[Ktor server] --> D[(PostgreSQL)]
    S --> M[Email]
    S --> R[Exchange rates]
```

| Folder | What is in it |
|---|---|
| `app/shared` | All screens and logic. Compose Multiplatform, Room, Koin, Ktor client |
| `app/androidApp`, `app/iosApp` | The two small app shells |
| `core` | Rules, money and requests shared by the app and the server |
| `server` | Ktor, Exposed, Flyway. The API is described in `server/src/main/resources/openapi.yaml` |
| `infra` | Docker Compose for the server, the database and a local email inbox |

- Screens have a ViewModel, an immutable state and events. The domain layer knows nothing about Compose, Ktor or Room.
- Money is whole halalas. Each payment is a set of ledger entries that add up to zero, in one database transaction, with an idempotency key.
- The server checks everything again: ownership, limits, balance and the PIN.

Security choices, what is missing and the last review: [docs/SECURITY.md](docs/SECURITY.md).

## Run it

You need Docker, JDK 21 and Android Studio.

```sh
sh infra/scripts/setup.sh                      # creates infra/.env with random secrets
sh infra/scripts/up.sh                         # starts the server, the database and the inbox
./gradlew :app:androidApp:installDebug
```

- Email codes arrive in the local inbox at http://localhost:8025. Set `SMTP_*` in `infra/.env` to send real emails.
- An emulator finds the server by itself. For a phone with a cable, run `adb reverse tcp:8080 tcp:8080`.
- For another server, add `kanz.url=https://your-server` to `local.properties`.
- Release builds need an `https://` address: `./gradlew :app:androidApp:assembleRelease -Pkanz.url=https://your-server`
- iOS needs a Mac: open `app/iosApp` in Xcode.

## Tests

```sh
./gradlew :server:test                         # needs Docker for a real PostgreSQL
./gradlew :app:shared:testAndroidHostTest
./gradlew :app:shared:iosSimulatorArm64Test    # needs a Mac
```

GitHub Actions is set up to run them, build both apps, take iOS simulator screenshots, and scan the image and the history for problems.
The iOS app is meant to be checked in a simulator only. It has not been tested on a real iPhone.

## Credits

- Elephant Rock, AlUla, by Hatem Boukhit, and the laptop and house pictures: Unsplash License
- Rain on a blue umbrella, by CorraleH: CC0
- Fonts: Readex Pro and IBM Plex Sans Arabic, SIL OFL 1.1, with the riyal sign added
- Flags: [flagcdn.com](https://flagcdn.com), public domain
- Exchange rates: [ExchangeRate-API](https://www.exchangerate-api.com)
- Mastercard and its symbol are trademarks of Mastercard. Kanz has no connection to Mastercard
