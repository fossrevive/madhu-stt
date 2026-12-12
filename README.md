# Madhu STT

Standalone offline Android STT & speaker diarization daemon (`io.github.fossrevive.stt`, `AGPL-3.0-or-later` + `COMMERCIAL_LICENSE.md`).

## Capabilities
- **Dual Voice Entry Points**: Standard `android.speech.RecognitionService` + `IMadhuVoiceService` AIDL (`dev.madhu.action.BIND_VOICE_SERVICE`).
- **16 kHz Mono PCM Pipe & 8s/256KB Ring Spec**: Accepts foreground-caller `ParcelFileDescriptor` PCM pipes with session preemption (`onSessionPreempted`) and automatic idle model unloading.
- **Zero `INTERNET` Permission**: Completely offline with structured unavailable health state when model weights are absent.
- **In-App Suggestions Box**: Zero-permission `mailto:` trigger (single-variable `FEEDBACK_EMAIL`) plus Telegram/GitHub/Copy handoff.
