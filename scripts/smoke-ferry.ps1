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
function ApplyMigration($file){
    ((Get-Content -Encoding utf8 -Raw -LiteralPath $file.FullName) -creplace '\bferry_terminal\b',$db) | mysql @mysql | Out-Null
    if($LASTEXITCODE -ne 0){throw "Migration failed: $($file.Name)"}
}
function Purchase([long]$sailing,$passengers,[string]$token){
    $null=Call PUT "/api/sailings/$sailing/hold" @{seatIds=@($passengers | ForEach-Object { $_.seatId })} $token
    $pendingOrder=(Call POST '/api/orders' @{sailingId=$sailing;passengers=$passengers} $token).data
    return (Call POST "/api/orders/$($pendingOrder.id)/pay" $null $token).data
}
$log='sky-server/target/operations-qa.out.log'
$err='sky-server/target/operations-qa.err.log'
$proc=$null
try{
  foreach($file in Get-ChildItem 'sky-server/src/main/resources/db/ferry/*.sql' | Sort-Object Name){
    ApplyMigration $file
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
  Verify 'Swagger shows three new operations with the intended authentication' (
    $null -ne $spec.paths.'/api/routes'.get.security -and $null -ne $spec.paths.'/api/routes/{id}'.get.security -and
    $null -ne $spec.paths.'/api/notices/ticket-lookup'.post -and $null -eq $spec.paths.'/api/notices/ticket-lookup'.post.security)
  Verify 'Swagger documents the archived sailing filter' ('archived' -in $spec.paths.'/api/admin/sailings'.get.parameters.name)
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

  # 航线详情按角色显示，统计范围内保留零销量班次。
  $chainName='改签验证航线'
  $chainRoute=(Call POST '/api/admin/routes' @{name=$chainName;originPort='测试北港';destinationPort='测试南港';durationMinutes=60} $admin).data
  $standardVessel=(Call POST '/api/admin/vessels' @{name='测试普通轮渡';vesselType='STANDARD';capacity=4} $admin).data
  $chainDay=$now.Date.AddDays(7)
  $chainSailings=@()
  for($i=0;$i -lt 4;$i++){
    $ship=if($i -eq 0){$standardVessel}else{$vessel}
    $chainSailings+=(Call POST '/api/admin/sailings' @{
      routeId=$chainRoute; vesselId=$ship; departureAt=$chainDay.AddHours(8+2*$i).ToString('yyyy-MM-ddTHH:mm:ss'); fare=100+10*$i
    } $admin).data
  }
  $null=Call GET '/api/routes' $null '' 401
  $null=Call GET '/api/routes/99999999' $null $pass 404
  $null=Call GET "/api/admin/routes/$chainRoute" $null $clerk 403
  $routeSearch='/api/routes?name='+[Uri]::EscapeDataString($chainName)+'&originPort='+[Uri]::EscapeDataString('北港')+
    '&destinationPort='+[Uri]::EscapeDataString('南港')+'&page=1&pageSize=1'
  foreach($token in @($admin,$clerk,$pass)){
    $routePage=(Call GET $routeSearch $null $token).data
    $routeDetail=(Call GET "/api/routes/$chainRoute" $null $token).data
    Verify 'Authenticated route search includes routes with no published sailings' (
      $routePage.total -eq 1 -and $routePage.records[0].id -eq $chainRoute -and $routeDetail.sailings.Count -eq 0)
  }
  Verify 'Admin route detail includes drafts' ((Call GET "/api/admin/routes/$chainRoute" $null $admin).data.sailings.Count -eq 4)
  foreach($sailing in $chainSailings[0..2]){ $null=Call POST "/api/admin/sailings/$sailing/publish" $null $admin }
  Verify 'Public route detail hides unpublished sailing' ((Call GET "/api/routes/$chainRoute" $null $pass).data.sailings.Count -eq 3)

  # 连续改签以原始售出票为退票率分母，计入每个班次的进出票数。
  $chainSeats=@(foreach($sailing in $chainSailings[0..2]){
    (Call GET "/api/sailings/$sailing" $null $pass).data.seats[0].id
  })
  $chainOrder=Purchase $chainSailings[0] @((Person $chainSeats[0] 21)) $pass
  $chainFirst=(Call POST "/api/orders/$($chainOrder.id)/exchange" @{sailingId=$chainSailings[1];seatIds=@($chainSeats[1])} $pass).data
  $chainSecond=(Call POST "/api/orders/$($chainFirst.id)/exchange" @{sailingId=$chainSailings[2];seatIds=@($chainSeats[2])} $pass).data
  $chainRefund=(Call POST "/api/orders/$($chainSecond.id)/refund" @{reason='连续改签验证'} $pass).data
  $chainEnd=$chainDay.ToString('yyyy-MM-dd')
  $chainReportPath="/api/admin/reports?startDate=$date&endDate=$chainEnd&routeId=$chainRoute"
  $chainReport=(Call GET $chainReportPath $null $admin).data
  Verify 'Two exchanges then refund count one original sale and preserve cash totals' (
    $chainRefund.tickets[0].refundAmount -eq 120 -and $chainReport.summary[0].saleAmount -eq 100 -and
    $chainReport.summary[0].changeAmount -eq 20 -and $chainReport.summary[0].netIncome -eq 0 -and
    $chainReport.refundRate[0].cohortSold -eq 1 -and $chainReport.refundRate[0].cohortRefunded -eq 1 -and
    $chainReport.refundRate[0].refundRatePct -eq 100)
  $chainRows=$chainReport.sailings
  Verify 'Sailing sales count direct sales and exchange arrivals, including a zero row' (
    $chainRows.Count -eq 4 -and
    $chainRows[0].soldCount -eq 1 -and $chainRows[0].exchangeOutCount -eq 1 -and
    $chainRows[1].soldCount -eq 1 -and $chainRows[1].exchangeInCount -eq 1 -and $chainRows[1].exchangeOutCount -eq 1 -and
    $chainRows[2].soldCount -eq 1 -and $chainRows[2].exchangeInCount -eq 1 -and $chainRows[2].refundCount -eq 1 -and
    $chainRows[3].soldCount -eq 0 -and $chainRows[3].netIncome -eq 0)
  $cashDateReport=(Call GET "/api/admin/reports?startDate=$date&endDate=$date&routeId=$chainRoute" $null $admin).data
  Verify 'Transactions retain sailings outside their departure date range' ($cashDateReport.sailings.Count -eq 3)
  $standardTotals=$chainReport.vesselTypes | Where-Object vesselType -eq 'STANDARD'
  $highSpeedTotals=$chainReport.vesselTypes | Where-Object vesselType -eq 'HIGH_SPEED'
  Verify 'Route and vessel revenue share use actual gross receipts' (
    $chainReport.routes[0].grossIncome -eq 120 -and $chainReport.routes[0].incomeSharePct -eq 100 -and
    $standardTotals.grossIncome -eq 100 -and $standardTotals.incomeSharePct -eq 83.33 -and
    $highSpeedTotals.grossIncome -eq 20 -and $highSpeedTotals.incomeSharePct -eq 16.67)
  $zeroClerk=Reg 'qa_zero_clerk' 7; $zeroClerk.role='CLERK'
  $zeroClerkId=(Call POST '/api/admin/users' $zeroClerk $admin).data
  $staffTotals=(Call GET "/api/admin/reports?startDate=$date&endDate=$date&routeId=$route" $null $admin).data.staff
  Verify 'Clerk with no transactions appears in ranking' (
    @($staffTotals | Where-Object { $_.staffId -eq $zeroClerkId -and $_.soldCount -eq 0 -and $_.saleAmount -eq 0 }).Count -eq 1)
  $futureReport=(Call GET "/api/admin/reports?startDate=$chainEnd&endDate=$chainEnd&routeId=$chainRoute" $null $admin).data
  Verify 'Zero gross produces zero revenue share' (
    $futureReport.routes[0].incomeSharePct -eq 0 -and $futureReport.vesselTypes.Count -eq 2 -and
    @($futureReport.vesselTypes | Where-Object incomeSharePct -ne 0).Count -eq 0)
  $chainPrint=Call GET "/api/admin/reports/print?startDate=$date&endDate=$chainEnd&routeId=$chainRoute" $null $admin
  Verify 'Printable report includes exchange and revenue share columns' (
    $chainPrint.Content -match 'exchangeInCount' -and $chainPrint.Content -match 'incomeSharePct')

  # 多人改签保留原票和目标座位的对应关系。
  $group=Purchase $a @((Person $aSeats[4].id 22),(Person $aSeats[5].id 23)) $pass
  $exchangePath="/api/orders/$($group.id)/exchange"
  $null=Call POST $exchangePath @{sailingId=$b;seatIds=@($bSeats[5].id,$bSeats[5].id)} $pass 400
  $null=Call POST $exchangePath @{sailingId=$b;seatIds=@($bSeats[5].id)} $pass 400
  $null=Call PUT "/api/sailings/$b/hold" @{seatIds=@($bSeats[7].id)} $other
  $null=Call POST $exchangePath @{sailingId=$b;seatIds=@($bSeats[6].id,$bSeats[7].id)} $pass 409
  Verify 'Invalid exchange keeps original paid order and both seats' (
    (Call GET "/api/orders/$($group.id)" $null $pass).data.status -eq 'PAID' -and
    (SQL "SELECT COUNT(*) FROM sailing_seat WHERE order_id=$($group.id) AND status='SOLD'") -eq '2')
  $reversed=(Call POST $exchangePath @{sailingId=$b;seatIds=@($bSeats[6].id,$bSeats[5].id)} $pass).data
  Verify 'Reverse seat order preserves passenger selection' (
    $reversed.tickets[0].identityNo -eq (Identity 22) -and $reversed.tickets[0].sailingSeatId -eq $bSeats[6].id -and
    $reversed.tickets[1].identityNo -eq (Identity 23) -and $reversed.tickets[1].sailingSeatId -eq $bSeats[5].id)

  # 散客与同行人逐票查询，购票人仍收到一条站内通知。
  $noticePath='/api/notices/ticket-lookup'
  $guestNotice=(Call POST $noticePath @{ticketNo=$guest2.tickets[0].ticketNo;identityNo=(Identity 14)}).data
  Verify 'Guest receives full refund details without account or identity disclosure' (
    $guestNotice.refundAmount -eq 100 -and $guestNotice.sailingNo -eq $guest2.sailingNo -and
    $guestNotice.message -match '已取消' -and $null -ne $guestNotice.refundedAt -and
    ($guestNotice.PSObject.Properties.Name.Count -eq 4))
  $noticeSailing=(Call POST '/api/admin/sailings' (Sailing ($now.AddDays(2))) $admin).data
  $null=Call POST "/api/admin/sailings/$noticeSailing/publish" $null $admin
  $noticeSeats=(Call GET "/api/sailings/$noticeSailing" $null $pass).data.seats
  $noticeOrder=Purchase $noticeSailing @((Person $noticeSeats[0].id 24),(Person $noticeSeats[1].id 25)) $pass
  $noNotice=Call POST $noticePath @{ticketNo=$noticeOrder.tickets[0].ticketNo;identityNo=(Identity 24)} '' 404
  $null=Call POST '/api/check-ins' @{sailingId=$noticeSailing;ticketNo=$noticeOrder.tickets[0].ticketNo} $clerk
  $null=Call POST "/api/admin/sailings/$noticeSailing/cancel" $null $admin
  $null=Call POST "/api/admin/sailings/$noticeSailing/cancel" $null $admin
  foreach($ticket in $noticeOrder.tickets){
    Verify 'Each traveler can look up their own refund' (
      (Call POST $noticePath @{ticketNo=$ticket.ticketNo;identityNo=$ticket.identityNo}).data.refundAmount -eq 100)
  }
  $wrongIdentity=Call POST $noticePath @{ticketNo=$noticeOrder.tickets[0].ticketNo;identityNo=(Identity 25)} '' 404
  $invalidTicket=Call POST $noticePath @{ticketNo='invalid';identityNo=(Identity 24)} '' 404
  $voluntaryNotice=Call POST $noticePath @{ticketNo=$guest.tickets[0].ticketNo;identityNo=(Identity 14)} '' 404
  Verify 'Invalid credentials and unavailable notices use the same response' (
    $noNotice.msg -eq $wrongIdentity.msg -and $noNotice.msg -eq $invalidTicket.msg -and $noNotice.msg -eq $voluntaryNotice.msg)
  Verify 'Buyer notice is sent once across retries' ((Call GET '/api/notices' $null $pass).data.total -eq 1)

  # 到港任务同时覆盖全部检票、部分检票和未检票。
  $partial=Purchase $a @((Person $aSeats[2].id 26),(Person $aSeats[3].id 27)) $pass
  $unboarded=Purchase $a @((Person $aSeats[4].id 28)) $pass
  $null=Call POST '/api/check-ins' @{sailingId=$a;ticketNo=$partial.tickets[0].ticketNo} $clerk
  $null=SQL "UPDATE sailing SET departure_at=NOW()-INTERVAL 2 HOUR,arrival_at=NOW()-INTERVAL 1 HOUR WHERE id=$a"
  for($attempt=0;$attempt -lt 15;$attempt++){
    $finished=(Call GET "/api/orders/$($order.id)" $null $pass).data
    if($finished.status -eq 'COMPLETED'){break}
    Start-Sleep -Milliseconds 400
  }
  $partialDetail=(Call GET "/api/orders/$($partial.id)" $null $pass).data
  $unboardedDetail=(Call GET "/api/orders/$($unboarded.id)" $null $pass).data
  Verify 'Arrival finalizes only fully checked-in orders as completed' (
    $finished.status -eq 'COMPLETED' -and $partialDetail.status -eq 'INCOMPLETE_TRAVEL' -and $unboardedDetail.status -eq 'INCOMPLETE_TRAVEL')
  Verify 'Partial order retains check-in timestamp for boarded traveler and expires the other ticket' (
    $partialDetail.tickets[0].travelStatus -eq 'CHECKED_IN' -and $null -ne $partialDetail.tickets[0].checkedAt -and
    $partialDetail.tickets[1].travelStatus -eq 'EXPIRED' -and $null -eq $partialDetail.tickets[1].checkedAt -and
    $unboardedDetail.tickets[0].travelStatus -eq 'EXPIRED')
  Verify 'Incomplete travel is filterable and payment retry is idempotent' (
    (Call GET '/api/orders?status=INCOMPLETE_TRAVEL' $null $pass).data.total -eq 2 -and
    (Call POST "/api/orders/$($unboarded.id)/pay" $null $pass).data.status -eq 'INCOMPLETE_TRAVEL')

  # 归档保留已完成班次的上座率与取消班次的检票历史。
  $emptySailing=(Call POST '/api/admin/sailings' (Sailing ($now.AddDays(5))) $admin).data
  $null=Call POST "/api/admin/sailings/$emptySailing/publish" $null $admin
  $null=SQL "UPDATE sailing SET departure_at=NOW()-INTERVAL 4 HOUR,arrival_at=NOW()-INTERVAL 3 HOUR WHERE id=$emptySailing"
  for($attempt=0;$attempt -lt 15;$attempt++){
    if((Call GET "/api/admin/sailings/$emptySailing" $null $admin).data.status -eq 'COMPLETED'){break}
    Start-Sleep -Milliseconds 400
  }
  $historyStart=$now.Date.AddDays(-1).ToString('yyyy-MM-dd')
  $historyEnd=$now.Date.AddDays(3).ToString('yyyy-MM-dd')
  $historyReportPath="/api/admin/reports?startDate=$historyStart&endDate=$historyEnd&routeId=$route"
  $beforeArchive=(Call GET $historyReportPath $null $admin).data
  foreach($sailing in @($a,$emptySailing,$noticeSailing)){
    $null=Call DELETE "/api/admin/sailings/$sailing" $null $admin
  }
  $activePage=(Call GET "/api/admin/sailings?routeId=$route" $null $admin).data
  $archivedPage=(Call GET "/api/admin/sailings?routeId=$route&archived=true" $null $admin).data
  $archivedDetail=(Call GET "/api/admin/sailings/$a" $null $admin).data
  $null=Call GET "/api/admin/sailings?routeId=$route&archived=true" $null $pass 403
  $null=Call GET "/api/sailings/$a" $null $pass 404
  Verify 'Archive removes sailings from default management list but keeps details' (
    $a -notin $activePage.records.id -and $archivedPage.total -eq 3 -and $a -in $archivedPage.records.id -and
    $emptySailing -in $archivedPage.records.id -and $noticeSailing -in $archivedPage.records.id -and
    $archivedDetail.status -eq 'COMPLETED' -and $archivedDetail.deleted -and $archivedDetail.seats.Count -eq 8)
  $cancelledCheckIn=(Call GET "/api/check-ins/statistics?sailingId=$noticeSailing" $null $clerk).data
  $cancelledRecords=(Call GET "/api/check-ins?sailingId=$noticeSailing" $null $clerk).data
  $noticeAfterArchive=(Call POST $noticePath @{ticketNo=$noticeOrder.tickets[0].ticketNo;identityNo=(Identity 24)}).data
  Verify 'Checked-in then cancelled and archived keeps one record and zero valid tickets' (
    $cancelledRecords.total -eq 1 -and $cancelledCheckIn.historicalCheckedCount -eq 1 -and
    $cancelledCheckIn.validTicketCount -eq 0 -and $cancelledCheckIn.checkedCount -eq 0 -and
    $cancelledCheckIn.uncheckedCount -eq 0 -and $noticeAfterArchive.refundAmount -eq 100)
  $afterArchive=(Call GET $historyReportPath $null $admin).data
  $originalOccupancy=$beforeArchive.occupancy | Where-Object sailingId -eq $a
  $archivedOccupancy=$afterArchive.occupancy | Where-Object sailingId -eq $a
  $archivedSales=$afterArchive.sailings | Where-Object sailingId -eq $emptySailing
  $cancelledSales=$afterArchive.sailings | Where-Object sailingId -eq $noticeSailing
  Verify 'Archive keeps completed occupancy and zero-sales rows and keeps cancelled cash history' (
    $null -ne $archivedOccupancy -and $archivedOccupancy.occupancyPct -eq $originalOccupancy.occupancyPct -and
    $emptySailing -in $afterArchive.occupancy.sailingId -and $null -ne $archivedSales -and $archivedSales.soldCount -eq 0 -and
    $noticeSailing -notin $afterArchive.occupancy.sailingId -and $cancelledSales.refundCount -eq 2 -and
    $afterArchive.summary[0].netIncome -eq $beforeArchive.summary[0].netIncome)

  # 无效历史订单允许调整票价，有效锁座、待支付或已支付订单继续拦截。
  $pricingPayload=@{
    routeId=$chainRoute; vesselId=$standardVessel; fare=100
    departureAt=$now.Date.AddDays(9).AddHours(10).ToString('yyyy-MM-ddTHH:mm:ss')
  }
  $pricingSailing=(Call POST '/api/admin/sailings' $pricingPayload $admin).data
  $pricingPath="/api/admin/sailings/$pricingSailing"
  $null=Call POST "$pricingPath/publish" $null $admin
  $pricingDetail=(Call GET $pricingPath $null $admin).data
  $priceSeat=$pricingDetail.seats[0].id
  $pricingPayload.fare=110
  $null=Call PUT "/api/sailings/$pricingSailing/hold" @{seatIds=@($priceSeat)} $pass
  $null=Call PUT $pricingPath $pricingPayload $admin 409
  $heldOrder=(Call POST '/api/orders' @{sailingId=$pricingSailing;passengers=@((Person $priceSeat 29))} $pass).data
  $null=Call PUT $pricingPath $pricingPayload $admin 409
  $null=Call POST "/api/orders/$($heldOrder.id)/cancel" $null $pass
  $null=Call PUT "/api/admin/routes/$chainRoute" @{
    name=$chainName;originPort='测试北港';destinationPort='测试南港';durationMinutes=90
  } $admin
  $null=Call PUT $pricingPath $pricingPayload $admin
  $repriced=(Call GET $pricingPath $null $admin).data
  $oldPrice=(Call GET "/api/orders/$($heldOrder.id)" $null $pass).data
  Verify 'Fare-only edit after cancelled order preserves original fare and sailing arrival' (
    $repriced.fare -eq 110 -and $repriced.arrivalAt -eq $pricingDetail.arrivalAt -and
    $oldPrice.status -eq 'CANCELLED' -and $oldPrice.totalAmount -eq 100 -and $oldPrice.tickets[0].fare -eq 100)
  $newPrice=Purchase $pricingSailing @((Person $priceSeat 29)) $pass
  $pricingPayload.fare=120
  $null=Call PUT $pricingPath $pricingPayload $admin 409
  $priceRefund=(Call POST "/api/orders/$($newPrice.id)/refund" @{reason='改价验证'} $pass).data
  $null=Call PUT $pricingPath $pricingPayload $admin
  $reschedule=$pricingPayload.Clone()
  $reschedule.departureAt=$now.Date.AddDays(9).AddHours(11).ToString('yyyy-MM-ddTHH:mm:ss')
  $null=Call PUT $pricingPath $reschedule $admin 409
  Verify 'New purchase charges updated fare and refunded history permits another fare-only edit' (
    $newPrice.totalAmount -eq 110 -and $newPrice.tickets[0].fare -eq 110 -and
    $priceRefund.tickets[0].refundAmount -eq 110 -and (Call GET $pricingPath $null $admin).data.fare -eq 120)

  $clerkId=(Call GET '/api/auth/me' $null $clerk).data.id
  $null=Call DELETE "/api/admin/users/$clerkId" $null $admin
  $historicalStaff=(Call GET "/api/admin/reports?startDate=$date&endDate=$date&routeId=$route" $null $admin).data.staff
  Verify 'Deleted clerk retains historical sales in ranking' (
    @($historicalStaff | Where-Object { $_.staffId -eq $clerkId -and $_.soldCount -eq 2 }).Count -eq 1)

  $null=SQL "UPDATE booking_order SET status='COMPLETED' WHERE id=$($partial.id)"
  $null=SQL "UPDATE ticket_refund SET refund_type='VOLUNTARY' WHERE ticket_id=$($guest2.tickets[0].id)"
  $migration=Get-Item 'sky-server/src/main/resources/db/ferry/05-business-completion.sql'
  ApplyMigration $migration
  ApplyMigration $migration
  Verify 'Repeat migration repairs historical incomplete order and only confirmed automatic refunds' (
    (SQL "SELECT status FROM booking_order WHERE id=$($partial.id)") -eq 'INCOMPLETE_TRAVEL' -and
    (SQL "SELECT refund_type FROM ticket_refund WHERE ticket_id=$($guest2.tickets[0].id)") -eq 'SAILING_CANCELLED' -and
    (SQL "SELECT refund_type FROM ticket_refund WHERE ticket_id=$($guest.tickets[0].id)") -eq 'VOLUNTARY')
  Write-Host "Passed $checkCount operations checks"
} catch {
  Write-Output $_.Exception.Message
  if(Test-Path -LiteralPath $log){Get-Content -Encoding utf8 -LiteralPath $log -Tail 37}
  throw
} finally {
  if($proc -and !$proc.HasExited){Stop-Process -Id $proc.Id; $null=$proc.WaitForExit(3000)}
  if($db -match '^ferry_qa_[0-9a-f]{10}$'){mysql @mysql -e "DROP DATABASE IF EXISTS $db" | Out-Null}
}
