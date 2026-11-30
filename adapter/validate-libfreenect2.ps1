param(
    [Parameter(Mandatory = $true)]
    [ValidateNotNullOrEmpty()]
    [string]$IncludeDir,

    [string]$BuildDir = (Join-Path $PSScriptRoot "build-libfreenect2-sdk"),

    [ValidateSet("Debug", "Release", "RelWithDebInfo", "MinSizeRel")]
    [string]$Configuration = "Release"
)

$ErrorActionPreference = "Stop"

$header = Join-Path $IncludeDir "libfreenect2/libfreenect2.hpp"
if (-not (Test-Path -LiteralPath $header -PathType Leaf)) {
    throw "No se encontro $header. IncludeDir debe apuntar a la carpeta include de libfreenect2."
}

$sourceDir = $PSScriptRoot
Write-Host "Configurando prueba de cabeceras libfreenect2..."
Write-Host "Include: $IncludeDir"
Write-Host "Build:   $BuildDir"

& cmake -S $sourceDir -B $BuildDir -DBUILD_TESTING=ON "-DLIBFREENECT2_INCLUDE_DIR=$IncludeDir"
if ($LASTEXITCODE -ne 0) {
    throw "Fallo la configuracion CMake (codigo $LASTEXITCODE)."
}

& cmake --build $BuildDir --config $Configuration --target libfreenect2_capture_compile
if ($LASTEXITCODE -ne 0) {
    throw "Fallo la compilacion de Libfreenect2Capture.hpp (codigo $LASTEXITCODE)."
}

Write-Host ""
Write-Host "OK: Libfreenect2Capture.hpp compila contra las cabeceras indicadas."
Write-Host "Esto NO prueba linkeo, Kinect conectado, captura real ni carga en FaceShift."
