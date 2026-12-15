# YT AdFree – Xem YouTube không quảng cáo trên Android

App mở YouTube (bản web di động) trong WebView và chặn quảng cáo theo 4 lớp:

1. **Chặn mạng**: chặn request tới doubleclick, googlesyndication, `/pagead/`, `/api/stats/ads`…
2. **Gỡ dữ liệu quảng cáo**: xoá `adPlacements`, `playerAds`, `adSlots` khỏi phản hồi của YouTube trước khi trình phát đọc được.
3. **Ẩn khối quảng cáo** trên trang chủ, kết quả tìm kiếm và trang video.
4. **Tự bỏ qua**: nếu quảng cáo video vẫn lọt qua, app tắt tiếng, tua tới cuối và bấm nút "Bỏ qua".

Thêm:
- Xem toàn màn hình, tự xoay ngang.
- Mở link YouTube hoặc bấm **Chia sẻ → YT AdFree** từ app YouTube gốc.
- **Phát nền khi tắt màn hình / chuyển app**: dịch vụ nền giữ CPU và Wi-Fi thức,
  có nút Phát/Tạm dừng/Thoát trên thông báo, màn hình khoá và tai nghe Bluetooth.
  Bấm nút Back ở trang chủ chỉ đưa app xuống nền, nhạc vẫn phát.
- **Hẹn giờ tắt app** (nút ⏱ góc dưới bên phải): 15/30/45 phút, 1/1,5/2 giờ,
  tuỳ chỉnh 1–720 phút, hoặc tắt khi hết video đang phát. 30 giây cuối âm lượng
  giảm dần, rồi app tự dừng và đóng hẳn. Thời gian còn lại hiện trên nút và thông báo.
- Nếu máy (Xiaomi, Oppo, Samsung…) vẫn tắt nhạc sau vài phút: bấm ⏱ →
  "Cho phép chạy nền ổn định (tắt tối ưu pin)", và bật "Tự khởi chạy / Không giới hạn pin" cho app.
- **Tìm bằng giọng nói**: bấm 🎤 (góc dưới bên phải, hoặc nút micro của YouTube cạnh ô tìm) rồi nói tiếng Việt.
  Lần đầu bấm cho phép dùng micro. Cần máy có app Google (dịch vụ nhận dạng giọng nói của Android).
- Đăng nhập tài khoản Google bình thường.

## Cách 1: Build APK bằng GitHub (không cần cài gì)
1. Tạo một repo mới trên GitHub (để Private cũng được).
2. Tải toàn bộ thư mục này lên repo (Add file → Upload files, nhớ có thư mục `.github`).
3. Vào tab **Actions** → **Build APK**. Workflow tự chạy (hoặc bấm *Run workflow*).
4. Khoảng 3–5 phút sau, mở lượt chạy và tải **YTAdFree-apk** ở mục *Artifacts*. Giải nén ra file `app-debug.apk`.
5. Chép sang điện thoại, mở để cài. Nếu máy hỏi, bật "Cho phép cài từ nguồn này".

## Cách 2: Android Studio
1. File → Open → chọn thư mục `YTAdFree`.
2. Chờ Gradle sync xong, cắm điện thoại (bật USB debugging) rồi bấm ▶ Run.
   Hoặc dùng Build → Build APK(s).

## Tự cập nhật (repo GitHub `Quocdu2025/YTAdFree`, cấu hình ở `gradle.properties`)

**1. Bộ lọc quảng cáo: tự động hoàn toàn, không cần cài lại**
Mỗi lần mở, app tải `app/src/main/assets/adblock.js` và `filters.json` mới nhất từ GitHub
(lưu lại để dùng khi mất mạng). Khi quảng cáo xuất hiện trở lại, sửa 2 file đó rồi chạy:
```
.\update-rules.ps1 -Message "Chặn thêm ..."
```
Điện thoại nhận được sau khoảng 5 phút, ở lần mở app kế tiếp.

**2. Bản app mới: cài bằng một chạm**
App tự kiểm tra `update.json` (6 giờ/lần, hoặc bấm ⏱ → *Kiểm tra cập nhật*), báo
"Có bản mới", tự tải APK và mở màn hình cài. Chỉ cần bấm **Cài đặt**, không mất dữ liệu.
Để phát hành bản mới (tự tăng số phiên bản, build, đăng Release, cập nhật `update.json`):
```
.\release.ps1 -Notes "Mô tả thay đổi"
```
⚠️ Phải build trên **máy tính này**, vì APK được ký bằng `%USERPROFILE%\.android\debug.keystore`.
Mất file này thì điện thoại phải gỡ app rồi cài lại, nên hãy sao lưu nó.

## Lưu ý
- Chặn quảng cáo trái với Điều khoản dịch vụ của YouTube. Chỉ nên dùng cá nhân.
- App không sửa hay can thiệp vào app YouTube chính thức.
