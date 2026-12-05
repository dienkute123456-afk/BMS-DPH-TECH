# App BMS (Android) – hướng dẫn build và thử trên mạch JBD

## Build ra file APK bằng GitHub (không cần cài gì trên máy)
1. Tạo tài khoản miễn phí tại github.com, bấm **New repository**, đặt tên ví dụ `bms-app`, chọn **Private**.
2. Bấm **uploading an existing file**, kéo toàn bộ nội dung thư mục này vào (giữ nguyên thư mục `.github`), bấm **Commit changes**.
3. Vào tab **Actions**: GitHub tự chạy kiểm tra và build. Khoảng 5–8 phút sau có dấu tích xanh.
4. Bấm vào lần chạy đó, kéo xuống mục **Artifacts**, tải `bms-app-debug` (file zip chứa `app-debug.apk`).
5. Chép `app-debug.apk` vào điện thoại Android, mở để cài (cho phép "Cài ứng dụng không rõ nguồn").

Nếu build báo lỗi (dấu X đỏ), mở lần chạy đó, chép phần chữ đỏ gửi lại để sửa.

## Thử trên mạch JBD
1. Tắt app Xiaoxiang / JBD trên mọi điện thoại (BMS chỉ nhận một kết nối).
2. Mở app, cho phép quyền Bluetooth, bấm **Quét**, chọn BMS, bấm **Kết nối**.
3. Kiểm tra theo thứ tự, mỗi bước so với app JBD gốc:
   - Tổng quan và Điện áp cell: số liệu khớp app gốc.
   - Cài đặt → **Đọc thông số**: các giá trị khớp app gốc / JBDTools.
   - Bấm **Xuất ra file** để lưu bản sao lưu trước khi sửa gì.
   - Sửa **một** thông số ít rủi ro (ví dụ Thời gian sáng LED), **Ghi**, rồi đọc lại bằng app gốc.
   - Bật/tắt MOS sạc khi **không** có tải.
4. Các mục gắn nhãn **Thử nghiệm** (hiệu chuẩn, sửa dung lượng) dùng mã lệnh chưa có tài liệu công khai của JBD.
   Chỉ thử sau khi đã sao lưu, và ghi lại kết quả. Trang Thiết bị → Nhật ký giao tiếp có toàn bộ byte gửi/nhận.

## Cấu trúc mã nguồn
- `protocol/Jbd.kt` – khung lệnh, checksum, ghép gói BLE, đọc thông tin cơ bản và điện áp cell.
- `protocol/Params.kt` – bảng thanh ghi cài đặt (theo JBDTools và dự án mã nguồn mở jbdtool).
- `protocol/Profiles.kt` – hồ sơ mạch: Mạch A 3–4S, Mạch B 6–24S, mạch JBD bất kỳ.
  Tên phần cứng `BMSVN-A` / `BMSVN-B` là tạm, đổi khi đặt tên mạch thật.
- `ble/BleClient.kt` – kết nối Bluetooth (dịch vụ FF00, FF01 nhận, FF02 gửi).
- `AppViewModel.kt` – logic app; `ui/` – các màn hình.
- `app/src/test/...` – kiểm tra tự động phần giao thức, chạy mỗi lần build.
