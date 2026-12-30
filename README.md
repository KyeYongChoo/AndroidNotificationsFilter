# NotiFilter

A free, open-source Android app that automatically dismisses notifications matching your regular-expression rules. It's like FilterBox, but it has **no internet permission**, so it can't send anything off your phone, and you can check that yourself.

## Features

- **Regex rules.** Match on the app, the notification title, the notification text, or any combination. Every filled-in condition must match. Blank conditions are ignored.
- **Manage rules in bulk.** Tap **Select** (or long-press a rule), then turn the selected rules on or off or delete them. *Delete all rules* is in the ⋮ menu.
- **Create rules from the notification shade.** Add the **"Filter a notification"** Quick Settings tile. Pull down the shade, tap the tile, pick the notification you're annoyed by, and you get a pre-filled rule. Save it and the notification is dismissed straight away.
- **Pause tile.** A second **"Notification filter"** tile turns all filtering on or off. On Android 13+ add it with **⋮ → Add Pause tile**; on older versions, edit your Quick Settings panel and drag it in.
- **Pattern guide.** **How to write patterns**, in the rule editor, starts with plain keywords and then teaches regular expressions by example, with a box to try your own.
- **Several keywords, no symbols to remember.** **Add another keyword** gives each one its own box, and the rule looks for any of them.
- **Live preview.** While you edit a rule, you see which notifications in your Recent and Filtered tabs it matches.
- **Filtered history.** See what was dismissed and which rule did it. Tap **Open** to see one you needed after all: recent ones open exactly where the notification would have taken you, older ones open their app. Tap **Select** to remove just some entries, or **Clear** to remove them all.
- **Recent mirrors your notification shade.** It lists what's in the shade right now. A notification leaves the list when you swipe it away, open it, or a rule hides it.
- **Search.** The search bar at the top narrows the current tab to rules or notifications containing what you type (app, title, text or pattern).
- **Export and import** your rules as JSON. Cloud backup is deliberately off (see below), so use this to move rules between phones.
- Material You design with a dark theme. Supports Android 8.0 (API 26) and newer.

## Using it

The first time you open the app, a guided tutorial walks you through filtering your first notification: a blue arrow points at each button to tap, and moves on when you tap it. Replay it any time with the **Tutorial** button at the top.

1. Install and open the app, then tap **Grant access** and turn on NotiFilter in *Notification access*.
   - Android will warn that the app could reply to messages, answer calls and change Do Not Disturb. That's Android's standard wording for every app with notification access, and apps can't change it. NotiFilter only uses the access to dismiss notifications that match your rules, and it has no internet permission (see [Privacy](#privacy-and-how-to-check-it-yourself)).
   - If you sideloaded the APK (installed it outside the Play Store), Android 13+ may say this is a *restricted setting*. Go to *Settings → Apps → NotiFilter → ⋮ → Allow restricted settings* and try again.
2. Add the Quick Settings tile. On Android 13+ use **⋮ → Add Quick Settings tile**. On older versions, edit your Quick Settings panel and drag the tile in.
3. When an unwanted notification arrives, pull down the shade, tap **Filter a notification**, and tap the notification. The rule starts as an exact match on that title. Generalise it if you want, then tap **Save**.

### Writing patterns

How a rule decides whether to hide a notification:

- **All filled-in conditions must match.** A rule has up to three: **App** (an exact app), **Keywords in title** and **Keywords in text**. Blank conditions are ignored.
- **Keywords match anywhere.** They're [Java regular expressions](https://developer.android.com/reference/java/util/regex/Pattern), so `sale` matches "Big SALE today". To match the whole field instead, wrap the pattern in `^` and `$`. Capital letters don't matter; start the pattern with `(?-i)` if they should. A `/` is just a slash, not "or", because it's common in real notifications (24/7, dates, links).
- **Title** is the notification's title, or its expanded title if it only has that.
- **Text** is everything else, one part per line: the text, expanded text, sub-text, inbox lines and messaging-style messages. A pattern can match within any of those lines. `^` and `$` mean the start and end of the whole block, not of each line (start the pattern with `(?m)` to change that), and `.` doesn't match across lines.
- **Rules made from a notification** (from the Recent tab or the Quick Settings tile) start as: the same app, the exact title (`^…$`), and the text's first line matching anywhere. Every number becomes `\d+` (any number), so a rule made from "3 new messages" also catches "12 new messages", and one made from a code message catches the next code. Loosen it further before saving if you like.
- **Often the title or the text is enough by itself.** If an SMS sender's titles vary, leave the title blank and match `promotion` in the text. If the title is always "Try the trending" and the text varies, match the title and leave the text blank.

