# ADR 0002: Barcode scanning with CameraX and ML Kit (bundled model)

- Status: Accepted
- Date: 2026-12-18

## Context

The store keeper scans the barcode on a shelf label to choose an item. The label holds the item code (for example `STA-001`) as Code 128 or a QR code. The store room may have no signal and dim light. The library has to be free.

## Decision

The app uses CameraX for the camera and Google ML Kit barcode scanning, with the model bundled into the app (`com.google.mlkit:barcode-scanning`), for decoding. `androidx.camera:camera-mlkit-vision` connects the two.

- The model is bundled, so scanning works offline from the very first start. The other ML Kit variant downloads its model through Google Play services on first use, which can fail in the store room.
- The app shows its own camera screen. That lets it explain a bad scan or an unknown code without closing the camera, add a torch button for dark shelves, and run its own camera permission flow.
- The scanner reads all barcode formats. A wrong barcode, such as the one on a product box, is then read and reported as "not a store room label" instead of being silently ignored.

## Alternatives considered

- **ZXing (zxing-android-embedded):** fully open source, but in maintenance mode, it opens its own activity, and it is weaker on worn or angled 1D barcodes.
- **Google Code Scanner (Play services):** needs no camera permission, but it downloads a module through Play services and its screen can't be changed to show the app's messages.

## Consequences

- The APK is about 2–3 MB bigger per CPU architecture because of the bundled model.
- ML Kit is free but not open source, and it is covered by Google's ML Kit terms.
- Every barcode is checked in `CountInput.readScan`, so a misread never selects an item whose code doesn't match the label format and doesn't exist in the database.
