# Soak de transporte para Android-Dex.
#
# Se conecta como único receptor WSS, pide RTT y estadísticas cada intervalo y
# comprueba opcionalmente el ida y vuelta del portapapeles. No renderiza vídeo:
# la validación visual/WebCodecs se hace con el navegador abierto (ver
# docs/estado-y-fases.md). Un solo receptor está permitido por el servidor.
#
# -ClipboardSmoke escribe un texto temporal en el portapapeles del móvil y lo
# vuelve a leer; el contenido previo del portapapeles se pierde.
#
# Cada tick envía `quality` con una cola simulada según el RTT (como hace el
# receptor web): si el RTT supera 500 ms declara cola 8 (mitad de bitrate) y
# si supera 1200 ms cola 16 (un cuarto), para que el enlace lento no acumule
# segundos de retraso. El tick espera hasta 12 s la respuesta de stats.
#
# Requiere PowerShell 7+ y la app con la sesión remota ya iniciada.
#
# Ejemplo:
#   pwsh -File tools/soak-stream.ps1 `
#     -Url "https://192.168.1.139:8765/#123456" `
#     -Minutes 60 -Serial <serial-adb>

[CmdletBinding()]
param(
    [Parameter(Mandatory)]
    [string] $Url,

    [string] $Pin = "",
    [ValidateRange(1, 24 * 60)]
    [int] $Minutes = 60,
    [ValidateRange(1, 60)]
    [int] $IntervalSeconds = 5,
    [string] $Serial = "",
    [string] $Package = "dev.androiddex.app",
    [string] $OutDir = "",
    [switch] $ClipboardSmoke
)

$ErrorActionPreference = "Stop"

function Write-Log {
    param(
        [string] $Message,
        [ValidateSet("INFO", "WARN", "ERROR")]
        [string] $Level = "INFO"
    )
    $line = "[{0:yyyy-MM-dd HH:mm:ss}] [{1}] {2}" -f (Get-Date), $Level, $Message
    Write-Host $line
    Add-Content -LiteralPath $script:LogPath -Value $line -Encoding UTF8
}

function Send-Json {
    param(
        [System.Net.WebSockets.ClientWebSocket] $Socket,
        [hashtable] $Payload
    )
    $json = $Payload | ConvertTo-Json -Compress -Depth 6
    $bytes = [System.Text.Encoding]::UTF8.GetBytes($json)
    $segment = [System.ArraySegment[byte]]::new($bytes)
    $cts = [System.Threading.CancellationTokenSource]::new([TimeSpan]::FromSeconds(10))
    try {
        $null = $Socket.SendAsync(
            $segment,
            [System.Net.WebSockets.WebSocketMessageType]::Text,
            $true,
            $cts.Token
        ).GetAwaiter().GetResult()
    } finally {
        $cts.Dispose()
    }
}

function Receive-Message {
    param(
        [System.Net.WebSockets.ClientWebSocket] $Socket,
        [int] $TimeoutMs = 5000
    )
    $buffer = [byte[]]::new(256 * 1024)
    $stream = [System.IO.MemoryStream]::new()
    try {
        do {
            $segment = [System.ArraySegment[byte]]::new($buffer)
            $task = $Socket.ReceiveAsync($segment, [System.Threading.CancellationToken]::None)
            if (-not $task.Wait($TimeoutMs)) {
                $Socket.Abort()
                throw "Timeout esperando un mensaje WebSocket"
            }
            $result = $task.GetAwaiter().GetResult()
            if ($result.MessageType -eq [System.Net.WebSockets.WebSocketMessageType]::Close) {
                throw "El servidor cerró el WebSocket"
            }
            $stream.Write($buffer, 0, $result.Count)
        } while (-not $result.EndOfMessage)

        $data = $stream.ToArray()
        if ($result.MessageType -eq [System.Net.WebSockets.WebSocketMessageType]::Text) {
            return @{
                Type  = "Text"
                Text  = [System.Text.Encoding]::UTF8.GetString($data)
                Bytes = $data.Length
            }
        }
        return @{ Type = "Binary"; Text = ""; Bytes = $data.Length }
    } finally {
        $stream.Dispose()
    }
}

# El certificado del móvil es autofirmado. El callback se compila en C# porque
# un scriptblock de PowerShell se ejecutaría en el hilo del handshake TLS, sin
# runspace, y fallaría con "There is no Runspace available to run scripts".
if (-not ("AndroidDexSoakCertificate" -as [type])) {
    Add-Type -TypeDefinition @"
using System.Net.Security;
using System.Security.Cryptography.X509Certificates;

public static class AndroidDexSoakCertificate
{
    public static bool Accept(object sender, X509Certificate certificate, X509Chain chain, SslPolicyErrors errors)
    {
        return true;
    }
}
"@
}

$script:CertificateCallback = [System.Delegate]::CreateDelegate(
    [System.Net.Security.RemoteCertificateValidationCallback],
    [AndroidDexSoakCertificate].GetMethod("Accept")
)

