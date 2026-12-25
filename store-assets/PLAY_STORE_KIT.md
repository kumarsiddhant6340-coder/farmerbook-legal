# FarmerBook: Bikri Hisab — Play Store Release Kit

## 1. App Identity (Play Console)
- **Package Name (`applicationId`)**: `in.farmerbook.app`
- **App Title (23 / 30 chars, policy-safe)**: `FarmerBook: Bikri Hisab`
- **Support Email**: `kumarsiddhant6340@gmail.com`
- **Target SDK**: `37` | **Min SDK**: `24`
- **Version**: `versionCode = 1`, `versionName = "1.0.0"`
- **Graphics Ready in `store-assets/`**:
  - `store-assets/icon_512.png` — exact `512x512` PNG
  - `store-assets/feature_graphic_1024x500.png` — exact `1024x500` PNG
- **GitHub Pages Ready in `docs/`**:
  - `docs/index.html`
  - `docs/privacy-policy.html` (English + Hinglish)
  - `docs/account-deletion.html` (English + Hinglish)

> **Release se pehle**: Jab GitHub Pages live ho jaye, `app/src/main/res/values/strings.xml` me `privacy_policy_url` aur `account_delete_url` ko apni asli `https://<username>.github.io/<repo>/...` link se badal dein.

---

## 2. Play Store Listing Copy (Factual Only — Zero Exaggeration)

### English
**Short Description (78 / 80 chars)**
> Sales, expense & stock ledger stored safely in your own Google Drive Sheet.

**Long Description**
> FarmerBook: Bikri Hisab is a simple record-keeping ledger for farmers and produce traders. Your data stays directly in your own Google Drive and Google Sheet — there is no central server, no ads, and no tracking.
>
> Key features:
> • Bilti (Sales) entries with one or multiple crops, optional variety and grade (Chhat), weight, crates, rate, advance, and automatic due calculation.
> • Works offline: entries are queued safely on your phone and synced to your Google Sheet when internet returns, with conflict checks before overwriting edits.
> • Expenses & Receipts (Kharcha / Parapti) with category, farm, notes, optional bill photos, and separate balance calculation.
> • FIFO Stock Tracking (In / Used) per farm and crop/input with unit conversion (kg/g, ltr/ml) and optional low-stock alerts (OFF by default).
> • Accounts & Reports (Party, Farm, Crop, Day, Month) with matching PDF receipts and reports you can share or print.
> • Built-in Data Check (Jaanch) screen to spot missing rates, duplicate bill numbers, mismatched totals, odd dates, or negative stock.
> • Backup copies tagged separately as BACKUP so the app never writes to backups.
> • Three languages: Hinglish, Hindi, and English. Light & Dark themes.
> • Try Demo mode with sample data before signing in.
>
> Permissions & Privacy:
> • Uses only the minimum Google Drive `drive.file` scope — the app accesses only the Sheet and photo folders it creates.
> • Photos use the Android system Photo Picker (no broad storage permission).
> • Low-stock notifications are optional and OFF by default.
> • In-app account deletion clears all local data on your phone and separately asks whether to keep (default) or trash Drive files.

### Hindi (हिन्दी)
**संक्षिप्त विवरण (77 / 80 अक्षर)**
> बिक्री, खर्चा और स्टॉक का हिसाब — सीधे आपकी अपनी Google Drive शीट में।

**पूरा विवरण**
> FarmerBook: Bikri Hisab किसानों और मंडी व्यापारियों के लिए सरल बही-खाता ऐप है। आपका पूरा डेटा सीधे आपकी अपनी Google Drive और Google Sheet में सुरक्षित रहता है — कोई बाहरी सर्वर, विज्ञापन या ट्रैकिंग नहीं।
>
> मुख्य सुविधाएं:
> • बिल्टी (बिक्री): एक या कई माल, वैरायटी और छाट (वैकल्पिक), पेटी, वजन, भाव, एडवांस और बाकी का अपने आप हिसाब।
> • ऑफलाइन मोड: बिना नेट के भी एंट्री जोड़ें या बदलें। नेट आते ही सुरक्षित सिंक और टकराव जांच।
> • खर्चा और प्राप्ति: फार्म, भाग, विवरण, बिल फ़ोटो और अलग शेष हिसाब।
> • स्टॉक ट्रैकिंग (FIFO): आया/लगा, kg/gram व ltr/ml बदलाव और वैकल्पिक कम-स्टॉक सूचना (डिफ़ॉल्ट बंद)।
> • हिसाब और PDF रिपोर्ट: पार्टी, फार्म, माल, दिन और महीने का हिसाब, PDF पर्ची और शेयर/प्रिंट।
> • जांच स्क्रीन: खाली भाव, दोहरा बिल्टी नंबर, अलग जोड़, अजीब तारीख और माइनस स्टॉक की जांच।
> • सुरक्षित बैकअप कॉपी (BACKUP टैग — ऐप उस पर कभी नहीं लिखती)।
> • 3 भाषाएं: हिंग्लिश, हिंदी और अंग्रेज़ी। लाइट और डार्क थीम।
> • लॉगिन से पहले "Demo dekho" मोड से पूरी ऐप आज़माएं।
>
> सुरक्षा और गोपनीयता:
> • सिर्फ `drive.file` अनुमति — ऐप केवल अपनी बनाई शीट और फ़ोटो फ़ोल्डर देख सकती है।
> • फ़ोटो Android Photo Picker से चुनी जाती है (पूरी गैलरी अनुमति नहीं)।
> • ऐप के अंदर से अकाउंट डिलीट करने पर फोन का डेटा साफ होता है और Drive फ़ाइलें रखने (डिफ़ॉल्ट) या ट्रैश करने का अलग सवाल पूछा जाता है।

