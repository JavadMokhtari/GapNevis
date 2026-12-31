# JNA and the UniFFI bindings are reached by reflection.
-keep class com.sun.jna.** { *; }
-keep class * implements com.sun.jna.** { *; }
-keep class org.example.dictation.core.** { *; }
-dontwarn java.awt.**
