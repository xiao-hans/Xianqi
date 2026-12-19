param(
    [Parameter(Mandatory)][string]$ComposeHar,
    [Parameter(Mandatory)][string]$DevEco
)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$har = (Resolve-Path -LiteralPath $ComposeHar).Path
$studio = (Resolve-Path -LiteralPath $DevEco).Path
$env:DEVECO_SDK_HOME = Join-Path $studio 'sdk'
$env:Path = "$studio\tools\node;$studio\tools\ohpm\bin;$env:Path"
Push-Location (Join-Path $root 'harmony')
try {
    $cpp = 'entry/src/main/cpp/thirdparty'
    New-Item -Force -ItemType Directory -Path $cpp, 'entry/libs' | Out-Null
    Copy-Item -LiteralPath '../ui/build/bin/ohosArm64/debugShared/libxianqiui.so' -Destination $cpp
    $target = Join-Path $PWD 'entry/libs/compose.har'
    if ($har -ne $target) { Copy-Item -LiteralPath $har -Destination $target }
    & "$studio/tools/ohpm/bin/ohpm.bat" install
    if ($LASTEXITCODE) { throw 'ohpm install failed' }
    & "$studio/tools/node/node.exe" "$studio/tools/hvigor/bin/hvigorw.js" --mode module -p product=default assembleHap --no-daemon
    if ($LASTEXITCODE) { throw 'assembleHap failed' }
} finally {
    Pop-Location
}
