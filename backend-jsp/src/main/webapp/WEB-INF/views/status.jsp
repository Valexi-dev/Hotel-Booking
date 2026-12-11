<%@ page contentType="text/html;charset=UTF-8" language="java" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<!DOCTYPE html>
<html lang="zh-CN">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1.0">
    <title>${appStatus.appName} · 服务状态</title>
    <style>
        :root { --green: #263D35; --gold: #B49A72; --cream: #F3EFE6; --text: #393832; }
        * { box-sizing: border-box; }
        body { margin: 0; min-height: 100vh; display: grid; place-items: center; background: var(--cream); color: var(--text); font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", "Microsoft YaHei", sans-serif; }
        .card { width: min(520px, 92vw); background: #fff; border-radius: 24px; padding: 36px; box-shadow: 0 24px 60px rgba(38,61,53,.12); }
        .brand { display: flex; align-items: center; gap: 12px; margin-bottom: 28px; }
        .mark { width: 44px; height: 44px; border-radius: 12px; background: var(--green); position: relative; }
        .mark::before { content: ""; position: absolute; left: 11px; right: 11px; bottom: 11px; top: 17px; border: 2px solid var(--gold); border-bottom: none; border-radius: 22px 22px 0 0; }
        h1 { margin: 0; font-family: Georgia, "Songti SC", serif; font-size: 24px; color: var(--green); }
        .sub { color: #8a857c; font-size: 12px; margin-top: 4px; }
        dl { display: grid; grid-template-columns: 110px 1fr; gap: 12px 16px; margin: 0; font-size: 14px; }
        dt { color: #8a857c; }
        dd { margin: 0; font-weight: 600; }
        .badge { display: inline-block; padding: 3px 10px; border-radius: 999px; font-size: 12px; }
        .up { background: #e7f1ec; color: #1f6b4f; }
        .down { background: #fbe9e7; color: #b23b2e; }
        .footer { margin-top: 28px; padding-top: 18px; border-top: 1px solid #eee8dc; font-size: 12px; color: #a39c90; }
        code { background: #f5f1e8; padding: 2px 6px; border-radius: 6px; font-size: 12px; }
    </style>
</head>
<body>
<div class="card">
    <div class="brand">
        <div class="mark"></div>
        <div>
            <h1>${appStatus.appName}</h1>
            <div class="sub">JSP · Servlet · JavaBean · JDBC</div>
        </div>
    </div>

    <dl>
        <dt>应用版本</dt>
        <dd>${appStatus.version}</dd>
        <dt>启动时间</dt>
        <dd>${appStatus.startTime}</dd>
        <dt>数据库</dt>
        <dd>
            <c:choose>
                <c:when test="${dbStatus eq 'UP'}"><span class="badge up">UP</span></c:when>
                <c:otherwise><span class="badge down">DOWN</span></c:otherwise>
            </c:choose>
        </dd>
        <dt>健康检查</dt>
        <dd><code>GET /api/health</code></dd>
    </dl>

    <div class="footer">此页面由 JSP 服务端渲染，数据来自 JavaBean 与 JDBC 连接检查。</div>
</div>
</body>
</html>
