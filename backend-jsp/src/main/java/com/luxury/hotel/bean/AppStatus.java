package com.luxury.hotel.bean;

/**
 * 应用状态 JavaBean：保存应用名称、版本号和启动时间，
 * 由 DataSourceListener 创建后放入 ServletContext，供 JSP 页面直接展示。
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
