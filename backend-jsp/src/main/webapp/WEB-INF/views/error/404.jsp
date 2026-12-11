<%@ page contentType="text/html;charset=UTF-8" language="java" isErrorPage="true" %>
<!DOCTYPE html>
<html lang="zh-CN">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1.0">
    <title>404 · 页面不存在</title>
    <style>
        :root { --green: #263D35; --gold: #B49A72; --cream: #F3EFE6; }
        * { box-sizing: border-box; }
        body { margin: 0; min-height: 100vh; display: grid; place-items: center; background: var(--cream); color: #393832; font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", "Microsoft YaHei", sans-serif; }
        .card { width: min(460px, 92vw); text-align: center; background: #fff; border-radius: 24px; padding: 40px 32px; box-shadow: 0 24px 60px rgba(38,61,53,.12); }
        .code { font-family: Georgia, serif; font-size: 64px; color: var(--green); line-height: 1; }
        .gold { color: var(--gold); }
        p { color: #8a857c; font-size: 14px; margin: 16px 0 24px; }
        a { display: inline-block; padding: 10px 22px; border-radius: 999px; background: var(--green); color: #fff; text-decoration: none; font-size: 14px; }
    </style>
</head>
<body>
<div class="card">
    <div class="code">4<span class="gold">0</span>4</div>
    <p>你访问的页面不存在，或已被移动。</p>
    <a href="${pageContext.request.contextPath}/home">返回首页</a>
    <div style="margin-top:14px;font-size:12px;"><a href="${pageContext.request.contextPath}/status" style="background:none;color:#806645;padding:0;">查看服务状态</a></div>
</div>
</body>
</html>
