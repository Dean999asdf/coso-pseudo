param(
    [Parameter(Mandatory = $true)]
    [ValidateNotNullOrEmpty()]
    [string]$IncludeDir,
    [string]$GeneratedIncludeDir,
    [string]$BuildDir = (Join-Path $PSScriptRoot "build-libfreenect2-sdk"),
    [ValidateSet("Debug", "Release", "RelWithDebInfo", "MinSizeRel")]
    [string]$Configuration = "Release"
)

$ErrorActionPreference = "Stop"
$IncludeDir = (Resolve-Path -LiteralPath $IncludeDir).Path
$header = Join-Path $IncludeDir "libfreenect2/libfreenect2.hpp"
if (-not (Test-Path -LiteralPath $header -PathType Leaf)) {
    throw "No se encontro $header. IncludeDir debe apuntar a la carpeta include de libfreenect2."
}

if (-not $GeneratedIncludeDir) {
    # Standard CMake layout: <sdk-root>/build/libfreenect2/config.h
    $sdkRoot = Split-Path -Parent $IncludeDir
    $candidate = Join-Path $sdkRoot "build"
    if (Test-Path -LiteralPath (Join-Path $candidate "libfreenect2/config.h") -PathType Leaf) {
        $GeneratedIncludeDir = $candidate
    }
}
if (-not $GeneratedIncludeDir) {
    throw "No se encontro el config.h generado. Indica -GeneratedIncludeDir con la carpeta que contiene libfreenect2/config.h."
}
$GeneratedIncludeDir = (Resolve-Path -LiteralPath $GeneratedIncludeDir).Path
$configHeader = Join-Path $GeneratedIncludeDir "libfreenect2/config.h"
if (-not (Test-Path -LiteralPath $configHeader -PathType Leaf)) {
    throw "No se encontro $configHeader. GeneratedIncludeDir debe ser la carpeta que contiene libfreenect2/config.h."
}

$sourceDir = $PSScriptRoot
Write-Host "Configurando prueba de cabeceras libfreenect2..."
Write-Host "Include:           $IncludeDir"
Write-Host "Generated include: $GeneratedIncludeDir"
Write-Host "Build:             $BuildDir"

& cmake -S $sourceDir -B $BuildDir -DBUILD_TESTING=ON "-DLIBFREENECT2_INCLUDE_DIR=$IncludeDir" "-DLIBFREENECT2_GENERATED_INCLUDE_DIR=$GeneratedIncludeDir"
if ($LASTEXITCODE -ne 0) { throw "Fallo la configuracion CMake (codigo $LASTEXITCODE)." }

& cmake --build $BuildDir --config $Configuration --target libfreenect2_capture_compile
if ($LASTEXITCODE -ne 0) { throw "Fallo la compilacion de Libfreenect2Capture.hpp (codigo $LASTEXITCODE)." }

Write-Host ""
Write-Host "OK: Libfreenect2Capture.hpp compila contra las cabeceras indicadas."
Write-Host "Esto NO prueba linkeo, Kinect conectado, captura real ni carga en FaceShift."
