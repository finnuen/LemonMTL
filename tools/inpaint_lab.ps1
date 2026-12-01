# Pushes a page, a mask and optionally a model to the device, for
# `InpaintModelsTest`, so an inpainting model can be judged on real artwork
# without touching the app's UI.
#
#   tools/inpaint_lab.ps1 -Page "E:\...\18.jpg" -Mask "E:\...\mask.png"
#   tools/inpaint_lab.ps1 -Page page.jpg -Mask mask.png -Model migan.onnx
#
# The mask is the app's own: a page-sized black-and-white image, white where the
# fill should run. Take one from `Lemon MTL/Projects/<project>/masks/` after a
# detection, or draw one. The test writes `out-<model>.png` beside them (the
# page with the fill composited over it) and skips itself when they are absent.
#
# The files go into the app's *private* files directory through `run-as`: its
# external directory cannot be used, because a directory adb creates there is
# owned by shell with 0770 and the app cannot enter it.
param(
    [Parameter(Mandatory = $true)][string]$Page,
    [Parameter(Mandatory = $true)][string]$Mask,
    [string]$Model = "",
    [string]$Device = "emulator-5554",
    [string]$Package = "lemon.mtl"
)

$ErrorActionPreference = "Stop"
$staging = "/data/local/tmp/lemon-lab"
$lab = "files/lab"

adb -s $Device shell "mkdir -p $staging" | Out-Null
adb -s $Device push $Page "$staging/page.png" | Out-Null
adb -s $Device push $Mask "$staging/mask.png" | Out-Null
adb -s $Device shell "run-as $Package mkdir -p $lab/models" | Out-Null
adb -s $Device shell "run-as $Package cp $staging/page.png $lab/page.png" | Out-Null
adb -s $Device shell "run-as $Package cp $staging/mask.png $lab/mask.png" | Out-Null
"pushed $Page and $Mask"

if ($Model -ne "") {
    # ModelLibrary names a download by its content hash, so a model pushed by
    # hand has to land under that name or the app will download it again.
    $hash = (Get-FileHash $Model -Algorithm SHA256).Hash.ToLower().Substring(0, 8)
    $stem = [System.IO.Path]::GetFileNameWithoutExtension($Model)
    $extension = [System.IO.Path]::GetExtension($Model)
    $name = "$stem-$hash$extension"
    adb -s $Device push $Model "$staging/$name" | Out-Null
    adb -s $Device shell "run-as $Package cp $staging/$name $lab/models/$name" | Out-Null
    "pushed $Model as $name"
}

adb -s $Device shell "run-as $Package ls -la $lab $lab/models"
"run:  adb -s $Device shell am instrument -w -e class lemon.mtl.ai.InpaintModelsTest lemon.mtl.test/androidx.test.runner.AndroidJUnitRunner"
"pull: adb -s $Device exec-out run-as $Package cat files/lab/out-lama.png > out-lama.png"
