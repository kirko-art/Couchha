# Keep the app's own classes as they are (services in the manifest, JSON models);
# libraries (Compose, OkHttp, Media3) are still optimised.
-keep class mk.velmar.couchha.** { *; }
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