---

## 3. Screenshots Plan (6–8 Screenshots — STRICTLY DEMO MODE ONLY)
Capture on a real phone in **Demo mode** (no real farmer names, numbers, or emails):
1. **Home Dashboard** (Light mode) — showing totals & summary cards.
2. **Bikri (Bilti) List** — showing multiple sample entries, search & filters.
3. **Bilti Detail / Receipt** — showing line items, variety/chhat, paid & due.
4. **New Bilti Form** — simple Maal, Peti, Wajan, Rate entry screen.
5. **Hisab (Party / Farm / Maal)** — totals & PDF export button.
6. **Kharcha & Parapti** — expenses/receipts with `[stock se]` tag.
7. **Stock (FIFO)** — balances with KAM / KHATAM / THEEK badges.
8. **Settings (Dark mode)** — language switcher, Wi-Fi photo switch, Backup & Privacy links.

---

## 4. Signing & Publish (AI Studio Managed Signing)
- No manual keystore or terminal command is required.
- Keep `signingConfigs` intact in `app/build.gradle.kts` — AI Studio's **Settings > Publish > Publish to Play Store** automatically supplies `KEYSTORE_PATH`, `STORE_PASSWORD`, and `KEY_PASSWORD` and builds the signed R8-minified AAB for Play Store.

---

## 5. Google Cloud OAuth & SHA-1 Checklist
You need separate Android OAuth clients in Google Cloud Console (**package name `in.farmerbook.app` for all**):
1. **Test/Debug Android Client** (already created): `5566b09a764a04145432389b33a2908295cc61b9`
2. **Play App Signing Android Client** (create right after uploading/publishing via AI Studio): copy SHA-1 from **Play Console → Test and release → Setup → App integrity → App signing → App signing key certificate**.

### OAuth Consent Screen: Testing → Production
1. Google Cloud Console → **Google Auth Platform → Branding / Audience**.
2. Confirm app name (`FarmerBook`), support email (`kumarsiddhant6340@gmail.com`), developer contact email, Privacy Policy URL (GitHub Pages URL), and App home page URL.
3. Verify **Data Access** includes **ONLY** `https://www.googleapis.com/auth/drive.file` (non-sensitive scope).
4. Click **Publish App** to move from **Testing** to **In production** (removes the 100-user limit and 7-day token expiry).

---

## 6. Play Console Declarations (Exact Answers + Reason)

### A. Data Safety
- **Does your app collect or share any of the required user data types?** → **No** *(Why: FarmerBook has no developer backend/server. Data is stored directly in the user's own Google Drive/Sheet and temporarily cached in app-private storage on device. Zero developer collection, zero ads, zero analytics, zero third-party sharing.)*
- **Is all user data encrypted in transit?** → **Yes** (HTTPS to Google APIs; Android Keystore AES/GCM for local session).
- **Do you provide a way for users to request data deletion?** → **Yes** (In-app Settings → Delete account + web page URL on GitHub Pages).

*(Note: If Google reviewer asks for extra clarity regarding Google Sign-In/Drive, add a brief note in the review instructions explaining zero developer server and direct user-owned Google Drive storage.)*

### B. Content Rating (IARC Questionnaire)
- Category: **Utility, Productivity, Communication, or Other**
- Violence / Sexual / Profanity / Gambling / Controlled substances / User-generated social sharing: **No** to all.
- Digital purchases / Ads: **No**.
- Result: **Everyone / Rated for 3+**.

### C. App Access (Play Console Reviewer Walkthrough)
Select: **"All or some functionality in my app is restricted"** and provide:
- Explain that **Demo mode** works immediately with zero login (30+ realistic sample records, CRUD, Kharcha, Stock, Reports, PDF, Jaanch).
- Exact reviewer steps:
  1. Open FarmerBook.
  2. Keep default language (or choose English / Hindi) and tap **Next**.
  3. Tap **Demo dekho** (Try Demo).
  4. Explore Home, Bikri, Hisab, Kharcha, Stock, Jaanch, PDF export, and Settings → Delete account.
- Explain that live Google Sheet mode connects only to the signed-in user's **own** Google Drive using `drive.file` (no developer test credentials required for core UI review).

---

## 7. Internal Testing → Closed Testing (12+ Testers, 14 Days)
1. Upload signed `app-release.aab` to **Internal testing** first.
2. Install on your own phone from the Play Internal Testing link. Verify:
   - Google Sign-In (with Play App Signing SHA-1 added!)
   - Create / read Sheet & save bilti
   - Photo upload
   - PDF share / print
   - Offline sync & Room cache
   - R8 release stability (zero crashes)
   - Settings → Account Delete + Privacy links
3. Promote the verified build to **Closed testing (Alpha)**, add **12+ real Gmail testers**, and keep them opted in continuously for **14 full days** before applying for Production access.

### Short Hinglish Tester Invite Message
> Namaste! Main apna naya Android app **FarmerBook: Bikri Hisab** test kar raha hoon. Ye kisanon aur mandi vyapariyon ke liye bikri, kharcha aur stock ka simple bahi-khata hai, jisme saara data sirf aapke apne Google Drive Sheet me rehta hai.
> Kripya is Play Store link se app join karke install karein aur kam se kam 14 din phone me rakhein:
> `<PLAY_CLOSED_TESTING_LINK>`
> Koi dikkat ya sujhav ho to seedhe mujhe batayein. Dhanyawad!
