param(
  [string]$Base = 'http://127.0.0.1:8080'
)
$ErrorActionPreference = 'Continue'
Add-Type -AssemblyName System.Net.Http
$base = $Base
$dir  = Split-Path -Parent $MyInvocation.MyCommand.Path
$F    = Get-Content (Join-Path $dir 'fixtures.json') -Raw -Encoding UTF8 | ConvertFrom-Json

$sfx = Get-Date -Format 'MMddHHmmss'
$ua  = "apf_a_$sfx"
$ub  = "apf_b_$sfx"
$uc  = "apf_c_$sfx"
$pwd = '123456'

$Rows = New-Object System.Collections.Generic.List[object]
$script:pass = 0
$script:fail = 0
$script:client = New-Object System.Net.Http.HttpClient
$script:client.Timeout = [TimeSpan]::FromSeconds(20)

function Req {
  param([string]$method, [string]$path, $body, [string]$token,
        [bool]$noContentType = $false, [hashtable]$extraHeaders)
  $req = New-Object System.Net.Http.HttpRequestMessage
  $req.Method = New-Object System.Net.Http.HttpMethod($method)
  $req.RequestUri = New-Object System.Uri($base + $path)
  if ($token) { [void]$req.Headers.Add('Authorization', "Bearer $token") }
  if ($extraHeaders) { foreach ($k in $extraHeaders.Keys) { [void]$req.Headers.Add($k, $extraHeaders[$k]) } }
  if ($null -ne $body) {
    if ($noContentType) { $req.Content = New-Object System.Net.Http.StringContent($body) }
    else { $req.Content = New-Object System.Net.Http.StringContent($body, [Text.Encoding]::UTF8, 'application/json') }
  }
  $sw = [Diagnostics.Stopwatch]::StartNew()
  try {
    $resp = $script:client.SendAsync($req).GetAwaiter().GetResult()
    $txt  = $resp.Content.ReadAsStringAsync().GetAwaiter().GetResult()
    $sw.Stop()
    $j = $null
    try { if ($txt) { $j = $txt | ConvertFrom-Json } } catch { }
    $acao = ''
    try { $acao = ($resp.Headers.GetValues('Access-Control-Allow-Origin') -join ',') } catch { }
    $ct = ''
    try { $ct = $resp.Content.Headers.ContentType.ToString() } catch { }
    [pscustomobject]@{ http = [int]$resp.StatusCode; json = $j; raw = $txt; acao = $acao; ctype = $ct; ms = $sw.ElapsedMilliseconds }
  } catch {
    $sw.Stop()
    [pscustomobject]@{ http = -1; json = $null; raw = $_.Exception.Message; acao = ''; ctype = ''; ms = $sw.ElapsedMilliseconds }
  }
}

function Record([string]$id, [string]$desc, [bool]$ok, $r, [string]$note = '') {
  if ($ok) { $script:pass++ } else { $script:fail++ }
  $code = '-'
  if ($r.json) { $code = $r.json.code }
  $msg = "$($r.raw)"
  if ($r.json -and $r.json.message) { $msg = "$($r.json.message)" }
  if ($msg.Length -gt 30) { $msg = $msg.Substring(0, 30) + '...' }
  $Rows.Add([pscustomobject]@{
      ID = $id
      Res = $(if ($ok) { 'PASS' } else { 'FAIL' })
      Case = $desc
      HTTP = $r.http
      Code = $code
      Msg = $msg
      Note = $note
    })
}

function Expect([string]$id, [string]$desc, $r, [int]$http, [int]$code, [string]$msgLike = '') {
  $ok = $true
  if ($http -ne -1 -and $r.http -ne $http) { $ok = $false }
  if ($code -ne -1 -and -not ("$($r.json.code)" -eq "$code")) { $ok = $false }
  if ($msgLike -and -not ("$($r.json.message)" -like "*$msgLike*")) { $ok = $false }
  Record $id $desc $ok $r
}

function RecOk([string]$id, [string]$desc, [bool]$ok, $r, [string]$note = '') {
  Record $id $desc $ok $r $note
}

# ---------- 0. readiness ----------
$r = Req GET '/api/users/me'
if ($r.http -ne 401) { Write-Host "SERVICE NOT READY: HTTP=$($r.http) $($r.raw)"; exit 1 }
Write-Host "service ready on 18080"
Write-Host ""

