# 一键启动：MariaDB -> JSP/Tomcat（默认入口）。加 -WithFrontend 可同时启动 React 对照站点
param(
    [switch]$WithFrontend
)
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $MyInvocation.MyCommand.Path
Set-Location $root

$logDir = Join-Path $root '.tmp\logs'
New-Item -ItemType Directory -Force -Path $logDir | Out-Null

function Test-Port([int]$Port) {
    return [bool](Get-NetTCPConnection -LocalPort $Port -State Listen -ErrorAction SilentlyContinue)
}

function Wait-Port([int]$Port, [int]$Seconds, [string]$Name) {
    $deadline = (Get-Date).AddSeconds($Seconds)
    while ((Get-Date) -lt $deadline) {
        if (Test-Port $Port) { return }
        Start-Sleep -Milliseconds 500
    }
    throw "$Name 启动超时（端口 $Port 未监听），请查看日志目录：$logDir"
}

function Show-Tail([string]$Path, [int]$Lines = 15) {
    if (Test-Path $Path) {
        Write-Host "--- $Path ---" -ForegroundColor DarkGray
        Get-Content $Path -Tail $Lines -ErrorAction SilentlyContinue
    }
}

function Start-Db {
    if (Test-Port 3306) {
        Write-Host '[1/2] 数据库已在运行 (3306)，跳过' -ForegroundColor Yellow
        return
    }
    $exe = Join-Path $root 'tools\mariadb-11.4.2-winx64\bin\mariadbd.exe'
    $ini = Join-Path $root 'tools\mariadb-data\my.ini'
    if (-not (Test-Path $exe)) { throw "找不到 MariaDB：$exe" }
    if (-not (Test-Path $ini)) { throw "找不到配置：$ini" }
    Start-Process -FilePath $exe `
        -ArgumentList @("--defaults-file=$ini", '--console') `
        -RedirectStandardOutput (Join-Path $logDir 'mariadb.out.log') `
        -RedirectStandardError (Join-Path $logDir 'mariadb.err.log') `
        -WindowStyle Hidden | Out-Null
    Wait-Port 3306 60 '数据库'
    Write-Host '[1/2] 数据库已启动 (3306)' -ForegroundColor Green
}

function Start-Backend {
    if (Test-Port 8081) {
        Write-Host '[2/2] JSP 站点已在运行 (8081)，跳过' -ForegroundColor Yellow
        return
    }
    $javaHome = 'C:\Program Files\Microsoft\jdk-21.0.12.101-hotspot'
    if (-not (Test-Path $javaHome)) { throw "找不到 Java 21：$javaHome" }
    $tomcat = Join-Path $root 'tools\tomcat\apache-tomcat-10.1.34'
    if (-not (Test-Path $tomcat)) { throw "找不到 Tomcat：$tomcat" }
    $war = Join-Path $root 'backend-jsp\target\ROOT.war'
    $needsBuild = -not (Test-Path $war)
    if (-not $needsBuild) {
        $warTime = (Get-Item $war).LastWriteTime
        $newer = Get-ChildItem (Join-Path $root 'backend-jsp\src') -Recurse -File |
            Where-Object { $_.LastWriteTime -gt $warTime } | Select-Object -First 1
        if ($newer) { $needsBuild = $true }
    }
    if ($needsBuild) {
        Write-Host '[2/2] 开始用 Maven 打包 JSP 站点...' -ForegroundColor Yellow
        $mvn = Join-Path $root 'tools\apache-maven-3.9.9\bin\mvn.cmd'
        if (-not (Test-Path $mvn)) { throw "找不到 Maven：$mvn" }
        $env:JAVA_HOME = $javaHome
        & $mvn -s (Join-Path $root 'tools\maven-settings.xml') -f (Join-Path $root 'backend-jsp\pom.xml') clean package -DskipTests
        if ($LASTEXITCODE -ne 0 -or -not (Test-Path $war)) { throw 'Maven 打包失败' }
    }

    $webapps = Join-Path $tomcat 'webapps'
    Remove-Item -Recurse -Force (Join-Path $webapps 'ROOT') -ErrorAction SilentlyContinue
    Remove-Item -Force (Join-Path $webapps 'ROOT.war') -ErrorAction SilentlyContinue
    Copy-Item $war (Join-Path $webapps 'ROOT.war')

    $launcher = Join-Path $logDir 'run-tomcat.cmd'
    @(
        '@echo off',
        "set `"JAVA_HOME=$javaHome`"",
        'set "CATALINA_HOME=%CD%\tools\tomcat\apache-tomcat-10.1.34"',
        'set "CATALINA_BASE=%CATALINA_HOME%"',
        'call "%CATALINA_HOME%\bin\catalina.bat" run'
    ) | Set-Content -Path $launcher -Encoding ascii
    Start-Process -FilePath 'cmd.exe' `
        -ArgumentList @('/c', "`"$launcher`"") `
        -WorkingDirectory $root `
        -RedirectStandardOutput (Join-Path $logDir 'backend.out.log') `
        -RedirectStandardError (Join-Path $logDir 'backend.err.log') `
        -WindowStyle Hidden | Out-Null
    Wait-Port 8081 180 'JSP 站点'
    Write-Host '[2/2] JSP 站点已启动 (8081, Tomcat)' -ForegroundColor Green
}

function Start-Frontend {
    if (Test-Port 5173) {
        Write-Host '[对照] React 站点已在运行 (5173)，跳过' -ForegroundColor Yellow
        return
    }
    $npm = (Get-Command npm.cmd -ErrorAction SilentlyContinue).Source
    if (-not $npm) { $npm = (Get-Command npm -ErrorAction SilentlyContinue).Source }
    if (-not $npm) { throw '找不到 npm，请确认 Node.js 已安装并在 PATH 中' }
    Start-Process -FilePath 'cmd.exe' `
        -ArgumentList @('/c', "`"$npm`" run dev") `
        -WorkingDirectory (Join-Path $root 'frontend') `
        -RedirectStandardOutput (Join-Path $logDir 'frontend.out.log') `
        -RedirectStandardError (Join-Path $logDir 'frontend.err.log') `
        -WindowStyle Hidden | Out-Null
    Wait-Port 5173 60 'React 对照站点'
    Write-Host '[对照] React 站点已启动 (5173)' -ForegroundColor Green
}

try {
    Write-Host '=== 启动 Hotel Booking（JSP 主界面） ===' -ForegroundColor Cyan
    Start-Db
    Start-Backend
    if ($WithFrontend) { Start-Frontend }
    Write-Host ''
    Write-Host '全部启动完成：' -ForegroundColor Green
    Write-Host '  主界面  http://localhost:8081'
    Write-Host '  API     http://localhost:8081/api'
    if ($WithFrontend) { Write-Host '  对照前端 http://localhost:5173（仅用于验收对照）' }
    Write-Host "  日志    $logDir"
    Write-Host ''
    Write-Host '关闭请运行 stop.cmd' -ForegroundColor DarkGray
}
catch {
    Write-Host ''
    Write-Host "启动失败：$($_.Exception.Message)" -ForegroundColor Red
    Show-Tail (Join-Path $logDir 'mariadb.err.log')
    Show-Tail (Join-Path $logDir 'backend.out.log')
    Show-Tail (Join-Path $logDir 'frontend.out.log')
    exit 1
}
