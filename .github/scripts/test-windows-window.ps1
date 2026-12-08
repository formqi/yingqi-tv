param([Parameter(Mandatory = $true)][string]$Executable)

$ErrorActionPreference = 'Stop'
$runtimeId = '{F3017226-FE2A-4295-8BDF-00C3A9A7E4C5}'
$runtimePaths = @(
    "HKLM:\SOFTWARE\WOW6432Node\Microsoft\EdgeUpdate\Clients\$runtimeId",
    "HKCU:\SOFTWARE\Microsoft\EdgeUpdate\Clients\$runtimeId"
)
function Test-WebViewRuntime {
    foreach ($key in $runtimePaths) {
        $version = (Get-ItemProperty -LiteralPath $key -Name pv -ErrorAction SilentlyContinue).pv
        if ($version -and ([version]$version -gt [version]'0.0.0.0')) {
            return $true
        }
    }
    return $false
}
if (-not (Test-WebViewRuntime)) {
    $setup = Join-Path $env:RUNNER_TEMP 'MicrosoftEdgeWebview2Setup.exe'
    Invoke-WebRequest 'https://go.microsoft.com/fwlink/p/?LinkId=2124703' -OutFile $setup
    $signature = Get-AuthenticodeSignature $setup
    if ($signature.Status -ne 'Valid' -or $signature.SignerCertificate.Subject -notmatch 'Microsoft Corporation') {
        throw "WebView2 installer signature failed validation: $($signature.Status)"
    }
    $installer = Start-Process $setup -ArgumentList '/silent', '/install' -Wait -PassThru
    if (-not (Test-WebViewRuntime)) {
        throw "WebView2 Runtime is unavailable after installer exit code $($installer.ExitCode)"
    }
}

$portProbe = [System.Net.Sockets.TcpListener]::new([System.Net.IPAddress]::Loopback, 0)
$portProbe.Start()
$port = $portProbe.LocalEndpoint.Port
$portProbe.Stop()
$env:WEBVIEW2_ADDITIONAL_BROWSER_ARGUMENTS = "--remote-debugging-port=$port --remote-debugging-address=127.0.0.1"
Add-Type -AssemblyName UIAutomationClient, UIAutomationTypes
$channelButton = [System.Windows.Automation.PropertyCondition]::new(
    [System.Windows.Automation.AutomationElement]::NameProperty, '频道'
)
$exe = Start-Process -FilePath (Resolve-Path $Executable).Path -PassThru
try {
    $deadline = [DateTimeOffset]::Now.AddSeconds(45)
    $isReady = $false
    $debugStatus = 'not queried'
    $automationStatus = 'not queried'
    do {
        $exe.Refresh()
        if ($exe.HasExited) { throw "The app exited early with code $($exe.ExitCode)" }
        if ($exe.MainWindowHandle -ne 0 -and $exe.MainWindowTitle -eq '映栖台') {
            try {
                $window = [System.Windows.Automation.AutomationElement]::FromHandle($exe.MainWindowHandle)
                $isReady = $null -ne $window.FindFirst([System.Windows.Automation.TreeScope]::Descendants, $channelButton)
                $automationStatus = 'channel button not found'
            } catch {
                $automationStatus = $_.Exception.Message
            }
            if ($isReady) { break }
            try {
                $pages = @(Invoke-RestMethod "http://127.0.0.1:$port/json/list" -TimeoutSec 2)
                $page = $pages | ForEach-Object { $_ } | Where-Object {
                    $_.type -eq 'page' -and $_.title -eq '映栖台' -and
                        $_.url -match '^http://127\.0\.0\.1:\d+/[0-9a-f]{48}/$'
                }
                $isReady = [bool]$page
                $debugStatus = "found $(@($pages).Count) targets"
            } catch {
                $debugStatus = $_.Exception.Message
            }
        }
        if (-not $isReady) { Start-Sleep -Milliseconds 500 }
    } while (-not $isReady -and [DateTimeOffset]::Now -lt $deadline)
    if (-not $isReady) {
        $message = "The player page was unavailable. Window title: '$($exe.MainWindowTitle)'. WebView2: $debugStatus. UI Automation: $automationStatus"
        Write-Host "::error::$message"
        throw $message
    }
    if (-not $exe.CloseMainWindow() -or -not $exe.WaitForExit(15000)) {
        throw 'Closing the native window did not stop the app.'
    }
    if ($exe.ExitCode -ne 0) { throw "App exit code: $($exe.ExitCode)" }
    Write-Host 'The native window opened the player page and closed cleanly.'
} finally {
    if (-not $exe.HasExited) { Stop-Process -Id $exe.Id -Force }
    Remove-Item Env:WEBVIEW2_ADDITIONAL_BROWSER_ARGUMENTS -ErrorAction SilentlyContinue
}