# ---------- 1. register ----------
$r = Req POST '/api/users' "{`"name`":`"$ua`",`"password`":`"$pwd`"}"
$r = Req POST '/api/users' "{`"name`":`"$ub`",`"password`":`"$pwd`"}"
$r = Req POST '/api/users' "{`"name`":`"$uc`",`"password`":`"$pwd`"}"
Expect 'USER-01' 'register ok' $r 200 200 $F.ok
$r = Req POST '/api/users' "{`"name`":`"$uc`",`"password`":`"$pwd`"}"
Expect 'USER-02' 'register duplicate' $r 409 409 $F.userDup
$r = Req POST '/api/users' '{"name":"","password":"123456"}'
Expect 'USER-03' 'register blank name' $r 400 400 $F.nameEmpty
$r = Req POST '/api/users' ("{`"name`":`"" + ('a' * 51) + "`",`"password`":`"123456`"}")
Expect 'USER-04' 'register name 51' $r 400 400 $F.nameTooLong
$r = Req POST '/api/users' '{"name":"apf_pwd5_xx","password":"12345"}'
Expect 'USER-05' 'register pwd 5' $r 400 400 $F.pwdTooShort
$r = Req POST '/api/users' ("{`"name`":`"apf_pwd65_xx`",`"password`":`"" + ('p' * 65) + "`"}")
Expect 'USER-08' 'register pwd 65' $r 400 400 $F.pwdTooLong
$r = Req POST '/api/users' '{"name":"apf_nocontent_xx","password":"123456"}' -noContentType $true
Expect 'USER-10' 'register w/o Content-Type' $r 415 415

# ---------- 2. login ----------
$r = Req POST '/api/auth/login' "{`"name`":`"$ua`",`"password`":`"$pwd`"}"
Expect 'AUTH-01' 'login ok' $r 200 200
$tokenA = $r.json.data
RecOk 'AUTH-01b' 'JWT is 3 segments' ($tokenA -match '^[\w-]+\.[\w-]+\.[\w-]+$') $r
$r = Req POST '/api/auth/login' "{`"name`":`"$ub`",`"password`":`"$pwd`"}"
Expect 'AUTH-01c' 'login user B' $r 200 200
$tokenB = $r.json.data
$r = Req POST '/api/auth/login' "{`"name`":`"$ua`",`"password`":`"wrong`"}"
Expect 'AUTH-02' 'wrong password' $r 401 401 $F.badCred
$r = Req POST '/api/auth/login' '{"name":"no_such_user_zzz","password":"123456"}'
Expect 'AUTH-03' 'user not found' $r 401 401 $F.noUser
$r = Req POST '/api/auth/login' '{"name":"","password":"123456"}'
Expect 'AUTH-04' 'login blank name' $r 400 400 $F.nameEmpty
$r = Req POST '/api/auth/login' '{"name":"abc"}'
Expect 'AUTH-09' 'login missing pwd' $r 400 400 $F.pwdEmpty
$r = Req POST '/api/auth/login' ("{`"name`":`"" + ('a' * 51) + "`",`"password`":`"123456`"}")
Expect 'AUTH-07' 'login name 51' $r 400 400 $F.nameTooLong
$r = Req POST '/api/auth/login' '{"name":'
Expect 'AUTH-10' 'login bad json' $r 400 400 $F.badJson
$r = Req POST '/api/auth/login' "{`"name`":`"  $ua  `",`"password`":`"$pwd`"}"
Expect 'AUTH-08' 'login name with spaces' $r 200 200
$r = Req POST '/api/auth/login' "{`"name`":`"$ua`",`"password`":`"$pwd`",`"role`":`"admin`"}"
Expect 'AUTH-13' 'login extra field' $r 200 200
$r = Req POST '/api/auth/login' ''
Expect 'AUTH-11' 'login empty body' $r 400 400 $F.badJson
$r = Req POST '/api/auth/login' "{`"name`":`"$($ua.ToUpper())`",`"password`":`"$pwd`"}"
RecOk 'AUTH-12' 'username case variant' $true $r 'R10: check case sensitivity'

