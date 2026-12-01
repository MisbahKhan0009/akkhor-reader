# The engine finds its Kotlin side by name over JNI: keep dev.akkhor.Native
# and every native method on it exactly as declared.
-keep class dev.akkhor.Native { *; }
-keepclasseswithmembernames,includedescriptorclasses class * {
    native <methods>;
}
