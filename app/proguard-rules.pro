# R8 rules for the release build.
# Room, WorkManager, CameraX, ML Kit, Compose and AndroidX ship their own
# keep rules, and the app uses no reflection of its own, so nothing is needed
# here yet. Keep line numbers so crash reports still point at the right line.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
