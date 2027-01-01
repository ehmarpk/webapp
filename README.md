# Universal WebView for Android

Native Java Android app with an up to five prioritized HTTPS URLs, optional Bearer API key, automatic failover (12-second timeout, main-frame network error, or HTTP 4xx/5xx), saved settings, refresh, back navigation, and Android Keystore encryption for the key.

## Generate an APK without installing software

1. Create a free GitHub repository (preferably private).
2. Upload the **contents** of this ZIP to the repository, including `.github/workflows/build-apk.yml` (enable showing hidden files when extracting).
3. Open the repository's **Actions** tab. Select **Build Android APK**, then **Run workflow**. If Actions is disabled, enable it in repository settings.
4. When the run succeeds, open its page and download the `universal-webview-debug-apk` artifact.
5. Extract the artifact ZIP to obtain `app-debug.apk`, then install on your Android device. Android may require permission to install apps from that source.

This is a **debug APK for personal testing**, not a release-signed Play Store build. Change package name, icon, branding and signing for production.

## API key limitation

The key is sent as an `Authorization: Bearer <key>` HTTP header only on the initial top-level load. Android WebView does NOT propagate custom headers to later navigation, redirects, assets, or fetch/XHR calls. For persistent authenticated sessions, your server should exchange the key for a secure HttpOnly session cookie. Never put API keys in URLs. The app blocks navigation to a different host and to non-HTTPS URLs. External authentication redirects may therefore require a tailored implementation.

## Other limitations

Camera, microphone, geolocation, file upload and downloads are not implemented in this starter. Test on a real device. Websites must themselves be mobile-responsive. Android-only; iOS requires a separate project.

## Five-server failover

Enter up to five URLs in priority order. Blank slots are skipped. On each launch and Refresh, the app starts from the first nonblank address, then tries backups if the main-frame request fails or times out (12 seconds). The same optional API key is sent to each configured host, so enter only servers you trust. A successful initial page load is not a full application health check.
