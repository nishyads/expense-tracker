# Kharcha

Personal expense tracker for Android. Reads bank SMS (SBI, Kotak, ICICI; HDFC and Axis too) on the phone, keeps everything on the phone.

- **Home:** the credit card's current bill cycle first (your spend vs. spends on others, bill so far, last bill and due date, available limit), then bank balances, who owes you, what's coming up.
- **Needs a tag:** spends the app couldn't place. Tap who it was for and what it was; the app remembers the merchant.
- **People:** friends, brother, Dad. Spends tagged to them + their EMIs, minus what they've paid back. Record a payment or mark settled.
- **Breakdown:** categories, last 6 months, repeating payments.
- **Backup:** one JSON file to save anywhere and restore on a new phone.

## Getting the app
Every push to `main` builds a new APK. Open the repo's **Releases** on the phone, download the newest `Kharcha-v0.1.N.apk`, open it to install or update (data is kept).

### First run on Android 13+
Android blocks SMS access for apps installed outside the Play Store. If "Allow SMS access" doesn't work:
Settings → Apps → Kharcha → ⋮ (top right) → **Allow restricted settings** → Permissions → SMS → Allow.
