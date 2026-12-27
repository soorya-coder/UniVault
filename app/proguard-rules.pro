-keepattributes *Annotation*
-keepclassmembers class * {
    @kotlinx.serialization.Serializable *;
}
-dontwarn org.apache.commons.compress.**
-dontwarn com.github.junrar.**
