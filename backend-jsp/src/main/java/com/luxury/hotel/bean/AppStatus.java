package com.luxury.hotel.bean;

/**
 * 应用状态 JavaBean：保存应用名称、版本号和启动时间，
 * 由 DataSourceListener 创建后放入 ServletContext，供 JSP 页面直接展示。
 */
// 【文件导读】这是一个最典型的 JavaBean（只有私有字段 + 无参构造 + getter/setter 的普通 Java 类），
// 用来保存“这个酒店预订系统叫什么名字、版本是多少、什么时候启动的”三条展示信息。
// 谁创建它：config/DataSourceListener 在 Web 应用启动时 new 出来，并放进 ServletContext（整个应用共享的全局域）。
// 谁使用它：JSP 页面通过 EL 表达式（如 ${appStatus.version}）读取，页面底部或状态页就能显示版本号与启动时间。
// 它不访问数据库，也不处理业务，只负责“装数据、让 JSP 能取值”，属于 MVC 里的 Model（JavaBean 模型）。
public class AppStatus {

    // 三个字段都用 private 修饰：private 表示“只能在本类内部访问”，外部代码不能直接改字段，
    // 必须通过下面的 get/set 方法读写，这样以后想加校验或改格式时只需要改方法，不会影响调用方。
    // appName：应用名称（例如酒店预订系统的显示名），页面标题或页脚展示用。
    // version：应用版本号字符串，状态页展示用，方便确认当前部署的是哪一版。
    // startTime：应用启动时间（已经格式化成字符串），状态页展示“服务已运行/启动于何时”。
    private String appName;
    private String version;
    private String startTime;

    // 无参构造器：JavaBean 规范要求必须提供一个无参构造，这样框架或工具（例如 JSP 的 <jsp:useBean>）
    // 才能先 new 一个空对象再逐个 set 属性；这里方法体为空，表示创建时三个字段都还是 null。
    public AppStatus() {
    }

    // 带参构造器：DataSourceListener 启动时用一行 new AppStatus(名称, 版本, 时间) 直接一次性赋好三个值，
    // 省去先 new 再连续调用三次 set 的麻烦。参数顺序就是字段声明顺序，this.appName 表示“本对象的字段”，
    // 用来区分同名的构造参数和字段。
    public AppStatus(String appName, String version, String startTime) {
        this.appName = appName;
        this.version = version;
        this.startTime = startTime;
    }

    // 下面是三组 getter/setter，形式完全一样：getXxx() 返回字段值，setXxx(值) 把参数写进字段。
    // 这就是 JavaBean 的“属性”机制：字段是私有的 appName，但对外暴露的属性名是 appName，
    // JSP 里的 EL 表达式 ${appStatus.appName} 会自动找到 getAppName() 来取值（去掉 get、首字母小写）。
    // 所以页面不需要、也不能直接碰 private 字段，而是通过这些公开方法拿到值；答辩时可以说“JavaBean 就是私有字段加公开读写方法的模型类”。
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
