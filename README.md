# Daily Routine — Android app

Runs entirely on your phone. No account, no internet, no server.

## Get the APK (pick one)

**A. GitHub (no installs, ~5 min)**
1. Create a new private repo on github.com and upload everything in this folder (keep the `.github` folder).
2. Open the **Actions** tab → "Build APK" runs automatically. When it turns green, open the run → download **DailyRoutine-apk**.
3. Unzip → copy `app-debug.apk` to your phone → tap it → allow "Install unknown apps".

**B. Android Studio**
Open this folder → wait for sync → plug in phone (USB debugging on) → press ▶ Run.
Or Build → Build APK(s) → `app/build/outputs/apk/debug/app-debug.apk`.

## First run (important)
Open **Alerts & settings** and fix every ✗. On Xiaomi/Redmi, Oppo, Vivo, Realme, OnePlus and Samsung also:
- Settings → Apps → Daily Routine → Battery → **No restrictions / Unrestricted**
- Enable **Autostart** (Xiaomi/Oppo/Vivo) so alarms survive reboots.
Then tap **Test alarm**, lock the phone, and confirm it rings.

## How it works
- **Week plan** maps each weekday to a schedule (Mon–Fri Weekday, Sat–Sun Weekend by default).
- **Day tab** → tap a date → edit any activity. This only changes that date (yellow dot). The template stays unchanged. Use it the night before.
- **Load a schedule for this day** puts a whole different schedule on one date.
- **Schedules** → create custom schedules (blank or copied), then assign them to weekdays or to single dates.
- Alerts per activity: none / 🔔 notification / ⏰ alarm (rings until dismissed, snooze 5 min), at start or 5–30 min before.
- Alarms are planned 7 days ahead and re-planned after each alert, at midnight, and on reboot or time-zone change.
- Date edits older than 30 days are cleaned up automatically. Back up from **Alerts & settings → Backup**.

To change the look or logic of the screens, edit `app/src/main/assets/index.html` (you can open it in a desktop browser to preview).
