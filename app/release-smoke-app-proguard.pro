# AndroidJUnitRunner calls this shared app dependency after the app and test APK are shrunk separately.
-keep class androidx.tracing.Trace {
    public static <methods>;
}
