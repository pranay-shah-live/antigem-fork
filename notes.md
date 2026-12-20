# Project Notes & Deferred Fixes

## Termux:X11 (`ai.antigem.x11`): `BadParcelableException` — missing `CREATOR` on `ViewPager$SavedState`

- **Status:** Pending fix in `github.com/antigem/termux-x11`
- **Reported symptom:** Crash reported via AntiGem's `CrashHandler` under `ai.antigem` during `ActivityThread.handleStartActivity` → `Activity.performRestoreInstanceState` → `Activity.onRestoreInstanceState` → `PhoneWindow.restoreHierarchyState`:
  ```text
  android.os.BadParcelableException: Parcelable protocol requires a Parcelable.Creator object called CREATOR on class androidx.viewpager.widget.ViewPager$SavedState
  Caused by: java.lang.NoSuchFieldException: CREATOR
  ```
  There is no AntiGem activity frame in the stack trace, and nothing new appears in `Last screens`.
- **Root cause:**
  - `antigem-termux-x11-sharedUid.apk` (`ai.antigem.x11`) declares both `android:sharedUserId="ai.antigem"` and `android:process="ai.antigem"` (see `app/src/main/java/ai/antigem/data/x11/X11DesktopManager.kt`), so its activities run inside AntiGem's process and uncaught exceptions hit AntiGem's `CrashHandler`. Because `CrashBreadcrumbs` is registered on `AntiGemApplication` (not Termux:X11's `com.termux.x11.LorieApp`), Termux:X11 screens never appear in `Last screens`.
  - `com.termux.x11.MainActivity` uses `androidx.viewpager.widget.ViewPager` (`getTerminalToolbarViewPager()`) for its extra-keys toolbar and extends `AppCompatActivity` without overriding `onRestoreInstanceState(Bundle)`.
  - R8 in `antigem-termux-x11-sharedUid.apk` stripped the static `CREATOR` field from `androidx.viewpager.widget.ViewPager$SavedState` — and from all 15 other `*SavedState` classes in that APK (`AbsSavedState`, `Toolbar$SavedState`, `SearchView$SavedState`, `AppCompatSpinner$SavedState`, `NestedScrollView$SavedState`, `RecyclerView$SavedState`, `LinearLayoutManager$SavedState`, `StaggeredGridLayoutManager$SavedState`, and all `androidx.preference.*SavedState` classes).
  - AntiGem's own `app/proguard-rules.pro` and `SafeActivity` / `SafeComponentActivity` guards only affect AntiGem's APK (which does not package `androidx.viewpager`).
- **Fix to apply in `antigem/termux-x11`:**
  1. Ensure `getDefaultProguardFile("proguard-android-optimize.txt")` is included and/or add an explicit keep rule in `termux-x11`'s ProGuard/R8 config so `CREATOR` is preserved on every `Parcelable`:
     ```proguard
     -keepclassmembers class * implements android.os.Parcelable {
         public static final ** CREATOR;
     }
     ```
  2. Optionally wrap `super.onRestoreInstanceState(savedInstanceState)` in `try/catch (RuntimeException)` in `com.termux.x11.MainActivity` and `com.termux.x11.LoriePreferences` (same pattern as `app/src/main/java/ai/antigem/SafeActivity.kt`).
  3. Rebuild and publish a new `antigem-termux-x11-sharedUid.apk` release.
