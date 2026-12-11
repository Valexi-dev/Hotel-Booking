# 新旧后端契约对照测试
# 用法：先启动旧 Spring Boot 后端（8080）与新 JSP 后端（8081），再运行本脚本。
param(
    [string]$OldBase = 'http://localhost:8080',
    [string]$NewBase = 'http://localhost:8081'
)

$ErrorActionPreference = 'Stop'

function Get-Token([string]$Base, [string]$Email, [string]$Password) {
    $response = Invoke-WebRequest -Method POST -Uri "$Base/api/auth/login" `
        -ContentType 'application/json' `
        -Body (@{ email = $Email; password = $Password } | ConvertTo-Json) `
        -SkipHttpErrorCheck
    return ($response.Content | ConvertFrom-Json).accessToken
}

function Invoke-Api([string]$Base, [string]$Path, [string]$Token) {
    $headers = @{}
    if ($Token) { $headers['Authorization'] = "Bearer $Token" }
    return Invoke-WebRequest -Uri "$Base$Path" -Headers $headers -SkipHttpErrorCheck
}

function ConvertTo-Canonical($Node) {
    if ($null -eq $Node) { return $null }
    if ($Node -is [System.Management.Automation.PSCustomObject]) {
        $ordered = [ordered]@{}
        foreach ($property in ($Node.PSObject.Properties | Sort-Object Name)) {
            $ordered[$property.Name] = ConvertTo-Canonical $property.Value
        }
        return $ordered
    }
    if ($Node -is [System.Collections.IEnumerable] -and $Node -isnot [string]) {
        $items = @()
        foreach ($item in $Node) { $items += ,(ConvertTo-Canonical $item) }
        # String-only arrays (amenities) are sets, so order is not part of the contract.
        if ($items.Count -gt 0 -and ($items | Where-Object { $_ -isnot [string] }).Count -eq 0) {
            return @($items | Sort-Object)
        }
        return $items
    }
    return $Node
}

function Normalize([string]$Text) {
    if ($null -eq $Text) { return '' }
    $trimmed = $Text.Trim()
    if ($trimmed.StartsWith('{') -or $trimmed.StartsWith('[')) {
        try {
            return ConvertTo-Canonical ($trimmed | ConvertFrom-Json) | ConvertTo-Json -Depth 30 -Compress
        } catch {
            # fall through to raw comparison
        }
    }
    return ($Text -replace 'http://localhost:\d+', '{backend}').Trim()
}

try {
    $customer = Get-Token $NewBase 'customer@luxury.com' 'customer123'
    $admin = Get-Token $NewBase 'admin@luxury.com' 'admin123'

    $cases = @(
        @{ Name = 'GET /api/hotels'; Path = '/api/hotels'; Token = $null },
        @{ Name = 'GET /api/hotels/1'; Path = '/api/hotels/1'; Token = $null },
        @{ Name = 'GET /api/hotels/1/rooms'; Path = '/api/hotels/1/rooms'; Token = $null },
        @{ Name = 'GET /api/hotels/1/available-rooms'; Path = '/api/hotels/1/available-rooms'; Token = $null },
        @{ Name = 'GET /api/rooms'; Path = '/api/rooms'; Token = $null },
        @{ Name = 'GET /api/rooms/1'; Path = '/api/rooms/1'; Token = $null },
        @{ Name = 'GET /api/reviews/hotel/1'; Path = '/api/reviews/hotel/1'; Token = $null },
        @{ Name = 'GET /api/bookings/check'; Path = '/api/bookings/check?roomId=2&checkIn=2027-06-01&checkOut=2027-06-03'; Token = $null },
        @{ Name = 'GET /api/users/profile'; Path = '/api/users/profile'; Token = $customer },
        @{ Name = 'GET /api/bookings/1'; Path = '/api/bookings/1'; Token = $customer },
        @{ Name = 'GET /api/bookings/my'; Path = '/api/bookings/my'; Token = $customer },
        @{ Name = 'GET /api/payments/booking/1'; Path = '/api/payments/booking/1'; Token = $customer },
        @{ Name = 'GET /api/favorites'; Path = '/api/favorites'; Token = $customer },
        @{ Name = 'GET /api/notifications/user/3'; Path = '/api/notifications/user/3'; Token = $customer },
        @{ Name = 'GET /api/promotions/verify/WELCOME10'; Path = '/api/promotions/verify/WELCOME10'; Token = $customer },
        @{ Name = 'GET /api/users'; Path = '/api/users'; Token = $admin },
        @{ Name = 'GET /api/bookings'; Path = '/api/bookings'; Token = $admin },
        @{ Name = 'GET /api/payments'; Path = '/api/payments'; Token = $admin },
        @{ Name = 'GET /api/promotions'; Path = '/api/promotions'; Token = $admin },
        @{ Name = 'GET /api/staff'; Path = '/api/staff'; Token = $admin },
        @{ Name = 'GET /api/staff/hotel/1'; Path = '/api/staff/hotel/1'; Token = $admin },
        @{ Name = 'GET /api/analytics/dashboard'; Path = '/api/analytics/dashboard'; Token = $admin }
    )

    $passed = 0
    $failed = 0
    foreach ($case in $cases) {
        $old = Invoke-Api $OldBase $case.Path $case.Token
        $new = Invoke-Api $NewBase $case.Path $case.Token
        $oldBody = Normalize $old.Content
        $newBody = Normalize $new.Content
        $ok = ([int]$old.StatusCode -eq [int]$new.StatusCode) -and ($oldBody -eq $newBody)
        if ($ok) {
            $passed++
            Write-Host "[PASS] $($case.Name)" -ForegroundColor Green
        } else {
            $failed++
            Write-Host "[FAIL] $($case.Name)" -ForegroundColor Red
            Write-Host "  OLD [$($old.StatusCode)] $oldBody"
            Write-Host "  NEW [$($new.StatusCode)] $newBody"
        }
    }

    Write-Host ''
    Write-Host "TOTAL=$($passed + $failed) PASSED=$passed FAILED=$failed"
    if ($failed -gt 0) { exit 1 }
}
catch {
    Write-Host "契约测试失败：$($_.Exception.Message)" -ForegroundColor Red
    Write-Host '请确认旧后端（8080）与新后端（8081）均已启动。'
    exit 1
}
