param([switch]$RedisFallback)

$ErrorActionPreference='Stop'
if (-not $env:FERRY_DB_PASSWORD) { $env:FERRY_DB_PASSWORD=Read-Host '测试实例 MySQL 密码' -MaskInput }
$env:MYSQL_PWD=$env:FERRY_DB_PASSWORD
$env:FERRY_JWT_SECRET=[Convert]::ToBase64String([Security.Cryptography.RandomNumberGenerator]::GetBytes(32))
$env:FERRY_ADMIN_PASSWORD='FerryQa!'+[Guid]::NewGuid().ToString('N')
$env:FERRY_ADMIN_USERNAME='qa_admin'
$env:FERRY_DB_NAME='ferry_qa_'+[guid]::NewGuid().ToString('N').Substring(0,10)
$env:FERRY_REDIS_ENABLED=$RedisFallback.IsPresent.ToString().ToLowerInvariant()
$env:FERRY_REDIS_HOST='127.0.0.1'
$env:FERRY_REDIS_PORT='23179'
$db=$env:FERRY_DB_NAME
$port=23176
$base="http://127.0.0.1:$port"
if ($port -in [Net.NetworkInformation.IPGlobalProperties]::GetIPGlobalProperties().GetActiveTcpListeners().Port) {
    throw '测试端口 23176 已被使用'
}
if ($RedisFallback -and 23179 -in [Net.NetworkInformation.IPGlobalProperties]::GetIPGlobalProperties().GetActiveTcpListeners().Port) {
    throw 'Redis 降级测试端口 23179 已被使用'
}
$mysql=@('--protocol=TCP','-h','localhost','-P','3306','-u','root','--default-character-set=utf8mb4','--batch','-N')
$OutputEncoding=[Text.UTF8Encoding]::new($false)
function SQL([string]$sql){
  $res=mysql @mysql $db -e $sql
  if($LASTEXITCODE -ne 0){throw 'QA SQL failed'}
  return $res
}
$qaPass='FerryQa!'+[Guid]::NewGuid().ToString('N')
$checkCount=0
function Verify([string]$label,[bool]$ok){
  if(!$ok){throw "$label failed"}
  $script:checkCount++
  Write-Host "PASS $label"
}
function Call([string]$method,[string]$path,$body=$null,[string]$token='', [int]$status=200){
    $opts=@{Uri="$base$path";Method=$method;TimeoutSec=9;SkipHttpErrorCheck=$true}
    if($token){$opts.Headers=@{Authorization="Bearer $token"}}
    if($null -ne $body){$opts.ContentType='application/json; charset=utf-8';$opts.Body=[Text.Encoding]::UTF8.GetBytes(($body|ConvertTo-Json -Depth 10 -Compress))}
    $r=Invoke-WebRequest @opts
    if([int]$r.StatusCode -ne $status){
        $problem=$r.Content
        if ($problem -is [byte[]]) { $problem='[binary]' }
        throw "$method $path expected $status got $([int]$r.StatusCode) $problem"
    }
    $script:checkCount++
    if($null -ne $r.Content -and $r.Headers['Content-Type'] -match '^application/json'){
        return ($r.Content|ConvertFrom-Json)
    }
    return $r
}
function Login([string]$name,[string]$password,[bool]$remember=$false){
  return (Call POST '/api/auth/login' @{username=$name;password=$password;rememberMe=$remember}).data.token
}
function Identity([int]$suffix){return ('00000020000101'+$suffix.ToString('0000'))}
function Reg([string]$username,[int]$suffix){
    return @{username=$username;password=$qaPass;realName="验证 $username";mobile='13800000001';identityNo=(Identity $suffix)}
}
function Person([long]$seat,[int]$suffix,[bool]$hasMobile=$true){
    $p=@{seatId=$seat;passengerName="乘客 $suffix";identityNo=(Identity $suffix)}
    if($hasMobile){$p.mobile='13900000001'}
    return $p
}
$log='sky-server/target/operations-qa.out.log'
$err='sky-server/target/operations-qa.err.log'
$proc=$null
try{
  foreach($file in Get-ChildItem 'sky-server/src/main/resources/db/ferry/*.sql' | Sort-Object Name){
    ((Get-Content -Encoding utf8 -Raw -LiteralPath $file.FullName) -creplace '\bferry_terminal\b',$db) | mysql @mysql | Out-Null
    if($LASTEXITCODE -ne 0){throw "Migration failed: $($file.Name)"}
  }
  $javaSettings = java -XshowSettings:properties -version 2>&1 | Out-String
  $javaHome = [regex]::Match($javaSettings,'(?m)^\s*java\.home\s*=\s*([^\r\n]+)').Groups[1].Value.Trim()
  if (!$javaHome) { throw '无法确定 Java 运行时目录' }
  $java = Join-Path $javaHome 'bin/java.exe'
  $proc=Start-Process -FilePath $java -ArgumentList '-Dfile.encoding=UTF-8','-jar','sky-server/target/sky-server-1.0-SNAPSHOT.jar',"--server.port=$port",'--server.address=127.0.0.1','--ferry.sweep.delay-ms=1000' -WindowStyle Hidden -PassThru -RedirectStandardOutput $log -RedirectStandardError $err
  $ready=$false
  for($i=0;$i -lt 25;$i++){
    if($proc.HasExited){break}
    try { $json=Invoke-WebRequest -Uri "$base/v2/api-docs" -TimeoutSec 1 -SkipHttpErrorCheck
      if($json.StatusCode -eq 200 -and (SQL "SELECT COUNT(*) FROM ferry_user WHERE username='qa_admin'") -eq '1'){$ready=$true;break}
    }catch{}
    Start-Sleep -Milliseconds 350
  }
  Verify 'Boot and MySQL admin bootstrap' $ready
  $spec=(Call GET '/v2/api-docs')
  Verify 'Swagger Bearer header' ($spec.securityDefinitions.BearerAuth.name -eq 'Authorization' -and $null -eq $spec.paths.'/api/auth/login'.post.security -and $null -ne $spec.paths.'/api/auth/me'.get.security)
  $null=Call GET '/doc.html'
  $policy=SQL 'SELECT CONCAT_WS(''/'',selection_minutes,payment_minutes,max_tickets) FROM booking_policy WHERE id=1'
  Verify 'HTML 3/15/5 rule' ($policy -eq '3/15/5')
  $admin=Login $env:FERRY_ADMIN_USERNAME $env:FERRY_ADMIN_PASSWORD
  $null=Call POST '/api/auth/register' (Reg 'qa_passenger' 4)
  $null=Call POST '/api/auth/register' (Reg 'qa_other' 5)
  $clerkReg=Reg 'qa_clerk' 6; $clerkReg.role='CLERK'
  $null=Call POST '/api/admin/users' $clerkReg $admin
  $pass=Login 'qa_passenger' $qaPass $true
  $other=Login 'qa_other' $qaPass
  $clerk=Login 'qa_clerk' $qaPass
  if ($RedisFallback) {
    Verify 'Optional Redis failure leaves MySQL authentication available' (Select-String -LiteralPath $log -Quiet -Pattern 'RedisConnectionFailureException|Unable to connect to Redis')
  }
  Verify 'JWT shape and account data' (($pass.Split('.').Count -eq 3) -and ((Call GET '/api/auth/me' $null $pass).data.role -eq 'PASSENGER'))
  $null=Call GET '/api/admin/users' $null $pass 403
  $adminPage=(Call GET '/api/admin/users?username=qa_clerk&role=CLERK&page=1&pageSize=1' $null $admin).data
  Verify 'Admin account pagination after template removal' ($adminPage.total -eq 1 -and $adminPage.records[0].username -eq 'qa_clerk')
  $null=Call GET '/api/auth/me' $null ($pass.Substring(0,$pass.LastIndexOf('.')+1)+'AAAA') 401
  $null=Call POST '/api/auth/logout' $null $other
  $null=Call GET '/api/auth/me' $null $other 401
  $other=Login 'qa_other' $qaPass
  $name='测试航线'
  $route=(Call POST '/api/admin/routes' @{name=$name;originPort='测试西港';destinationPort='测试东港';durationMinutes=60} $admin).data
  $vessel=(Call POST '/api/admin/vessels' @{name='测试高速轮渡';vesselType='HIGH_SPEED';capacity=8} $admin).data
  $now=[TimeZoneInfo]::ConvertTimeBySystemTimeZoneId([DateTimeOffset]::UtcNow,'China Standard Time').DateTime
  function Sailing($departure,[decimal]$fare=100){
     return @{routeId=$route;vesselId=$vessel;departureAt=$departure.ToString('yyyy-MM-ddTHH:mm:ss');fare=$fare}
  }
  $a=(Call POST '/api/admin/sailings' (Sailing ($now.AddHours(4))) $admin).data
  $b=(Call POST '/api/admin/sailings' (Sailing ($now.AddHours(6)) 120) $admin).data
  $c=(Call POST '/api/admin/sailings' (Sailing ($now.AddMinutes(45))) $admin).data
  $null=Call POST '/api/admin/sailings' (Sailing ($now.AddHours(4).AddMinutes(20))) $admin 409
  $null=Call DELETE "/api/admin/vessels/$vessel" $null $admin 409
  $null=Call DELETE "/api/admin/routes/$route" $null $admin 409
  $days=(Call POST '/api/admin/sailings/batch' @{routeId=$route;vesselId=$vessel;startDate=$now.AddDays(3).ToString('yyyy-MM-dd');endDate=$now.AddDays(4).ToString('yyyy-MM-dd');departureTime='10:00:00';fare=85} $admin).data
  Verify 'Batch creates two independent inventories' ($days.Count -eq 2 -and (SQL "SELECT COUNT(*) FROM sailing_seat WHERE sailing_id IN ($($days -join ','))") -eq '16')
  foreach($sailing in @($a,$b,$c)){ $null=Call POST "/api/admin/sailings/$sailing/publish" $null $admin }
  Verify 'Published sailings searchable by date' ((Call GET ("/api/sailings?date="+$now.AddHours(4).ToString('yyyy-MM-dd')) $null $pass).data.total -ge 1)
  $aSeats=(Call GET "/api/sailings/$a" $null $pass).data.seats
  $bSeats=(Call GET "/api/sailings/$b" $null $pass).data.seats
  $cSeats=(Call GET "/api/sailings/$c" $null $pass).data.seats
  Verify 'Seat layout and availability' ($aSeats.Count -eq 8 -and $aSeats[0].seatNo -eq '1A' -and $aSeats[0].status -eq 'AVAILABLE')
  $client=[Net.Http.HttpClient]::new()
  try{
    $requests=@($pass,$other)|ForEach-Object {
      $request=[Net.Http.HttpRequestMessage]::new([Net.Http.HttpMethod]::Put,"$base/api/sailings/$b/hold")
      $request.Headers.Authorization=[Net.Http.Headers.AuthenticationHeaderValue]::new('Bearer',$_)
      $request.Content=[Net.Http.StringContent]::new((@{seatIds=@($bSeats[3].id)}|ConvertTo-Json -Compress),[Text.Encoding]::UTF8,'application/json')
      $client.SendAsync($request)
    }
    $codes=($requests|ForEach-Object{[int]$_.GetAwaiter().GetResult().StatusCode}|Sort-Object)-join ','
    Verify 'Concurrent hold has one winner and one conflict' ($codes -eq '200,409')
  }finally{$client.Dispose()}
  $holds=@{seatIds=@($aSeats[0].id,$aSeats[1].id)}
  $hold=(Call PUT "/api/sailings/$a/hold" $holds $pass).data
  Verify 'Two-seat hold prices from database' ($hold.totalAmount -eq 200)
  $null=Call PUT "/api/sailings/$a/hold" @{seatIds=@($aSeats[1].id,$aSeats[2].id)} $other 409
  $layout=(Call GET "/api/sailings/$a" $null $other).data.seats
  Verify 'Conflicting hold rolls back all seats' ($layout[2].status -eq 'AVAILABLE')
  $order=(Call POST '/api/orders' @{sailingId=$a;passengers=@((Person $aSeats[0].id 11),(Person $aSeats[1].id 12))} $pass).data
  Verify 'Pending order contains matching ticket count' ($order.status -eq 'PENDING' -and $order.tickets.Count -eq 2)
  $null=Call GET "/api/orders/$($order.id)" $null $other 404
  $null=Call GET "/api/orders/$($order.id)" $null $clerk 404
  $paid=(Call POST "/api/orders/$($order.id)/pay" $null $pass).data
  Verify 'Mock payment and locked inventory' ($paid.status -eq 'PAID' -and (SQL "SELECT COUNT(*) FROM sailing_seat WHERE order_id=$($paid.id) AND status='SOLD'") -eq '2')
  $lookup=(Call GET "/api/check-ins/lookup?sailingId=$a&number=$($paid.orderNo)" $null $clerk).data
  Verify 'Lookup order returns individual tickets' ($lookup.Count -eq 2 -and $lookup[0].eligible)
  $null=Call POST '/api/check-ins' @{sailingId=$b;ticketNo=$lookup[0].ticketNo} $clerk 409
  $null=Call POST '/api/check-ins' @{sailingId=$a;ticketNo=$lookup[0].ticketNo} $pass 403
  $null=Call POST '/api/check-ins' @{sailingId=$a;ticketNo=$lookup[0].ticketNo} $clerk
  $null=Call POST '/api/check-ins' @{sailingId=$a;ticketNo=$lookup[0].ticketNo} $clerk 409
  $null=Call POST "/api/orders/$($order.id)/refund" @{reason='出行取消'} $pass 409
  $null=Call POST '/api/check-ins' @{sailingId=$a;ticketNo=$lookup[1].ticketNo} $clerk
  Verify 'Order becomes checked in after last ticket' ((Call GET "/api/orders/$($order.id)" $null $pass).data.status -eq 'CHECKED_IN')
  Verify 'Personal ticket shows checked in' ((Call GET "/api/tickets/$($lookup[0].ticketNo)" $null $pass).data.travelStatus -eq 'CHECKED_IN')
  $null=Call GET "/api/tickets/$($lookup[0].ticketNo)" $null $other 404
  Verify 'Printable ticket includes the QR placeholder' ((Call GET "/api/tickets/$($lookup[0].ticketNo)/print" $null $pass).Content -match '二维码占位')
  Verify 'Check-in counts' ((Call GET "/api/check-ins/statistics?sailingId=$a" $null $clerk).data.checkedCount -eq 2)
  $null=Call PUT "/api/sailings/$a/hold" @{seatIds=@($aSeats[2].id)} $pass
  $null=Call POST '/api/orders' @{sailingId=$a;passengers=@((Person $aSeats[2].id 12))} $pass 409
  Verify 'Unique identity error leaves no pending order' ((SQL "SELECT COUNT(*) FROM booking_order WHERE sailing_id=$a AND status='PENDING'") -eq '0')
  $pending=(Call POST '/api/orders' @{sailingId=$a;passengers=@((Person $aSeats[2].id 13))} $pass).data
  $null=Call POST "/api/orders/$($pending.id)/pay" $null $pass
  $changed=(Call POST "/api/orders/$($pending.id)/exchange" @{sailingId=$b;seatIds=@($bSeats[0].id)} $pass).data
  Verify 'Exchange charges only fare difference' ($changed.fareDifference -eq 20 -and (SQL "SELECT status FROM booking_order WHERE id=$($pending.id)") -eq 'EXCHANGED')
  $refund=(Call POST "/api/orders/$($changed.id)/refund" @{reason='调整计划'} $pass).data
  Verify 'Early refund is full' ($refund.status -eq 'REFUNDED' -and $refund.tickets[0].refundAmount -eq 120)
  $guest=(Call POST '/api/counter/orders' @{sailingId=$c;passengers=@((Person $cSeats[0].id 14 $false))} $clerk).data
  Verify 'Guest order has seller and no user or mobile' ($guest.status -eq 'PAID' -and $null -eq $guest.buyerId -and $null -eq $guest.tickets[0].mobile)
  $guestRefund=(Call POST "/api/counter/orders/$($guest.id)/refund" @{reason='临时调整'} $clerk).data
  Verify 'Late refund calculates 20 percent fee' ($guestRefund.tickets[0].refundAmount -eq 80 -and $guestRefund.tickets[0].fee -eq 20)
  $guest2=(Call POST '/api/counter/orders' @{sailingId=$c;passengers=@((Person $cSeats[0].id 14 $false))} $clerk).data
  $null=Call POST "/api/admin/sailings/$c/cancel" $null $admin
  Verify 'Cancelled sailing refunds in full and notifies seller' ((Call GET "/api/orders/$($guest2.id)" $null $clerk).data.tickets[0].refundAmount -eq 100 -and (Call GET '/api/notices' $null $clerk).data.total -eq 1)
  $null=Call PUT "/api/sailings/$b/hold" @{seatIds=@($bSeats[1].id)} $other
  $expired=(Call POST '/api/orders' @{sailingId=$b;passengers=@((Person $bSeats[1].id 15))} $other).data
  $null=SQL "UPDATE booking_order SET created_at=NOW()-INTERVAL 20 MINUTE,payment_deadline=NOW()-INTERVAL 1 SECOND WHERE id=$($expired.id)"
  $null=SQL "UPDATE sailing_seat SET expires_at=NOW()-INTERVAL 1 SECOND WHERE order_id=$($expired.id)"
  $null=Call POST "/api/orders/$($expired.id)/pay" $null $other 409
  $tries=0
  do {
    $expiredState=(Call GET "/api/orders/$($expired.id)" $null $other).data.status
    if($expiredState -eq 'CANCELLED') {break}
    Start-Sleep -Milliseconds 400
    $tries++
  } while($tries -lt 15)
  Verify 'Scheduler cancels expired orders' ($expiredState -eq 'CANCELLED')
  $null=Call PUT "/api/sailings/$b/hold" @{seatIds=@($bSeats[1].id)} $pass
  Verify 'Expired order cancelled and seat reusable' ((Call GET "/api/orders/$($expired.id)" $null $other).data.status -eq 'CANCELLED')
  $date=$now.ToString('yyyy-MM-dd')
  $report=(Call GET "/api/admin/reports?startDate=$date&endDate=$date&period=WEEK&routeId=$route" $null $admin).data
  Verify 'Report sums sales, refunds and exchange separately' ($report.summary[0].saleAmount -eq 500 -and $report.summary[0].refundAmount -eq 300 -and $report.summary[0].changeAmount -eq 20 -and $report.summary[0].netIncome -eq 220)
  Verify 'Cashier personal report is scoped' ((Call GET '/api/staff/reports/me' $null $clerk).data.totals.soldCount -eq 2)
  $export=Call GET "/api/admin/reports/export?startDate=$date&endDate=$date&routeId=$route" $null $admin
  Verify 'Excel renders as XLSX archive' ($export.Content.Length -gt 1000 -and $export.Content[0] -eq 80 -and $export.Content[1] -eq 75)
  $print=Call GET "/api/admin/reports/print?startDate=$date&endDate=$date&routeId=$route" $null $admin
  Verify 'Printable HTML renders with the same stats' ($print.Content -match '轮渡运营报表' -and $print.Content -match '220')
  Write-Host "Passed $checkCount operations checks"
} catch {
  Write-Output $_.Exception.Message
  if(Test-Path -LiteralPath $log){Get-Content -Encoding utf8 -LiteralPath $log -Tail 37}
  throw
} finally {
  if($proc -and !$proc.HasExited){Stop-Process -Id $proc.Id; $null=$proc.WaitForExit(3000)}
  if($db -match '^ferry_qa_[0-9a-f]{10}$'){mysql @mysql -e "DROP DATABASE IF EXISTS $db" | Out-Null}
}
