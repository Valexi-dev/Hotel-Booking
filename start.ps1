# 一键启动：MariaDB -> 后端 Spring Boot -> 前端 Vite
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
        Write-Host '[1/3] 数据库已在运行 (3306)，跳过' -ForegroundColor Yellow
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
    Write-Host '[1/3] 数据库已启动 (3306)' -ForegroundColor Green
}

function Start-Backend {
    if (Test-Port 8080) {
        Write-Host '[2/3] 后端已在运行 (8080)，跳过' -ForegroundColor Yellow
        return
    }
    $jar = Join-Path $root 'backend\target\resort-management-0.0.1-SNAPSHOT.jar'
    if (-not (Test-Path $jar)) {
        Write-Host '[2/3] 未找到 JAR，开始用 Maven 打包...' -ForegroundColor Yellow
        $mvn = Join-Path $root 'tools\apache-maven-3.9.9\bin\mvn.cmd'
        if (-not (Test-Path $mvn)) { throw "找不到 Maven：$mvn" }
        & $mvn -s (Join-Path $root 'tools\maven-settings.xml') -f (Join-Path $root 'backend\pom.xml') clean package -DskipTests
        if ($LASTEXITCODE -ne 0 -or -not (Test-Path $jar)) { throw 'Maven 打包失败' }
    }
    Start-Process -FilePath 'java' `
        -ArgumentList @('-jar', $jar) `
        -WorkingDirectory $root `
        -RedirectStandardOutput (Join-Path $logDir 'backend.out.log') `
        -RedirectStandardError (Join-Path $logDir 'backend.err.log') `
        -WindowStyle Hidden | Out-Null
    Wait-Port 8080 120 '后端'
    Write-Host '[2/3] 后端已启动 (8080)' -ForegroundColor Green
}

function Start-Frontend {
    if (Test-Port 5173) {
        Write-Host '[3/3] 前端已在运行 (5173)，跳过' -ForegroundColor Yellow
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
    Wait-Port 5173 60 '前端'
    Write-Host '[3/3] 前端已启动 (5173)' -ForegroundColor Green
}

try {
    Write-Host '=== 启动 Hotel Booking ===' -ForegroundColor Cyan
    Start-Db
    Start-Backend
    Start-Frontend
    Write-Host ''
    Write-Host '全部启动完成：' -ForegroundColor Green
    Write-Host '  前端  http://localhost:5173'
    Write-Host '  后端  http://localhost:8080/api'
    Write-Host "  日志  $logDir"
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