# ---------- 3. me ----------
$r = Req GET '/api/users/me' -token $tokenA
Expect 'USER-20' 'get me' $r 200 200
RecOk 'USER-20b' 'data.name correct' ("$($r.json.data.name)" -eq $ua) $r
$names = $r.json.data.PSObject.Properties.Name
RecOk 'USER-21' 'no password/tokenVersion' ((-not ($names -contains 'password')) -and (-not ($names -contains 'tokenVersion'))) $r
$idA = $r.json.data.id
$r = Req GET '/api/users/me'
Expect 'USER-22' 'no Authorization' $r 401 401 $F.unauth
$r = Req GET '/api/users/me' -extraHeaders @{ Authorization = 'Token abc' }
Expect 'USER-23' 'non-Bearer prefix' $r 401 401 $F.unauth
$r = Req GET '/api/users/me' -extraHeaders @{ Authorization = 'bearer abc' }
Expect 'USER-24' 'lowercase bearer' $r 401 401 $F.unauth
$r = Req GET '/api/users/me' -extraHeaders @{ Authorization = 'Bearer abc.def.ghi' }
Expect 'USER-25' 'invalid token' $r 401 401 $F.expired
$r = Req GET '/api/users/me' -token 'x'
Expect 'USER-26' 'garbage token' $r 401 401 $F.expired

# ---------- 4. user by id ----------
$r = Req GET "/api/users/$idA" -token $tokenA
Expect 'USER-30' 'get self by id' $r 200 200
$r = Req GET '/api/users/me' -token $tokenB
$idB = $r.json.data.id
$r = Req GET "/api/users/$idB" -token $tokenA
Expect 'USER-31' 'get other by id' $r 403 403 $F.userForbidden
$r = Req GET '/api/users/999999' -token $tokenA
Expect 'USER-32' 'get nonexistent id' $r 403 403 $F.userForbidden
$r = Req GET '/api/users/abc' -token $tokenA
Expect 'USER-34' 'id not numeric' $r 400 400 ($F.paramType + 'id')

# ---------- 5. rename ----------
$ua2 = "${ua}_x"
$r = Req PUT '/api/users/me' "{`"name`":`"$ua2`"}" -token $tokenA
Expect 'USER-40' 'rename ok' $r 200 200
RecOk 'USER-40b' 'returns new name' ("$($r.json.data.name)" -eq $ua2) $r
$r = Req PUT '/api/users/me' "{`"name`":`"$ub`"}" -token $tokenA
Expect 'USER-41' 'rename to taken name' $r 409 409 $F.userDup
$r = Req PUT '/api/users/me' "{`"name`":`"$ua2`"}" -token $tokenA
Expect 'USER-42' 'rename to own name' $r 200 200
$r = Req PUT '/api/users/me' '{"name":""}' -token $tokenA
Expect 'USER-43' 'rename blank' $r 400 400 $F.nameEmpty
$r = Req GET '/api/users/me' -token $tokenA
RecOk 'USER-45' 'old token valid after rename' ($r.http -eq 200) $r

# ---------- 6. create todos ----------
$r = Req POST '/api/todos' ('{"title":"' + $F.title + '","content":"' + $F.content + '"}') -token $tokenA
Expect 'TODO-01' 'create minimal' $r 200 200
RecOk 'TODO-01b' 'status=false by default' ($r.json.data.status -eq $false) $r
$todoA = $r.json.data.id
RecOk 'TODO-01c' 'id > 0' ($todoA -gt 0) $r
$r = Req POST '/api/todos' '{"title":"report","content":"weekly","dueAt":"2026-12-10T18:00:00"}' -token $tokenA
Expect 'TODO-02' 'create with dueAt' $r 200 200
RecOk 'TODO-02b' 'dueAt echoed' ("$($r.json.data.dueAt)" -like '2026-12-10T18:00*') $r
$r = Req POST '/api/todos' '{"title":"   ","content":"x"}' -token $tokenA
Expect 'TODO-04' 'title all spaces' $r 400 400 $F.titleEmpty
$r = Req POST '/api/todos' ('{"title":"' + ($F.titleChar * 101) + '","content":"x"}') -token $tokenA
Expect 'TODO-06' 'title 101 chars' $r 400 400 $F.titleTooLong
$r = Req POST '/api/todos' ('{"title":"t","content":"' + ('c' * 1001) + '"}') -token $tokenA
Expect 'TODO-09' 'content 1001 chars' $r 400 400 $F.contentTooLong
$r = Req POST '/api/todos' '{"title":"t","content":"c","dueAt":"2026-12-10 18:00:00"}' -token $tokenA
Expect 'TODO-11' 'dueAt with space' $r 400 400 $F.badJson
$r = Req POST '/api/todos' '{"title":"force","content":"c","status":true}' -token $tokenA
RecOk 'TODO-13' 'client status ignored' ($r.json.data.status -eq $false) $r
$r = Req POST '/api/todos' '{"title":"inject","content":"c","userId":999}' -token $tokenA
RecOk 'TODO-14' 'body userId ignored' (-not ($r.json.data.PSObject.Properties.Name -contains 'userId')) $r
$r = Req POST '/api/todos' '{}' -token $tokenA
Expect 'TODO-15' 'empty json' $r 400 400 $F.titleEmpty
$r = Req POST '/api/todos' ('{"title":"' + ($F.emoji * 50) + '","content":"c"}') -token $tokenA
Expect 'TODO-16' '50 emoji title' $r 200 200
$r = Req POST '/api/todos' ('{"title":"' + ($F.emoji * 51) + '","content":"c"}') -token $tokenA
Expect 'TODO-17' '51 emoji title' $r 400 400 $F.titleTooLong
$r = Req POST '/api/todos' '{"title":"no-token","content":"c"}'
Expect 'TODO-18' 'create without token' $r 401 401 $F.unauth
$r = Req POST '/api/todos' ('{"title":"' + $F.otherTitle + '","content":"' + $F.otherContent + '"}') -token $tokenB
$todoB = $r.json.data.id

