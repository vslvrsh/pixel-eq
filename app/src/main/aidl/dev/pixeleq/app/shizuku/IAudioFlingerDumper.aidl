package dev.pixeleq.app.shizuku;

interface IAudioFlingerDumper {
    void destroy() = 16777114;
    String dumpAudioFlinger() = 1;
    int grantDumpPermission(String packageName) = 2;
}
