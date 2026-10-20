# Nextcloud single sign-on: its bundled rules don't cover obfuscation, see
# https://github.com/nextcloud/Android-SingleSignOn#r8proguard
-dontobfuscate
-keep class com.nextcloud.android.sso.** { *; }