| Goal | App | Title | Text |
|---|---|---|---|
| Hide every notification from one app | `com.example.shop` | | |
| Hide promo messages from any app | | | `\b(sale\|promo\|coupon)\b\|\d+% off` |
| Hide "X liked your photo" | `com.instagram.android` | | `liked your (photo\|post)` |
| Hide a title exactly | | `^Backup complete$` | |
| Hide verification codes except from your bank | | | `^(?!.*MyBank).*\bcode\b` |

## Privacy, and how to check it yourself

Your notifications are some of the most sensitive data on your phone. NotiFilter's privacy promise is enforced by Android itself, not just by a policy:

- **No `INTERNET` permission.** On Android, an app can't open a network socket without `android.permission.INTERNET`; the OS kernel blocks it. NotiFilter's manifest explicitly *removes* that permission (and `ACCESS_NETWORK_STATE` / `ACCESS_WIFI_STATE`), even if a library tried to add it.
- **A build-time guard.** `app/build.gradle.kts` registers `verify<Variant>NoPermissions`, which runs before every `assemble`/`bundle` and **fails the build** if the final merged manifest requests any permission. The one exception is `…DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`, a signature-level permission AndroidX defines so the app's own internal broadcasts stay private. It grants no access to anything.
- **No cloud backup or device transfer.** `allowBackup="false"` plus `data_extraction_rules.xml` exclude everything. Data lives in the app's private no-backup directory.
- **No analytics, ads, crash reporters or Google Play Services.** The only dependencies are AndroidX/Jetpack Compose UI libraries.
- **No embedded dependency blob.** `dependenciesInfo` is turned off, so the APK holds nothing that's encrypted and uninspectable.

**How anyone can check this:**

- **Google Play:** on the app's store page, open *About this app → App permissions → See more*. It lists no network access. The Data safety section will say *"No data collected"* and *"No data shared"*. Note that Data safety is self-declared, while the permission list comes from the APK itself.
- **On the phone:** go to *Settings → Apps → NotiFilter → Permissions* (it has none), or long-press the app icon → App info.
- **From an APK:** run `aapt2 dump permissions app.apk`, or open the APK in Android Studio (*Build → Analyze APK*) and look at the manifest.
- **From the source:** it's all here. The whole app is about a dozen Kotlin files.

One honest caveat: an app without `INTERNET` could in theory pass data to another app through an Intent. NotiFilter only launches Android's own Settings screens, the system file picker you use for export/import, and, when you tap **Open** in the Filtered tab, the app a hidden notification came from (the same thing tapping the notification would have done). You can confirm that by searching the code for `startActivity`, `send(` and `launch(`.

## Building

You need Android Studio (or JDK 17–21 plus the Android SDK with platform 36).

```sh
./gradlew testDebugUnitTest      # unit tests for rule matching
./gradlew assembleDebug          # app/build/outputs/apk/debug/app-debug.apk
./gradlew bundleRelease          # .aab for Google Play (configure signing first)
```

Install a debug build with `adb install app/build/outputs/apk/debug/app-debug.apk`.

## Publishing to Google Play: checklist

1. **Change the `applicationId`** in `app/build.gradle.kts` (and `namespace` and the Kotlin package, if you like) to one you control. A Play package name is permanent.
2. Set up release signing and build `bundleRelease`.
3. **Data safety form:** "Does your app collect or share any of the required user data types?" → **No**. Notification contents are only processed on the device, and Google's definition of "collect" covers only data sent off the device.
4. **Privacy policy:** host [`PRIVACY.md`](PRIVACY.md), for example on GitHub Pages, and link it in Play Console.
5. Optional, for stronger verifiability: enable **[code transparency](https://developer.android.com/guide/app-bundle/code-transparency)** (`bundletool add-transparency`). Users can then check that the APK Play delivered contains exactly the code you signed, even though Play re-signs apps. You can also publish to F-Droid or IzzyOnDroid, which build or verify from source.

## Known limitations

- **Ongoing notifications** (music players, navigation, foreground services) can't be cancelled by notification listeners. NotiFilter hides them by snoozing them for 24 hours and re-filters them when they come back. This works best-effort and depends on the OS version.
- **Group summary** notifications aren't matched directly, because dismissing a summary would also remove non-matching notifications in the same group.
- A dismissed notification may still make its sound or vibration, because Android alerts at the same moment it tells listeners about the notification. To silence an app entirely, turn off its notification channel in system settings.
- **One-time codes may be hidden from NotiFilter on some phones.** To stop malware stealing login codes, some phones on Android 15 and newer give notification-access apps a censored copy of notifications that look like they contain a one-time code. On those phones, rules that match the code text (like the verification-code example above) may not catch them. Rules that match on the app or the title still work. In testing on a vivo phone running Android 16, codes were not hidden.

## License

[GPL-3.0](LICENSE). You're free to use, study, modify and share it. Derivatives must stay open source.