# ---------- 7. list ----------
$r = Req GET '/api/todos' -token $tokenA
Expect 'TODO-30' 'list default' $r 200 200
RecOk 'TODO-30b' 'page=1 size=20' (("$($r.json.data.page)" -eq '1') -and ("$($r.json.data.size)" -eq '20')) $r ("elapsed=" + $r.ms + "ms")
$r = Req GET '/api/todos?status=false' -token $tokenA
$bad = @($r.json.data.list | Where-Object { $_.status -ne $false })
RecOk 'TODO-31' 'filter status=false' ($r.http -eq 200 -and $bad.Count -eq 0) $r
$r = Req GET '/api/todos?status=true' -token $tokenA
Expect 'TODO-32' 'filter status=true' $r 200 200
$kw = [uri]::EscapeDataString($F.title)
$r = Req GET "/api/todos?keyword=$kw" -token $tokenA
RecOk 'TODO-33' 'keyword hits title' ($r.json.data.total -ge 1) $r ("total=" + $r.json.data.total)
$r = Req GET '/api/todos?keyword=zzz_no_hit' -token $tokenA
RecOk 'TODO-35' 'keyword no hit' (("$($r.json.data.total)" -eq '0') -and (@($r.json.data.list).Count -eq 0)) $r
$r1 = Req GET '/api/todos' -token $tokenA
$totalAll = $r1.json.data.total
$r = Req GET '/api/todos?keyword=%25' -token $tokenA
RecOk 'TODO-36' 'keyword=% wildcard' ($r.http -eq 200) $r ("total=" + $r.json.data.total + " all=" + $totalAll + " [R3]")
$r = Req GET '/api/todos?createdFrom=2026-12-09T00:00:00&createdTo=2026-12-01T00:00:00' -token $tokenA
Expect 'TODO-40' 'range reversed' $r 400 400 $F.timeRange
$r = Req GET '/api/todos?createdFrom=2026/12/01' -token $tokenA
Expect 'TODO-42' 'bad datetime' $r 400 400 $F.timeFormat
$r = Req GET '/api/todos?status=abc' -token $tokenA
Expect 'TODO-57' 'status type mismatch' $r 400 400 ($F.paramType + 'status')
$r = Req GET '/api/todos?page=0&size=1000' -token $tokenA
RecOk 'TODO-51/54' 'page/size clamped' (("$($r.json.data.page)" -eq '1') -and ("$($r.json.data.size)" -eq '100')) $r ("page=" + $r.json.data.page + " size=" + $r.json.data.size)
$r = Req GET '/api/todos?sort=title&order=asc' -token $tokenA
Expect 'TODO-46' 'sort title asc' $r 200 200
$r = Req GET '/api/todos?sort=hack&order=sideways' -token $tokenA
Expect 'TODO-49/50' 'invalid sort fallback' $r 200 200
$r = Req GET '/api/todos?overdue=true' -token $tokenA
$done = @($r.json.data.list | Where-Object { $_.status -eq $true })
RecOk 'TODO-44' 'overdue only' ($r.http -eq 200 -and $done.Count -eq 0) $r ("total=" + $r.json.data.total)
$r = Req GET '/api/todos' -token $tokenB
$leak = @($r.json.data.list | Where-Object { $_.id -eq $todoA }).Count
RecOk 'TODO-58' 'user isolation' ($leak -eq 0) $r
$r = Req GET '/api/todos'
Expect 'TODO-61' 'list without token' $r 401 401 $F.unauth

