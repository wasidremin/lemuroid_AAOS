# Outside code and facts in the car build

This repository is GPL-3.0 (upstream Lemuroid). Anything brought in from elsewhere is listed here
and credited in the file's header. Only bring in code whose licence allows it inside a GPL-3.0 work:
GPL-3.0 itself, or permissive and public-domain licences (Unlicense, MIT, Apache-2.0, BSD).

| What | From | Licence | Where it lives here |
|---|---|---|---|
| `GlassOutline` (eight-point screen outline, largest rectangle) | `wasidremin/ocbm_equinoxev`, `host/gm_ccpa/netprobe_app/.../GlassOutline.kt` | Unlicense (same author) | `lemuroid-app/src/car/java/.../car/fit/GlassOutline.kt` |
| Outline editor view | same repo, `OutlineView.kt` | Unlicense (same author) | `.../car/fit/OutlineEditorView.kt` |
| Calibration screen design | same repo, `ScribbleActivity.kt` | Unlicense (same author) | `.../car/fit/ScreenFitActivity.kt` (rewritten) |
| Log upload format (`POST {base}/logs`, `{device, lines}`) and server address | same repo, `upload/UploadFeedback.kt`, `logging/LogExport.kt` | Unlicense (same author) | `.../car/diag/ReportUploader.kt` |
| Facts: Equinox panel geometry, GM VCU USB policy, wheel keys, hidden Files app, no adb | same repo, `docs/host/01_ANDROID_AND_AAOS.md`, `docs/host/02_GM_AAOS_FIELD_REFERENCE.md`, `FilesApp.kt` | Unlicense | Cited in comments and in `docs/car/PLAN.md` |
| Facts: AAOS parked-game rules | developer.android.com (car app quality, parked games), Android Developers Blog 2026-09-21 | documentation | `docs/car/PLAN.md` §1.3 |