function Connect-Stream {
    $socket = [System.Net.WebSockets.ClientWebSocket]::new()
    $socket.Options.RemoteCertificateValidationCallback = $script:CertificateCallback
    try {
        $cts = [System.Threading.CancellationTokenSource]::new([TimeSpan]::FromSeconds(12))
        try {
            $null = $socket.ConnectAsync($script:WsUri, $cts.Token).GetAwaiter().GetResult()
        } finally {
            $cts.Dispose()
        }
    } catch {
        $socket.Dispose()
        throw
    }
    return $socket
}

# --- Configuración ---------------------------------------------------------

$uri = [Uri] $Url
if (-not $uri.IsAbsoluteUri) {
    throw "La URL no es absoluta: $Url"
}
$sessionPin = if ($uri.Fragment.Length -gt 1) {
    $uri.Fragment.Substring(1)
} else {
    $Pin
}
if ([string]::IsNullOrWhiteSpace($sessionPin)) {
    throw "Falta el PIN. Usa https://ip:puerto/#pin o el parámetro -Pin."
}
$wsScheme = if ($uri.Scheme -eq "https") { "wss" } else { "ws" }
$script:WsUri = [Uri]::new(
    "${wsScheme}://$($uri.Host):$($uri.Port)/ws?pin=$([Uri]::EscapeDataString($sessionPin))"
)

$logRoot = if ($OutDir) {
    $OutDir
} else {
    Join-Path $env:TEMP "android-dex-soak"
}
New-Item -ItemType Directory -Force -Path $logRoot | Out-Null
$script:LogPath = Join-Path $logRoot ("soak-{0:yyyyMMdd-HHmmss}.log" -f (Get-Date))

$adb = Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe"
if (-not (Test-Path -LiteralPath $adb)) {
    $adbCommand = Get-Command adb -ErrorAction SilentlyContinue
    $adb = $adbCommand?.Source
}
if ($Serial -and -not $adb) {
    throw "No se encontró adb; quita -Serial o añade platform-tools al PATH."
}

$deadline = (Get-Date).AddMinutes($Minutes)
$connectedOnce = $false
$reconnects = 0
$ticks = 0
$binaryFrames = 0L
$binaryBytes = 0L
$rttMs = $null
$queueLevel = 0
$lastStats = $null
$adbFailures = 0
$lastAdbCheck = [DateTime]::MinValue
$clipboardTested = $false
$clipboardFailed = $false

Write-Log "Soak Android-Dex"
Write-Log "Destino: $($script:WsUri.GetLeftPart([UriPartial]::Path)) (PIN oculto)"
Write-Log "Duración: $Minutes min · intervalo: ${IntervalSeconds}s · log: $script:LogPath"

# --- Bucle principal ------------------------------------------------------

