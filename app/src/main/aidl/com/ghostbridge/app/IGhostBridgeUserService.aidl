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
    void destroy() = 16777114;
}
