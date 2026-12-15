# kxml2 bundles the Android XML Pull API. Keep it compatible with boot classes.
-keep class org.xmlpull.v1.** { *; }
# The platform parser implements the bundled interface with the same binary name.
-dontwarn android.content.res.XmlResourceParser
