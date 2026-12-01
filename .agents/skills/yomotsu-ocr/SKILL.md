---
name: yomotsu-ocr
description: Diagnose or change Yomotsu's OCR pipeline, including ML Kit, DBNet, PaddleOCR, native inference, and text geometry used by cleanup or translation.
---

- Start with the caller and backend selection in `app/src/main/java/eu/kanade/translation`. Read `docs/y19-dbnet-execution.md` or `docs/y19-dbnet-mlkit-execution.md` for context and confirm behavior in current code.
- For model or preprocessing changes, inspect `ppocr-sdk/MODELS.md` and the matching engine. For DBNet buffer or JNI changes, inspect `dbnet-native/src/main/cpp/buffer_contract.h` and its native test.
- When changing coordinates, trace the source image through EXIF orientation, scaling, detection, and mapping back to the image used by cleanup. For DBNet service changes, verify ownership of buffers and cleanup when the process dies.
- Select focused tests in `app/src/test/java/eu/kanade/translation/detection` for data and geometry changes. Check the matching tests in `app/src/androidTest/java/eu/kanade/translation/detection` for EXIF, mask layout, and process-lifecycle behavior on Android.
