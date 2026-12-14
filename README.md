# AriSoft — Android AI Companion

Rebranding al versiunii v0.10. Identitatea vizibilă, prompturile și activarea vocală sunt AriSoft. Application ID Android păstrat pentru compatibilitate cu actualizările; identificatorii de stocare și protocol existenți sunt păstrați. Compilarea Android nu a fost verificată.

<div align="center">
<img width="1200" height="475" alt="GHBanner" src="https://ai.google.dev/static/site-assets/images/share-ais-513315318.png" />
</div>

# Run and deploy your AI Studio app

This contains everything you need to run your app locally.

View your app in AI Studio: https://ai.studio/apps/a9ac05db-9438-4f65-ab0e-311f0eb5ab16

## Run Locally

**Prerequisites:**  [Android Studio](https://developer.android.com/studio)


1. Open Android Studio
2. Select **Open** and choose the directory containing this project
3. Allow Android Studio to fix any incompatibilities as it imports the project.
4. Create a file named `.env` in the project directory and set `GEMINI_API_KEY` in that file to your Gemini API key (see `.env.example` for an example)
5. Remove this line from the app's `build.gradle.kts` file: `signingConfig = signingConfigs.getByName("debugConfig")`
6. Run the app on an emulator or physical device
7. If you have already published your app in AI Studio, please [request upload key reset](https://support.google.com/googleplay/android-developer/answer/9842756#zippy=%2Crequest-an-upload-key-reset) in Google Play Console.

## v0.5 — audit anti-simulation
Android TTS uses actual synthesis callbacks. Image/video failures no longer return procedural substitutes. Local compiler fallback reports unavailable. Demo mesh peers and synthetic ACK disabled. Agent completion is conservatively marked unverified/failed pending real verification. Context scores labeled heuristic; calibrated sound measurement unavailable in UI (internal legacy heuristics remain). Procedural music explicitly labeled. Legacy unused helper implementations remain. Android build and live API tests not run; no SDK/Gradle. GGUF inference and distributed inference still unavailable. No claim of production readiness.

## v0.6 — Context integrity
Removed fabricated biometric scores, acoustic dB estimates, unvalidated intention probabilities and automatic speculative cloud requests. Missing readings are explicitly unavailable. Manual generation remains. Android compilation and live API testing not performed.

## v0.8 — removal of legacy simulated inference
Removed canned local replies and code templates, unused Anthropic synthetic fallback, and synthetic transformer arithmetic including remote stage execution. Agent no longer inserts a canned program or records a requested goal as executed. Calculator retained as deterministic functionality; rejects unmatched parentheses and nonfinite results, limits input length. Six isolated Kotlin calculator checks passed (not Android build). Local GGUF and distributed inference remain unavailable; no native runtime added. Cloud router unchanged; live API tests and Android build remain pending.

## v0.9 experimental native integration
Requires reviewed llama.kt commit: `bash tools/bootstrap-local.sh <40-character commit SHA>` before Gradle sync. Android arm64, minSdk 29, JDK 21 and NDK r27+. Dependency not vendored: network DNS unavailable in authoring environment. Model download is initiated by existing Load Model action; SHA-256 checked against Hugging Face LFS metadata. No automatic download during inference. Cloud failure may fall back to a loaded local model. Native build, URLs and runtime untested. Token/s remains zero (not measured). No GitHub changes.

## v0.10 — corecții verificabile
- Istoricul local nu mai elimină ultimul mesaj user dacă diferă de prompt.
- Verificare închidere runtime înainte de publicarea rezultatului și după încărcare.
- Mesaj explicit pentru modulul llama.kt absent în Gradle.
- UI nu mai promite integrarea telemetriei și memoriei evolutive în promptul local.
- Test API cu exit code nenul dacă oricare furnizor eșuează.
- Test live încercat: 0/2, DNS indisponibil; nu dovedește indisponibilitatea furnizorilor.
- Compilare Android neefectuată; biblioteca nativă și SDK lipsesc.

## Custom wake phrase
Saved locally in voice_activation preferences; editable in voice panel. Exact prefix matching uses Android speech recognition, not a dedicated offline wake-word model. Kotlin matcher tests: 8/8 PASS. Android build and microphone tests not run.
