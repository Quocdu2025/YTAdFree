# Đẩy bộ lọc quảng cáo mới lên GitHub. Điện thoại tự nhận ở lần mở app kế tiếp,
# KHÔNG cần build hay cài lại app.
#
# Sửa 1 trong 2 file rồi chạy:  .\update-rules.ps1 -Message "Chặn thêm ..."
#   app\src\main\assets\adblock.js    (ẩn khối quảng cáo, gỡ dữ liệu quảng cáo, tự bỏ qua)
#   app\src\main\assets\filters.json  (danh sách domain / đường dẫn bị chặn)

param([string]$Message = "Cập nhật bộ lọc quảng cáo")
$ErrorActionPreference = "Stop"
Set-Location $PSScriptRoot

# Kiểm tra filters.json còn đúng định dạng trước khi đẩy lên
Get-Content "app\src\main\assets\filters.json" -Raw -Encoding UTF8 | ConvertFrom-Json | Out-Null

function Exec([string]$what, [scriptblock]$cmd) {
    $ErrorActionPreference = "Continue"
    & $cmd 2>&1 | ForEach-Object { Write-Host $_ }
    if ($LASTEXITCODE -ne 0) { throw "$what thất bại (mã $LASTEXITCODE)" }
}
Exec "git add" { git add app/src/main/assets/adblock.js app/src/main/assets/filters.json }
Exec "git commit" { git commit -q -m $Message }
Exec "git push" { git push -q }
Write-Host "==> Đã đẩy bộ lọc mới. Điện thoại nhận được sau khoảng 5 phút, khi mở lại app."
