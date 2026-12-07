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

git add app/src/main/assets/adblock.js app/src/main/assets/filters.json
git commit -m $Message
git push
Write-Host "==> Đã đẩy bộ lọc mới. Điện thoại nhận được sau khoảng 5 phút, khi mở lại app."
