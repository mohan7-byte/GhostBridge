package com.ghostbridge.app;

interface IGhostBridgeUserService {
    int getUid() = 1;
    boolean setDisplayPowerMode(int mode) = 2;
    String getDisplayPowerStatus() = 3;
    String execShell(String command) = 4;
    boolean launchPackage(String packageName) = 5;
    boolean setMobileDataEnabled(boolean enabled) = 6;
    String getLastError() = 7;
    void destroy() = 16777114;
}