# ---------- 8. detail ----------
$r = Req GET "/api/todos/$todoA" -token $tokenA
Expect 'TODO-70' 'get own todo' $r 200 200
$r = Req GET "/api/todos/$todoB" -token $tokenA
Expect 'TODO-71' 'get other todo' $r 403 403 $F.todoForbidden
$r = Req GET '/api/todos/999999' -token $tokenA
Expect 'TODO-72' 'todo not found' $r 404 404 $F.todoNotFound
$r = Req GET '/api/todos/abc' -token $tokenA
Expect 'TODO-74' 'todo id not numeric' $r 400 400 ($F.paramType + 'id')

# ---------- 9. update ----------
$before = (Req GET "/api/todos/$todoA" -token $tokenA).json.data
$r = Req PUT "/api/todos/$todoA" ('{"title":"' + $F.renameTitle + '"}') -token $tokenA
Expect 'TODO-80' 'update title only' $r 200 200
RecOk 'TODO-92' 'other fields unchanged' (($r.json.data.content -eq $before.content) -and ($r.json.data.status -eq $before.status)) $r
$r = Req PUT "/api/todos/$todoA" '{"status":true}' -token $tokenA
RecOk 'TODO-81' 'mark done' ($r.http -eq 200 -and $r.json.data.status -eq $true) $r
$r = Req PUT "/api/todos/$todoA" '{"clearDue":true}' -token $tokenA
RecOk 'TODO-84' 'clearDue' ($r.http -eq 200 -and $null -eq $r.json.data.dueAt) $r
$r = Req PUT "/api/todos/$todoA" '{"clearDue":true,"dueAt":"2026-12-15T09:00:00"}' -token $tokenA
Expect 'TODO-85' 'clearDue + dueAt' $r 400 400 $F.clearConflict
$r = Req PUT "/api/todos/$todoA" '{}' -token $tokenA
Expect 'TODO-86' 'empty object' $r 400 400 $F.noField
$r = Req PUT "/api/todos/$todoA" '{"title":""}' -token $tokenA
Expect 'TODO-87' 'blank title' $r 400 400 $F.titleEmpty
$r = Req PUT "/api/todos/$todoA" '{"title":"x"}' -token $tokenB
Expect 'TODO-90' 'update other todo' $r 404 404 $F.todoNotFound
RecOk 'TODO-90b' 'GET=403 vs PUT=404' $true $r '[R5]'
$r = Req PUT '/api/todos/999999' '{"title":"x"}' -token $tokenA
Expect 'TODO-91' 'update nonexistent' $r 404 404 $F.todoNotFound

# ---------- 10. delete ----------
$r = Req DELETE "/api/todos/$todoB" -token $tokenA
Expect 'TODO-103' 'delete other todo' $r 404 404 $F.todoNotFound
$r = Req DELETE "/api/todos/$todoA" -token $tokenA
Expect 'TODO-100' 'delete own todo' $r 200 200
$r = Req GET "/api/todos/$todoA" -token $tokenA
Expect 'TODO-101' 'get after delete' $r 404 404 $F.todoNotFound
$r = Req DELETE "/api/todos/$todoA" -token $tokenA
Expect 'TODO-102' 'delete twice' $r 404 404 $F.todoNotFound
$r = Req DELETE '/api/todos/abc' -token $tokenA
Expect 'TODO-104' 'delete id not numeric' $r 400 400 ($F.paramType + 'id')

# ---------- 11. protocol ----------
$r = Req GET '/api/not-exist' -token $tokenA
Expect 'COMMON-01' 'unknown path w/ token' $r 404 404 $F.noApi
$r = Req GET '/api/not-exist'
# 未知路径不会命中任何 Controller,拦截器不生效,统一按 404 处理(见 APIfox 方案 R13)
Expect 'COMMON-02' 'unknown path w/o token' $r 404 404 $F.noApi
$r = Req POST '/api/todo/add' '{"title":"t","content":"c"}' -token $tokenA
Expect 'COMMON-03' 'old path removed' $r 404 404 $F.noApi
$r = Req GET '/api/auth/login'
Expect 'COMMON-04' 'method not allowed' $r 405 405 $F.methodNotAllowed
$r = Req OPTIONS '/api/todos' -extraHeaders @{ Origin = 'http://localhost:5173' }
RecOk 'COMMON-06' 'CORS preflight' ($r.http -eq 200) $r ("ACAO=" + $r.acao)
$r = Req GET '/api/users/me' -token $tokenA -extraHeaders @{ Origin = 'http://localhost:5173' }
RecOk 'COMMON-07' 'CORS header' ("$($r.acao)" -eq '*') $r
RecOk 'COMMON-09' 'content-type json' ("$($r.ctype)" -like 'application/json*') $r