while ((Get-Date) -lt $deadline) {
    $socket = $null
    try {
        Write-Log "Conectando…"
        $socket = Connect-Stream
        $connectedOnce = $true
        Write-Log "Conectado (estado=$($socket.State))"

        if ($ClipboardSmoke -and -not $clipboardTested) {
            $clipboardTested = $true
            $token = "android-dex-soak-" + [Guid]::NewGuid().ToString("N").Substring(0, 12)
            Send-Json $socket @{ type = "clipboard"; action = "set"; text = $token; paste = $false }
            Send-Json $socket @{ type = "clipboard"; action = "get" }
            $gotStored = $false
            $gotData = $false
            $readBack = $null
            $until = (Get-Date).AddSeconds(10)
            while ((-not $gotStored -or -not $gotData) -and (Get-Date) -lt $until) {
                $message = Receive-Message -Socket $socket -TimeoutMs 3000
                if ($message.Type -eq "Binary") { continue }
                $payload = $message.Text | ConvertFrom-Json
                if ($payload.type -eq "clipboard") {
                    switch ($payload.action) {
                        "stored" { $gotStored = $true }
                        "data" { $gotData = $true; $readBack = [string] $payload.text }
                        "error" { throw "Portapapeles: $($payload.message)" }
                    }
                }
            }
            if ($gotStored -and $gotData -and $readBack -eq $token) {
                Write-Log "Portapapeles OK (ida y vuelta de $($token.Length) caracteres)"
            } else {
                $clipboardFailed = $true
                Write-Log "Portapapeles FAIL (stored=$gotStored data=$gotData coincide=$($readBack -eq $token))" "ERROR"
            }
        }

        while ((Get-Date) -lt $deadline -and $socket.State -eq "Open") {
            $tickStart = Get-Date
            $ticks++
            $sentAt = [DateTimeOffset]::UtcNow.ToUnixTimeMilliseconds()
            Send-Json $socket @{ type = "ping"; sentAt = $sentAt }
            Send-Json $socket @{ type = "stats" }
            Send-Json $socket @{ type = "quality"; queue = $queueLevel }

            $gotPong = $false
            $gotStats = $false
            # Espera amplia (hasta 12 s) para no confundir un enlace Wi-Fi
            # congestionado con una desconexión: el WebSocket sigue abierto y
            # el pong/stats llegan tarde. Un cierre real se detecta igualmente.
            $waitUntil = (Get-Date).AddSeconds([Math]::Min(12, $IntervalSeconds + 7))
            while ((-not $gotPong -or -not $gotStats) -and (Get-Date) -lt $waitUntil) {
                $remaining = [int][Math]::Max(500, ($waitUntil - (Get-Date)).TotalMilliseconds)
                $message = Receive-Message -Socket $socket -TimeoutMs $remaining
                if ($message.Type -eq "Binary") {
                    $binaryFrames++
                    $binaryBytes += $message.Bytes
                    continue
                }
                $payload = $message.Text | ConvertFrom-Json
                switch ($payload.type) {
                    "pong" {
                        $gotPong = $true
                        $rttMs = [Math]::Max(0, [DateTimeOffset]::UtcNow.ToUnixTimeMilliseconds() - $sentAt)
                    }
                    "stats" {
                        $gotStats = $true
                        $lastStats = $payload
                    }
                    "error" {
                        Write-Log "El móvil informó: $($payload.message)" "WARN"
                    }
                }
            }
            if (-not $gotStats) {
                throw "Sin respuesta de estadísticas en ${IntervalSeconds}s"
            }

            $fps = if ($null -ne $lastStats.fps) { $lastStats.fps } else { 0 }
            $measured = if ($null -ne $lastStats.measuredBitrate) {
                [Math]::Round([double] $lastStats.measuredBitrate / 1000000, 1)
            } else {
                0
            }
            $uptime = if ($null -ne $lastStats.uptimeSeconds) { $lastStats.uptimeSeconds } else { 0 }
            $connections = if ($null -ne $lastStats.connections) { $lastStats.connections } else { 0 }
            Write-Log ("tick={0} uptime={1}s connections={2} fps={3} measured={4}Mbps rtt={5}ms frames={6} bytes={7} q={8}" -f `
                $ticks, $uptime, $connections, $fps, $measured, $rttMs, $binaryFrames, $binaryBytes, $queueLevel)

            # Igual que el receptor web: si el RTT sube, declaramos cola para que
            # el servidor baje el bitrate (8 -> 4 -> 2 Mbps) y la latencia no se
            # dispare en enlaces Wi-Fi lentos o congestionados.
            $queueLevel = if ($null -ne $rttMs -and $rttMs -gt 1200) {
                16
            } elseif ($null -ne $rttMs -and $rttMs -gt 500) {
                8
            } else {
                0
            }

            if ($Serial -and ((Get-Date) - $lastAdbCheck).TotalSeconds -ge 60) {
                $lastAdbCheck = Get-Date
                $appPid = (& $adb -s $Serial shell pidof $Package 2>$null | Out-String).Trim()
                $helperPid = (& $adb -s $Serial shell pidof androiddex-helper androiddex-help 2>$null |
                    Out-String).Trim()
                $memLine = (& $adb -s $Serial shell dumpsys meminfo $Package 2>$null |
                    Select-String "TOTAL PSS" | Select-Object -First 1).Line
                Write-Log "adb: appPid='$appPid' helperPid='$helperPid' $memLine"
                if (-not $appPid -or -not $helperPid) {
                    $adbFailures++
                    Write-Log "El proceso de la app o el helper ya no está vivo" "WARN"
                }
            }

            $elapsed = ((Get-Date) - $tickStart).TotalSeconds
            if ($elapsed -lt $IntervalSeconds) {
                Start-Sleep -Milliseconds ([int](($IntervalSeconds - $elapsed) * 1000))
            }
        }
    } catch {
        Write-Log "Desconexión: $($_.Exception.Message)" "WARN"
    } finally {
        if ($socket) {
            try { $socket.Abort() } catch { }
            $socket.Dispose()
        }
    }

    if ((Get-Date) -lt $deadline) {
        $reconnects++
        Start-Sleep -Seconds 3
    }
}

$clipboardSummary = if (-not $ClipboardSmoke) {
    "no probado"
} elseif ($clipboardFailed) {
    "FAIL"
} else {
    "OK"
}
$summary = (
    "Resumen: duración={0}min ticks={1} reconexiones={2} frames={3} bytes={4} " +
    "adbFallos={5} portapapeles={6}"
) -f $Minutes, $ticks, $reconnects, $binaryFrames, $binaryBytes, $adbFailures, $clipboardSummary
Write-Log $summary

if (-not $connectedOnce) {
    Write-Log "No se pudo conectar ni una vez" "ERROR"
    exit 1
}
if ($clipboardFailed -or $adbFailures -gt 0) {
    exit 1
}
exit 0
