# VMN Launchenr (Android Kotlin)

**VMN Launchenr** là trình khởi chạy (Android Launcher) viết bằng **Kotlin** và **Jetpack Compose**, lấy cảm hứng từ giao diện **Liquid Glass** không viền, tối ưu hóa mượt mà cho màn hình tần số quét cao (**60Hz / 90Hz / 120Hz / 144Hz**).

## Tính năng chính
- **Giao diện Liquid Glass không viền (Edge-to-Edge)**: Hiệu ứng nền mây trôi mượt trên GPU, loại bỏ viền màn hình và đồng hồ/ngày tháng rối mắt.
- **Tối ưu tần số quét cao (60Hz – 144Hz)**: Hỗ trợ cấu hình `displayMode` / `preferredRefreshRate`, vật lý chuyển trang đàn hồi (spring physics) và tùy chọn hiển thị FPS trực tiếp.
- **Định vị icon tự do `(x, y)`**: Kéo thả bất kỳ icon nào đến đúng vị trí mong muốn trên trang màn hình chính mà không bị ép cứng vào ô lưới.
- **Lồng thư mục 2×2 thông minh**: Thả đè một ứng dụng lên ứng dụng khác để tạo thư mục, mở thư mục dạng kính mờ và đưa ứng dụng ra lại màn hình chính bằng nút `↗`.
- **Thanh Dock 4 icon nổi có thể chỉnh sửa**: Nhấn giữ vào chế độ sửa (Edit Mode) để lắc nhẹ, gỡ icon (`×`), thêm nhanh (`+` khi còn trống), sắp xếp lại hoặc kéo thả/hoán đổi 2 chiều với màn hình chính.
- **Quản lý trang động**: Thêm trang mới, xóa trang bất kỳ (tự động chuyển ứng dụng sang trang lân cận an toàn).
- **Cài đặt đầy đủ**:
  - Đổi hình nền từ bộ nhớ thiết bị hoặc 6 mẫu Liquid Glass có sẵn + thanh trượt độ mờ (Blur).
  - Chế độ giao diện: **Tối / Sáng / Tự động**.
  - Lưu trạng thái bền vững bằng `SharedPreferences` + JSON.
- **Tương thích Launcher thật trên Android**: Đã khai báo `android.intent.category.HOME` để đặt làm launcher mặc định.

## Cấu trúc dự án
```text
VMN-Launchenr/
├── .github/workflows/android-ci.yml   # Tự động build APK trên GitHub Actions
├── app/
│   ├── build.gradle.kts
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── java/com/vmn/launchenr/
│       │   ├── MainActivity.kt
│       │   ├── data/LauncherRepository.kt
│       │   ├── model/LauncherModels.kt
│       │   └── ui/
│       │       ├── theme/Theme.kt
│       │       ├── LauncherScreen.kt
│       │       ├── SettingsSheet.kt
│       │       └── AddAppSheet.kt
│       └── res/values/
│           ├── strings.xml
│           └── themes.xml
├── build.gradle.kts
├── gradle.properties
└── settings.gradle.kts
```

## Hướng dẫn Build APK
1. Giải nén tệp `VMN-Launchenr-Android-Kotlin.zip`.
2. Mở **Android Studio** (khuyến nghị bản Ladybug / Meerkat trở lên) và chọn **Open** trỏ tới thư mục `VMN-Launchenr`.
3. Chờ Gradle đồng bộ (Sync) và nhấn **Run** để cài lên thiết bị thật hoặc máy ảo.
4. Đẩy lên GitHub:
   ```bash
   git init
   git add .
   git commit -m "Initial commit: VMN Launchenr Kotlin Android"
   git branch -M main
   git remote add origin https://github.com/<tai-khoan>/VMN-Launchenr.git
   git push -u origin main
   ```
5. GitHub Actions đã tự động biên dịch file `app-debug.apk` ở tab **Actions** để bạn tải về cài đặt ngay trên điện thoại Android.

6. Để cài đặt thành công bạn phải cấp quyền cho phép cài đặt ứng dụng từ bên ngoài , có thể phải tắt Google Play Protect nếu cài đặt không thành công do bị google chặn

7. Ứng dụng có an toàn không ? câu trả lời là hoàn toàn an toàn bạn có thể xem toàn bộ mã nguồn bên trên tôi không bao giờ làm điều đó 

8. Tại sao ứng dụng không có trên kho ứng dụng của Google Play ? tôi chưa có điều kiện đưa lên vì lý do cần một số tiền để đưa lên tôi đang không có số tiền đó tương lai sẽ có thể tôi đưa lên khi có điều kiện , ứng dụng này hoàn toàn đủ điều kiện để đưa lên các kho ứng dụng 