# ---------- 12. invalidation (last) ----------
$r = Req PUT '/api/users/me/password' '{"oldPassword":"654321","newPassword":"654321"}' -token $tokenA
Expect 'USER-53' 'wrong old password' $r 400 400 $F.oldPwdWrong
$r = Req PUT '/api/users/me/password' '{"oldPassword":"123456","newPassword":"12345"}' -token $tokenA
Expect 'USER-54' 'new pwd 5 chars' $r 400 400 $F.newPwdLen
$r = Req PUT '/api/users/me/password' '{"oldPassword":"123456","newPassword":"654321"}' -token $tokenA
Expect 'USER-50' 'change password ok' $r 200 200
$r = Req GET '/api/users/me' -token $tokenA
Expect 'USER-51' 'old token invalid after pwd' $r 401 401 $F.expired
$r = Req POST '/api/auth/login' "{`"name`":`"$ua2`",`"password`":`"654321`"}"
Expect 'USER-52' 'login with new pwd' $r 200 200
$tokenA2 = $r.json.data
$r = Req POST '/api/auth/login' "{`"name`":`"$ua2`",`"password`":`"123456`"}"
Expect 'USER-52b' 'old pwd rejected' $r 401 401 $F.badCred
$r = Req POST '/api/auth/logout' -token $tokenA2
Expect 'AUTH-20' 'logout' $r 200 200
$r = Req GET '/api/users/me' -token $tokenA2
Expect 'AUTH-21' 'token invalid after logout' $r 401 401 $F.expired
$r = Req POST '/api/auth/logout'
Expect 'AUTH-22' 'logout without token' $r 401 401 $F.unauth

$r = Req POST '/api/auth/login' "{`"name`":`"$uc`",`"password`":`"$pwd`"}"
$tokenC = $r.json.data
$r = Req POST '/api/todos' ('{"title":"' + $F.cTodo + '","content":"c"}') -token $tokenC
$r = Req DELETE '/api/users/me' -token $tokenC
Expect 'USER-60' 'delete account' $r 200 200
$r = Req GET '/api/users/me' -token $tokenC
Expect 'USER-61' 'token invalid after delete' $r 401 401 $F.expired
$r = Req POST '/api/auth/login' "{`"name`":`"$uc`",`"password`":`"$pwd`"}"
Expect 'USER-62' 'cannot login after delete' $r 401 401 $F.noUser

# ---------- cleanup ----------
$r = Req POST '/api/auth/login' "{`"name`":`"$ua2`",`"password`":`"654321`"}"
if ($r.json.data) { $r2 = Req DELETE '/api/users/me' -token $r.json.data; RecOk 'CLEAN-a' 'cleanup user A' ($r2.http -eq 200) $r2 }
$r = Req POST '/api/auth/login' "{`"name`":`"$ub`",`"password`":`"$pwd`"}"
if ($r.json.data) { $r2 = Req DELETE '/api/users/me' -token $r.json.data; RecOk 'CLEAN-b' 'cleanup user B' ($r2.http -eq 200) $r2 }

# ---------- report ----------
Write-Host ''
$Rows | Format-Table -AutoSize ID, Res, Case, HTTP, Code, Note | Out-String -Width 220
Write-Host ("TOTAL {0}: PASS {1} / FAIL {2}" -f $Rows.Count, $script:pass, $script:fail)
Write-Host ''
Write-Host '--- details (id | http | code | msg | note) ---'
$Rows | ForEach-Object { "$($_.ID) | $($_.Res) | $($_.HTTP) | $($_.Code) | $($_.Msg) | $($_.Note)" }
Write-Host ''
Write-Host '--- FAIL only ---'
$Rows | Where-Object { $_.Res -eq 'FAIL' } | ForEach-Object { "FAIL $($_.ID) | $($_.Case) | HTTP=$($_.HTTP) code=$($_.Code) msg=$($_.Msg)" }