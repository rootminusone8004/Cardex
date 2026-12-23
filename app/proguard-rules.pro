# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.

# Room Database & Entities
-keep class com.rootminusone8004.cardex.data.** { *; }
-dontwarn androidx.room.paging.**

# ViewBinding
-keepclassmembers class * implements androidx.viewbinding.ViewBinding {
    public static * inflate(...);
    public static * bind(...);
}

# Tesseract / Leptonica: the native code looks up these classes, fields and methods by name.
-keep class com.googlecode.tesseract.android.** { *; }
-keep class com.googlecode.leptonica.android.** { *; }

# JGit (git sync): message bundles are found by class name and filled in by reflection, and
# config values are matched to enum names. Unused code may go; nothing is renamed or rewritten.
-keep,allowshrinking class org.eclipse.jgit.** { *; }
# Message bundles (JGitText and the like) are created through their no-argument constructor by
# reflection only, so shrinking would remove it: keep them whole.
-keep class * extends org.eclipse.jgit.nls.TranslationBundle { *; }
# Parts of JGit that are never used here and rely on Java APIs Android lacks.
-dontwarn java.lang.management.**
-dontwarn javax.management.**
-dontwarn org.ietf.jgss.**
-dontwarn org.slf4j.impl.**
