package com.luxury.hotel.dto;

import java.math.BigDecimal;

/**
 * 员工展示对象，字段结构与原 Spring Boot 接口一致；
 * assignedHotelId/assignedHotelName 表示该员工所属（可操作）的酒店。
 */
// 【文件导读】StaffDTO 是员工信息的展示/请求两用对象：后台员工管理表格显示、前台工作台判断岗位和所属酒店，以及新增/编辑员工时接收请求 JSON。
// 数据来源：StaffService.query()/map() 查 staff 表（staff_id、email、first_name、last_name、role、salary、assigned_hotel）并 JOIN hotels 取 hotel_name 作为 assignedHotelName。staff 表只存人事信息，不存密码和登录账号；员工登录用的是 users 表里同邮箱、role=STAFF 的记录，StaffService.createStaff 会在同一事务里同时插入 staff 和 users 两行。
// 谁在用它：① 页面：ViewServlet.adminDashboard 把 getAllStaff() 放进 request 属性 staff，admin-dashboard.jsp 用 c:forEach 渲染员工表格（member.firstName、lastName、email、role、assignedHotelName、salary、staffId），并用 msg.json(member) 把每个对象嵌进页面 JSON 供编辑弹窗回填；ViewServlet.staffDashboard 在员工列表里按邮箱找到当前登录人，检查 role 是否包含 receptionist（忽略大小写）才允许看所属酒店订单，并用 assignedHotelId 查酒店名；
// ② REST：StaffServlet（GET /api/staff、/hotel/{hotelId}、/{id}，POST、PUT、DELETE）把 StaffDTO 序列化成 JSON，也把请求体 JSON 反序列化成 StaffDTO 交给 StaffService.createStaff/updateStaff；③ 浏览器脚本 admin-dashboard.js 提交表单时发送 firstName、lastName、email、role、salary、assignedHotelId。
// 权限：/api/staff 相关路径在 AuthorizationRules 里只允许 ADMIN 角色，所以员工管理接口只有管理员能调。
// 注意区分两个“角色”：StaffDTO.role 是岗位名称（如 Receptionist、Housekeeper，自由文本 varchar(50)），只影响前台工作台能不能办理入住；能不能访问 /api/staff 看的是 users.role 里的 ADMIN/STAFF 枚举。
// 对照版本：backend/ 的 Spring 版也有同名 StaffDTO，字段一致。
public class StaffDTO {

    // 员工主键，对应 staff.staff_id（自增）；查询时填入。admin-dashboard.jsp 的编辑/删除按钮用 data-entity-id=${member.staffId}，对应 PUT/DELETE /api/staff/{id} 的路径参数。
    private Long staffId;
    // 名字，对应 staff.first_name（varchar(50) NOT NULL）；表格用 msg.name(member.firstName, member.lastName) 按语言拼显示名。
    private String firstName;
    // 姓氏，对应 staff.last_name（varchar(50) NOT NULL）；与 firstName 一起显示，并随新增员工流程写入 users 表作为登录账号姓名。
    private String lastName;
    // 员工邮箱，对应 staff.email（varchar(100) NOT NULL，唯一索引）；也是员工登录账号在 users 表里的邮箱，两张表靠 email 对应、没有外键。
    // 新增员工时 StaffService 会同时检查 staff 和 users 两张表有没有同邮箱，重复抛 400；新增后该邮箱可用初始密码 staff123 登录。
    private String email;
    // 岗位名称，对应 staff.role（varchar(50) NOT NULL，如 Receptionist、Housekeeper）；注意这不是系统权限角色，系统权限角色在 users.role。
    // ViewServlet.staffDashboard 只允许 role 含 receptionist 的员工进前台面板办理入住退房，其他岗位的 STAFF 账号看到“无权访问”。
    private String role;
    // 薪资，对应 staff.salary（decimal(10,2) NOT NULL）；用 BigDecimal 精确表示金额，StaffService 用 setBigDecimal 写入；表格显示 ¥${member.salary}，表单提交时用 Number(...) 转成数字。
    private BigDecimal salary;
    // 所属酒店主键，对应 staff.assigned_hotel（外键 → hotels.hotel_id）；新增/修改时必填且酒店必须存在（否则 404）。
    // 前台工作台用它限定员工只能查看所属酒店的订单；admin-dashboard.js 用下拉框选择后提交这个字段。
    private Long assignedHotelId;
    // 所属酒店名，来自 JOIN hotels.hotel_name，不是 staff 表的列；表格“位置”列显示 ${msg.data(member.assignedHotelName)}，编辑弹窗也用它。
    private String assignedHotelName;

    // JavaBean 说明：下面这组 getter/setter 都是直接读写字段。Jackson 按 getter 生成 JSON 键（getStaffId → staffId、getAssignedHotelName → assignedHotelName），反序列化 POST/PUT /api/staff 时按 setter 赋值；JSP EL 的 ${member.email} 调用 getEmail()，${member.salary} 调用 getSalary()。
    // staffId 和 assignedHotelName 是查询时由数据库/Service 填的，前端新增时通常不传，Service 会以数据库自增主键和 JOIN 结果为准。
    public Long getStaffId() {
        return staffId;
    }

    public void setStaffId(Long staffId) {
        this.staffId = staffId;
    }

    public String getFirstName() {
        return firstName;
    }

    public void setFirstName(String firstName) {
        this.firstName = firstName;
    }

    public String getLastName() {
        return lastName;
    }

    public void setLastName(String lastName) {
        this.lastName = lastName;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getRole() {
        return role;
    }

    public void setRole(String role) {
        this.role = role;
    }

    public BigDecimal getSalary() {
        return salary;
    }

    public void setSalary(BigDecimal salary) {
        this.salary = salary;
    }

    public Long getAssignedHotelId() {
        return assignedHotelId;
    }

    public void setAssignedHotelId(Long assignedHotelId) {
        this.assignedHotelId = assignedHotelId;
    }

    public String getAssignedHotelName() {
        return assignedHotelName;
    }

    public void setAssignedHotelName(String assignedHotelName) {
        this.assignedHotelName = assignedHotelName;
    }
}
