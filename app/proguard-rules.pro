# R8 keep rules for standalone CDC ERP Agent
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod

# OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Jsoup
-keep class org.jsoup.** { *; }
-dontwarn org.jsoup.**

# WorkManager worker entry point
-keep class com.iitkgp.cdcagent.sync.ErpSyncWorker { *; }
