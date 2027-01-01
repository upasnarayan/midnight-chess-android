# bridge.cpp exports this exact JNI class/method name; keep only the native entry point.
-keep,allowoptimization class io.github.upasnarayan.midnightchess.NativeStockfish {
    public native java.lang.String search(java.lang.String, int, boolean, int, int, int);
}
