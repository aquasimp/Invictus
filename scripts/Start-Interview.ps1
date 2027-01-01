# Dot-source this in the shell that launches Invictus. See docs/platform.md for the two downloads.
$modelDir = Join-Path (Split-Path $PSScriptRoot -Parent) '.invictus-local/interview-model'
$server = Join-Path $modelDir 'bin/llama-server.exe'
$keyfile = Join-Path $modelDir 'local.key'
if (!(Test-Path $server) -or !(Test-Path "$modelDir/qwen.gguf")) { throw 'Install the local model and llama.cpp first.' }
if (!(Test-Path $keyfile)) { [guid]::NewGuid().ToString('N') | Set-Content $keyfile -Encoding ascii }
$env:INVICTUS_AI_KEY = (Get-Content $keyfile -Raw).Trim()
$env:INVICTUS_AI_URL = 'http://127.0.0.1:18740/v1/chat/completions'
$env:INVICTUS_AI_MODEL = 'invictus-coach'
function Test-InvictusCoach {
  try {
    $models = Invoke-RestMethod -Uri 'http://127.0.0.1:18740/v1/models' -Headers @{Authorization="Bearer $env:INVICTUS_AI_KEY"} -TimeoutSec 2
    return $models.data.id -contains 'invictus-coach'
  } catch { return $false }
}
if (!(Test-InvictusCoach)) {
  $devices = & $server --list-devices 2>&1 | Out-String
  $device = if ($devices -match '(Vulkan\d+): NVIDIA GeForce RTX 4050') { $Matches[1] } else {'none'}
  $process = Start-Process -FilePath $server -WorkingDirectory $modelDir -ArgumentList @('-m','qwen.gguf','--host','127.0.0.1','--port','18740','--alias','invictus-coach','--ctx-size','4096','--parallel','1','--device',$device,'--api-key-file','local.key','--no-webui','--no-slots','--no-mmproj','--no-warmup') -WindowStyle Hidden -PassThru -RedirectStandardOutput "$modelDir/server.out" -RedirectStandardError "$modelDir/server.log"
  for ($i=0;$i -lt 70 -and !$process.HasExited -and !(Test-InvictusCoach);$i++) { Start-Sleep -Milliseconds 700 }
  if (!(Test-InvictusCoach)) { throw "Check $modelDir/server.log for model startup errors." }
  $process.Id | Set-Content "$modelDir/server.pid"
}
Write-Host "Local interview model ready. Its process ID is in $modelDir/server.pid"
