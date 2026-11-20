# Third-party notices

Mutqin AI bundles and uses the following third-party work. Full licence texts
ship with the upstream projects; this file records what is used, where, and
under which licence.

## Quran speech recognition model

- **Model:** Whisper Tiny fine-tuned on Quranic recitation
- **Author:** Tarteel AI — <https://huggingface.co/tarteel-ai/whisper-tiny-ar-quran>
- **Licence:** Apache License 2.0
- **Used for:** Mutqin AI's on-device recogniser (downloaded on request from
  Settings, ~99 MB, stored in the app's private files).

The int8 ONNX export used by the app was produced with the official k2-fsa
exporter and published as:

- **Repository:** <https://huggingface.co/Synthesium/quran-whisper-sherpa-onnx>
- **Licence:** Apache License 2.0 (declared by the publisher)
- **Files:** `tiny-ar-quran-encoder.int8.onnx`, `tiny-ar-quran-decoder.int8.onnx`,
  `tiny-ar-quran-tokens.txt`

## Speech runtime

- **Project:** sherpa-onnx — <https://github.com/k2-fsa/sherpa-onnx>
- **Author:** k2-fsa (Next-gen Kaldi)
- **Licence:** Apache License 2.0
- **Used for:** running the Whisper model on the device. Bundled as the
  prebuilt Android AAR `app/libs/lib-sherpa-onnx-6.25.21.aar`, published by
  `com.bihe0832.android` on Maven Central. The archive carries
  `libsherpa-onnx-jni.so`, which dynamically links `libonnxruntime.so`; that
  library is unpacked from the same publisher's `lib-onnx` 6.16.7 artifact (the
  dependency its POM declares) into `app/src/main/jniLibs/<abi>/`.

## ONNX Runtime

- **Project:** ONNX Runtime — <https://github.com/microsoft/onnxruntime>
- **Author:** Microsoft Corporation
- **Licence:** MIT
- **Used for:** executing the Whisper graphs. Shipped as `libonnxruntime.so`
  (version 1.17.1, the build `lib-sherpa-onnx` declares) for `arm64-v8a` and
  `armeabi-v7a`.

## Model architecture

- **Project:** Whisper — <https://github.com/openai/whisper>
- **Author:** OpenAI
- **Licence:** MIT
- **Used for:** the acoustic architecture that Tarteel AI fine-tuned; not
  distributed separately by this app.

## No audio leaves the device — unless you send it

Recognition runs entirely on the phone. The microphone buffer used for grading is
never uploaded and is discarded after decoding.

The one exception is a Halaqa recording the member explicitly chooses to send. It
is kept in a private Supabase bucket, visible only to that member and the
teachers of that circle, and either side can delete it. Nothing is uploaded
unless the recording is made and "Send recording" is tapped.
