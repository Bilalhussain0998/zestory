# ==============================================================================
# Zestory R8 / ProGuard Configuration
# Optimized for code shrinking, tree-shaking, optimization, and obfuscation
# while preserving framework entry points, Room, Retrofit, Moshi, and WorkManager.
# ==============================================================================

# --- Optimization & Obfuscation Directives ---
-repackageclasses 'z'
-allowaccessmodification

# Strip verbose and debug Android logging in minified release builds
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
}

# Preserve anonymized source file & line numbers for release crash de-obfuscation
-keepattributes SourceFile,LineNumberTable,Exceptions,Signature,InnerClasses,EnclosingMethod,RuntimeVisibleAnnotations,RuntimeVisibleParameterAnnotations
-renamesourcefileattribute SourceFile

# --- Android Entry Points & Manifest Components ---
-keep class com.example.ZestoryApplication {
    public <init>();
}
-keep class com.example.MainActivity {
    public <init>();
}
-keep class com.example.core.cooking.CookingTimerBroadcastReceiver {
    public <init>();
}

# --- WorkManager Background Workers ---
-keep class * extends androidx.work.CoroutineWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}

# --- Room Database, Entities, DAOs, and Migrations ---
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class * {
    <fields>;
    <init>(...);
}
-keep @androidx.room.Dao interface * {
    public <methods>;
}
-keepclassmembers class com.example.core.database.ZestoryDatabase$Companion {
    public *;
}

# --- CameraX Reflection Provider ---
-keep class androidx.camera.camera2.Camera2Config$DefaultProvider { *; }
-dontwarn androidx.camera.**

# --- Kotlin Runtime, Coroutines & Reflection Metadata ---
-keepclassmembers class kotlin.Metadata {
    public <methods>;
}
-keep class kotlinx.coroutines.android.AndroidDispatcherFactory { *; }
-keep class kotlinx.coroutines.android.AndroidExceptionPreHandler { *; }
-dontwarn kotlinx.coroutines.**

# --- Retrofit & OkHttp ---
-dontwarn retrofit2.**
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
-dontwarn org.bouncycastle.**

-keepclasseswithmembers,allowobfuscation interface * {
    @retrofit2.http.* <methods>;
}
-keepclassmembers,allowshrinking,allowobfuscation class * {
    @retrofit2.http.* <methods>;
}

# --- Moshi Codegen & Reflective DTOs (Targeted instead of broad package keeps) ---
-keepclassmembers class * {
    @com.squareup.moshi.FromJson *;
    @com.squareup.moshi.ToJson *;
}
-keep @com.squareup.moshi.JsonClass class * { *; }
-keepclassmembers class **JsonAdapter {
    public <init>(com.squareup.moshi.Moshi);
}
-keepclassmembers class * {
    @com.squareup.moshi.Json <fields>;
}

# Preserve field names/constructors only for reflective network/backend DTO contracts
-keepclassmembers class com.example.core.backend.*Dto {
    <fields>;
    <init>(...);
}
-keepclassmembers class com.example.core.network.*Request {
    <fields>;
    <init>(...);
}
-keepclassmembers class com.example.core.network.*Response {
    <fields>;
    <init>(...);
}
-keepclassmembers class com.example.core.network.VisionIngredientCandidate {
    <fields>;
    <init>(...);
}

# Preserve enum constants referenced by Room type strings & Moshi serialization
-keepclassmembers enum com.example.core.model.* {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# --- Google Mobile Ads & UMP Consumer Keep Rules ---
-keep class com.example.core.ads.**Dto {
    <fields>;
    <init>(...);
}
-keepclassmembers enum com.example.core.ads.* {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
-dontwarn com.google.android.gms.ads.**
-dontwarn com.google.android.ump.**

# --- Google Filament 3D / gltfio Native & JNI Keep Rules ---
-keep class com.google.android.filament.** { *; }
-dontwarn com.google.android.filament.**
-keep class com.example.core.visualization.**Dto {
    <fields>;
    <init>(...);
}
-keepclassmembers enum com.example.core.visualization.* {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
