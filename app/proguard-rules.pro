# Release builds drop verbose, debug and info logging entirely, so nothing chatty
# (and never any screen text) reaches logcat. Warnings and errors are kept.
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}
