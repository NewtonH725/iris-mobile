# Iris Mobile R8 / ProGuard rules
-keep class io.github.newtonh725.irismobile.BuildConfig { *; }
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod

# Keep DataStore / Coroutines / ExifInterface reflection-safe classes
-dontwarn java.lang.invoke.StringConcatFactory
-dontwarn sun.misc.Unsafe
