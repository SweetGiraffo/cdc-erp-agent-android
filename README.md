# CDC ERP Agent

**Exclusively for IIT Kharagpur CDC.**

> Apply to companies without logging in to ERP over and over again, and keep up with every CDC notice effortlessly.

- **Website & Direct Download:** https://cdc-erp-agent.pages.dev
- **APK Download:** [releases/cdc-erp-agent.apk](releases/cdc-erp-agent.apk) (Android 8.0+)
- **Made by Vaibhav**

---

## Screenshots

| Companies & CTC | CDC Notices | Your CVs | Account |
| :---: | :---: | :---: | :---: |
| <img src="docs/screenshots/drives.png" width="210" alt="Companies screen"/> | <img src="docs/screenshots/notices.png" width="210" alt="Notices screen"/> | <img src="docs/screenshots/resumes.png" width="210" alt="CVs screen"/> | <img src="docs/screenshots/account.png" width="210" alt="Account screen"/> |

---

## Features

- **Sign In Once (Auto-OTP):** Save your ERP credentials and Google App Password once. Fresh OTPs are captured automatically, used to sign in, and deleted from Gmail. Manual OTP also works anytime.
- **Hassle-Free Company Applications:** Browse companies with offered packages shown upfront, filter `All / Open / Applied`, read JDs in-app, and apply with CV 1, 2, or 3.
- **Live Deadlines:** Companies past their deadline stop showing **Apply** automatically — and if a deadline gets extended, the next sync brings **Apply** right back.
- **Real-Time Alerts:** Background sync notifies you when a new company opens (with package), when a new CDC notice is posted (with message preview), or when your roll number/name appears in a shortlist.
- **Built-In PDF Viewer:** Open notices and CV 1, 2, or 3 right inside the app with pinch-to-zoom, instant reopen caching, and a **Save** button to download directly to your phone.

---

## How to Sign In (One-Time Setup)

1. **Download & Install:** Install `cdc-erp-agent.apk` from [cdc-erp-agent.pages.dev](https://cdc-erp-agent.pages.dev) or [releases/cdc-erp-agent.apk](releases/cdc-erp-agent.apk).
2. **Turn On 2-Step Verification:** On the Gmail account linked to IIT KGP ERP, open [myaccount.google.com/security](https://myaccount.google.com/security) and enable **2-Step Verification**.
3. **Create a Google App Password:** Open [myaccount.google.com/apppasswords](https://myaccount.google.com/apppasswords), enter a name like **CDC ERP Agent**, and tap **Create**. Copy the **16-character code** (spaces do not matter).
4. **Auto-Login Once:** Open the app, enter your **Roll Number**, **Full Name**, and **ERP Password**. Tap **Fetch security questions** and save your 3 answers. Paste your **Gmail address** and **16-character App Password**, then tap **Auto-Login with Gmail OTP**.
5. **Allow Alerts:** Grant notification permission, then open **Account** and tap **Allow unrestricted battery** so alerts keep arriving on time.

Prefer not to use an App Password? Leave it blank and tap **Use manual OTP instead**.

---

## Build From Source

1. Open this folder in Android Studio (or run Gradle with JDK 17+ and Android SDK 36).
2. Run `./gradlew assembleRelease` (or `assembleDebug`).
3. Requirements: `minSdk 26`, `targetSdk 35`, `compileSdk 36`, Kotlin `2.1.0`, Jetpack Compose.

---

Made by **Vaibhav**.
