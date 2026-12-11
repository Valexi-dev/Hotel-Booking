package com.luxury.hotel.bean;

/**
 * Simple JavaBean exposed to JSP through the ServletContext.
 */
public class AppStatus {

    private String appName;
    private String version;
    private String startTime;

    public AppStatus() {
    }

    public AppStatus(String appName, String version, String startTime) {
        this.appName = appName;
        this.version = version;
        this.startTime = startTime;
    }

    public String getAppName() {
        return appName;
    }

    public void setAppName(String appName) {
        this.appName = appName;
    }

    public String getVersion() {
        return version;
    }

    public void setVersion(String version) {
        this.version = version;
    }

    public String getStartTime() {
        return startTime;
    }

    public void setStartTime(String startTime) {
        this.startTime = startTime;
    }
}
