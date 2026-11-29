# Junta varias capturas en un mosaico, una al lado de otra y reducidas.
# Uso: .\scripts\dev\mosaico.ps1 -Salida C:\x\m.png -Escala 0.4 a.png b.png c.png
# Con -AltoMax (en pixeles del original) se recortan las capturas muy largas.
[CmdletBinding(PositionalBinding = $false)]
param(
    [Parameter(Mandatory = $true)][string]$Salida,
    [double]$Escala = 0.4,
    [int]$AltoMax = 0,
    [Parameter(ValueFromRemainingArguments = $true)][string[]]$Entradas
)
Add-Type -AssemblyName System.Drawing
$imagenes = @($Entradas | ForEach-Object { [System.Drawing.Image]::FromFile($_) })
$anchos = @($imagenes | ForEach-Object { [int]($_.Width * $Escala) })
$fuentes = @($imagenes | ForEach-Object { if ($AltoMax -gt 0 -and $_.Height -gt $AltoMax) { $AltoMax } else { $_.Height } })
$altos = @($fuentes | ForEach-Object { [int]($_ * $Escala) })
$separacion = 12
$ErrorActionPreference = 'Stop'
$total = [int](($anchos | Measure-Object -Sum).Sum + $separacion * ($imagenes.Count - 1))
$alto = [int](($altos | Measure-Object -Maximum).Maximum)
$lienzo = New-Object System.Drawing.Bitmap -ArgumentList $total, $alto
$g = [System.Drawing.Graphics]::FromImage($lienzo)
$g.InterpolationMode = [System.Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic
$g.Clear([System.Drawing.Color]::FromArgb(255, 60, 60, 60))
$x = 0
for ($i = 0; $i -lt $imagenes.Count; $i++) {
    $destino = New-Object System.Drawing.Rectangle -ArgumentList $x, 0, $anchos[$i], $altos[$i]
    $origen = New-Object System.Drawing.Rectangle -ArgumentList 0, 0, $imagenes[$i].Width, $fuentes[$i]
    $g.DrawImage($imagenes[$i], $destino, $origen, [System.Drawing.GraphicsUnit]::Pixel)
    $x += $anchos[$i] + $separacion
}
$lienzo.Save($Salida, [System.Drawing.Imaging.ImageFormat]::Png)
$g.Dispose(); $lienzo.Dispose(); $imagenes | ForEach-Object { $_.Dispose() }
"$Salida ($total x $alto)"
