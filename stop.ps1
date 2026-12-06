# 一键关闭：前端 -> 后端 -> MariaDB
$ErrorActionPreference = 'Continue'
$root = Split-Path -Parent $MyInvocation.MyCommand.Path
Set-Location $root

function Test-Port([int]$Port) {
    return [bool](Get-NetTCPConnection -LocalPort $Port -State Listen -ErrorAction SilentlyContinue)
}

$stopped = 0

# 前端：匹配本项目的 vite 及其 npm 父进程
$vite = Get-CimInstance Win32_Process -Filter "Name='node.exe'" |
    Where-Object { $_.CommandLine -like "*$root*" -and $_.CommandLine -like '*vite*' }
$nodeTargets = @()
foreach ($v in $vite) {
    $nodeTargets += $v
    $parent = Get-CimInstance Win32_Process -Filter "ProcessId=$($v.ParentProcessId)" -ErrorAction SilentlyContinue
    if ($parent -and $parent.Name -eq 'node.exe' -and $parent.CommandLine -like '*npm-cli.js run dev*') {
        $nodeTargets += $parent
    }
}
foreach ($n in ($nodeTargets | Sort-Object ProcessId -Unique)) {
    Write-Host "关闭前端 PID=$($n.ProcessId)" -ForegroundColor Yellow
    Stop-Process -Id $n.ProcessId -Force -ErrorAction SilentlyContinue
    $stopped++
}

# 后端：匹配本项目 JAR
$java = Get-CimInstance Win32_Process -Filter "Name='java.exe'" |
    Where-Object { $_.CommandLine -like '*resort-management-0.0.1-SNAPSHOT.jar*' }
foreach ($j in $java) {
    Write-Host "关闭后端 PID=$($j.ProcessId)" -ForegroundColor Yellow
    Stop-Process -Id $j.ProcessId -Force -ErrorAction SilentlyContinue
    $stopped++
}

# 数据库：优先正常 shutdown，失败再结束进程
if (Test-Port 3306) {
    $props = Get-Content (Join-Path $root 'backend\src\main\resources\application.properties') -ErrorAction SilentlyContinue
    $line = $props | Where-Object { $_ -match '^\s*spring\.datasource\.password\s*=' } | Select-Object -First 1
    $pwd = if ($line) { ($line -replace '^[^=]*=', '').Trim() } else { '' }
    $admin = Join-Path $root 'tools\mariadb-11.4.2-winx64\bin\mariadb-admin.exe'
    if (Test-Path $admin) {
        $env:MYSQL_PWD = $pwd
        & $admin -uroot --protocol=tcp -P3306 shutdown 2>$null
        Remove-Item Env:\MYSQL_PWD -ErrorAction SilentlyContinue
    }
    Start-Sleep -Seconds 3
    if (Test-Port 3306) {
        $db = Get-CimInstance Win32_Process -Filter "Name='mariadbd.exe'" |
            Where-Object { $_.CommandLine -like "*$root*" }
        foreach ($d in $db) {
            Write-Host "强制关闭数据库 PID=$($d.ProcessId)" -ForegroundColor Yellow
            Stop-Process -Id $d.ProcessId -Force -ErrorAction SilentlyContinue
            $stopped++
        }
        Start-Sleep -Seconds 2
    } else {
        Write-Host '数据库已正常关闭 (3306)' -ForegroundColor Yellow
        $stopped++
    }
}

if ($stopped -eq 0) {
    Write-Host '没有发现运行中的服务' -ForegroundColor DarkGray
} else {
    Write-Host ''
    foreach ($p in 3306, 8080, 5173) {
        $state = if (Test-Port $p) { '仍在监听' } else { '已释放' }
        Write-Host "端口 $p : $state"
    }
}
