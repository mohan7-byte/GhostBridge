package com.ghostbridge.app;

interface IGhostBridgeUserService {
    int getUid() = 1;
    boolean setDisplayPowerMode(int mode) = 2;
    String getDisplayPowerStatus() = 3;
    String execShell(String command) = 4;
    boolean launchPackage(String packageName) = 5;
    boolean setMobileDataEnabled(boolean enabled) = 6;
    String getLastError() = 7;
    boolean setTetheringEnabled(boolean enabled) = 8;
    boolean startScrcpyServer(String sourceJarPath, String version, int maxSize, int maxFps, int bitRate) = 9;
    void stopScrcpyServer() = 10;
    boolean isScrcpyRunning() = 11;
    boolean startTcpBridge(int port) = 12;
    void stopTcpBridge() = 13;
    int getActiveBridgeClients() = 14;
    String getScrcpyLogs() = 15;
    boolean setSpeakerphoneForce(boolean enabled) = 16;
    String captureScreenPeek(int maxWidth, int quality) = 17;
    String dumpUiElements() = 18;
    boolean injectInputTap(int x, int y) = 19;
    boolean injectInputSwipe(int x1, int y1, int x2, int y2, int durationMs) = 20;
    boolean injectInputText(String text) = 21;
    boolean injectKeycode(int keycode) = 22;
    boolean lockPhone() = 23;
    String captureScreenPeekV2(int maxWidth, int quality, String format, boolean grayscale, boolean skipUnchanged) = 24;
    String captureScreenPeekFast(int fullW, int fullH, int maxWidth, int quality, String format, boolean grayscale, boolean skipUnchanged) = 25;
    void stopPeekDisplay() = 26;
    byte[] capturePeekBinary(int fullW, int fullH, int maxWidth, int quality, String format, boolean grayscale, boolean skipUnchanged, int waitForFrameMs) = 27;
    boolean setUsbTetheringEnabled(boolean enabled) = 28;
    boolean wakePhone() = 29;
    String listRecentApps() = 30;
    boolean closeApp(String packageName, int taskId) = 31;
    void destroy() = 16777114;
}
