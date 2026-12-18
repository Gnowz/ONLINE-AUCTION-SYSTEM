# HỆ THỐNG ĐẤU GIÁ TRỰC TUYẾN — ONLINE AUCTION SYSTEM (AURELIA 2.0)

Ứng dụng Desktop đấu giá trực tuyến thời gian thực theo kiến trúc Client–Server tập trung, phát triển trên nền tảng **Java 25 LTS** và **OpenJFX 25.0.5.1** với cấu trúc Maven đa module.

## 1. Mô tả bài toán và phạm vi hệ thống

### Bài toán đặt ra

Trong các phiên đấu giá trực tuyến có nhiều người tham gia cùng lúc, hệ thống phải giải quyết đồng thời ba thách thức kỹ thuật cốt lõi:

* **Tính nhất quán và chống xung đột dữ liệu (Concurrency & Race Condition):** Khi hàng chục người mua gửi lệnh đặt giá vào cùng một mili-giây, máy chủ phải tuần tự hóa chính xác từng phiên đấu giá, đảm bảo giá hiện tại và người dẫn đầu luôn hợp lệ mà không làm nghẽn các phiên đấu giá khác đang diễn ra song song.
* **Đấu giá tự động bảo mật trần giá (Proxy / Auto-Bidding):** Người mua cần cơ chế ủy quyền cho máy chủ tự động trả giá cạnh tranh theo bước giá tối thiểu cho tới một hạn mức tối đa bí mật mà không làm lộ hạn mức này cho người bán hay đối thủ.
* **Chống trả giá phút chót (Anti-Sniping) và đồng bộ thời gian thực:** Ngăn chặn hành vi đặt giá ở những giây cuối cùng để tước cơ hội phản hồi của người khác, đồng thời phát thông báo cập nhật giá và thời gian kết thúc mới tức thời tới mọi máy khách đang kết nối.

### Phạm vi hệ thống

* **Kiến trúc mạng tập trung (Authoritative TCP Server):** Toàn bộ dữ liệu nghiệp vụ, kiểm tra quyền hạn, tính toán giá và chuyển trạng thái phiên đấu giá đều do một máy chủ TCP duy nhất nắm giữ. Máy khách JavaFX chỉ hiển thị trạng thái chuẩn từ máy chủ và không dùng dữ liệu cục bộ để thay thế khi mất kết nối.
* **Phân quyền 3 vai trò độc lập:** Quản trị viên (`ADMIN`), Người bán (`SELLER`) và Người đấu giá (`BIDDER`).
* **Quy trình nghiệp vụ khép kín:** Đăng ký/đăng nhập bảo mật, quản lý hồ sơ cá nhân, quản lý danh mục sản phẩm đa chủng loại kèm hình ảnh, lập lịch phiên đấu giá theo múi giờ Việt Nam (`Asia/Ho_Chi_Minh`), đấu giá thủ công, đấu giá tự động, gia hạn chống bắn tỉa, kiểm duyệt quản trị và lưu trữ tệp bền vững an toàn giao dịch.
* **Linh hoạt mô hình triển khai:** Hỗ trợ chế độ **Host / Join** ngay trên giao diện ứng dụng (qua mạng LAN, Wi-Fi, Radmin VPN hoặc TCP Tunnel) cũng như chế độ **Standalone Headless Server** chạy độc lập bằng dòng lệnh.

## 2. Công nghệ sử dụng, môi trường chạy và yêu cầu cài đặt

### Công nghệ và thư viện sử dụng

| Thành phần | Công nghệ / Phiên bản | Vai trò trong hệ thống |
| :--- | :--- | :--- |
| Ngôn ngữ & Runtime | **Java 25 LTS** (`release 25`) | Ngôn ngữ phát triển toàn bộ Backend, Engine và Desktop Client |
| Giao diện người dùng | **OpenJFX / JavaFX 25.0.5.1** | Xây dựng giao diện FXML, Controls, Graphics và hệ thống thiết kế CSS |
| Quản lý dự án & Build | **Apache Maven 3.9+** | Quản lý phụ thuộc và biên dịch cấu trúc 7 module |
| Giao tiếp mạng | **Java TCP Sockets** | Truyền nhận thông điệp JSON phân tách theo dòng (newline-delimited JSON) và đẩy sự kiện thời gian thực |
| Xử lý JSON | **Google Gson 2.13.1** | Tuần tự hóa và giải mã gói tin `Request` / `Response` |
| Bảo mật mật khẩu | **PBKDF2WithHmacSHA256** | Băm mật khẩu một chiều (210.000 vòng lặp, salt ngẫu nhiên 16 byte, khóa 256-bit) |
| Xử lý tiền tệ & thời gian | `BigDecimal` & `java.time.Instant` | Tính toán tiền tệ chính xác tuyệt đối (VNĐ) và lưu trữ mốc thời gian chuẩn UTC |
| Kiểm thử tự động | **JUnit Jupiter 5.14.5** | Kiểm thử đơn vị, chịu tải đa luồng, giao diện JavaFX và tích hợp toàn trình |
| Đóng gói phân phối | **JDK 25 `jpackage`** | Đóng gói bản chạy độc lập Windows x64 (`AureliaAuction.exe`) kèm runtime Java 25 |

### Môi trường chạy và yêu cầu cài đặt

* **Hệ điều hành:** Windows 10 / Windows 11 (64-bit) được tối ưu chính thức; tương thích đầy đủ với macOS và Linux có môi trường đồ họa X11/Wayland khi chạy qua Maven.
* **Yêu cầu khi biên dịch và chạy từ mã nguồn:**
  1. Cài đặt **JDK 25 LTS** và cấu hình biến môi trường `JAVA_HOME` trỏ tới thư mục JDK 25, thêm `%JAVA_HOME%\bin` vào `PATH`.
  2. Cài đặt **Apache Maven 3.9 trở lên** và thêm thư mục `bin` của Maven vào `PATH`.
  3. Có kết nối Internet ở lần biên dịch đầu tiên để Maven tải các gói thư viện từ Maven Central.
* **Yêu cầu khi chạy bản đóng gói Windows (`dist\AureliaAuction\AureliaAuction.exe`):** Máy người dùng cuối **không cần** cài đặt sẵn JDK hay JavaFX SDK.
* **Yêu cầu mạng & Tường lửa:** Mở cổng **TCP `5000`** (hoặc cổng tùy chỉnh trong `auction.properties`) trên Windows Defender Firewall của máy đóng vai trò Server/Host khi kết nối nhiều máy.
* **Tùy chọn đóng gói bộ cài đặt `.exe`:** Cài thêm **WiX Toolset** (phiên bản 3.14+ hoặc 4/5) nếu muốn xuất tệp trình cài đặt Windows có tạo sẵn biểu tượng Start Menu và Desktop.

## 3. Cấu trúc thư mục và các module chính

Dự án được tổ chức thành 7 module Maven tách biệt rõ ràng theo trách nhiệm kiến trúc cùng các tệp cấu hình, kịch bản vận hành ở thư mục gốc:

| Thư mục / Module | Trách nhiệm kiến trúc và các lớp tiêu biểu |
| :--- | :--- |
| `pom.xml` | Tệp cấu hình Maven gốc quản lý phiên bản đồng nhất (`2.0.0`), cấu hình trình biên dịch Java 25 và Surefire cho toàn dự án |
| `common/` | Chứa mô hình miền dùng chung (`Auction`, `Bid`, `AutoBidConfig`, `AuctionUpdate`, `User`, `Item`), các kiểu liệt kê (`CommandType`, `AuctionStatus`, `BidType`, `UserRole`), ngoại lệ nghiệp vụ và `JsonCodec` |
| `user-and-product/` | Quản lý tài khoản, xác thực `UserManager`, băm mật khẩu `PasswordHasher`, khởi tạo người dùng `UserFactory` và dịch vụ danh mục sản phẩm `ProductService` (hỗ trợ ảnh Base64 tối đa 1 MB) |
| `engine/` | Lõi nghiệp vụ đấu giá gồm quản lý khóa theo từng phiên `AuctionLockManager`, thuật toán đấu giá tự động `ProxyBidEngine`, chính sách gia hạn `AntiSnipingPolicy`, dịch vụ đặt giá `BidService` và `AuctionEventPublisher` |
| `storage/` | Lưu trữ tệp nguyên tử có sao lưu phục hồi `FileStorageService` (`users.dat`, `items.dat`, `auctions.dat`, `bids.dat`, `autobids.dat`), quản lý thư mục ứng dụng & di chuyển dữ liệu `DataDirectoryManager`, kiểm tra toàn vẹn `DataIntegrityChecker` |
| `server-and-networking/` | Máy chủ TCP đa luồng `SocketServer`, quản lý kết nối `ClientHandler` / `ClientManager`, phiên đăng nhập `SessionManager`, bộ lập lịch trạng thái tự động `AuctionLifecycleScheduler`, bộ xử lý lệnh `AuctionRequestHandler` và điểm vào `ServerMain` |
| `client/` | Ứng dụng Desktop JavaFX 25 (`AuctionApp`, `AuctionClientLauncher`), quản lý cấu hình `AppConfigService`, kết nối mạng bất đồng bộ & heartbeat `SocketClient` / `AuctionApiClient`, 8 màn hình FXML + Controller, bảng đấu giá ảo hóa `AuctionDetailPane` và thiết kế `app.css` |
| `integration-tests/` | Bộ kiểm thử tích hợp xuyên module `EndToEndAuctionSystemTest` mô phỏng máy chủ Host và nhiều máy khách TCP kết nối đồng thời tranh giá thủ công, tự động và gia hạn Anti-Sniping |
| `packaging/` | Chứa biểu tượng ứng dụng `icons/aurelia-icon.ico` và kịch bản đóng gói bản phân phối Windows `package-windows.ps1` |
| `run-client.ps1` | Kịch bản PowerShell tự động biên dịch các module phụ thuộc và khởi chạy ngay ứng dụng JavaFX 25 |
| `auction.properties.example` | Tệp mẫu cấu hình chế độ khởi động (`SELECT`, `HOST`, `JOIN`), địa chỉ máy chủ, cổng TCP, thư mục dữ liệu và múi giờ |

## 4. Câu lệnh dòng lệnh để chạy chương trình

Mở **PowerShell** (trên Windows) hoặc Terminal tại thư mục gốc của dự án (thư mục chứa `pom.xml` gốc):

* **Kiểm tra phiên bản Java 25 và Maven:**

  ```powershell
  java -version
  mvn -version
  ```

* **Biên dịch toàn bộ 7 module và chạy đầy đủ 53 bài kiểm thử tự động:**

  ```powershell
  mvn clean verify
  ```

* **Biên dịch nhanh và cài đặt các module vào kho Maven cục bộ (bỏ qua bước chạy test):**

  ```powershell
  mvn clean install -DskipTests
  ```

* **Khởi chạy nhanh ứng dụng Desktop bằng kịch bản PowerShell (tự động build và mở giao diện):**

  ```powershell
  .\run-client.ps1
  ```

* **Khởi chạy trực tiếp giao diện Client bằng lệnh Maven (sau khi đã chạy `mvn clean install -DskipTests`):**

  ```powershell
  mvn -pl client javafx:run
  ```

* **Khởi chạy máy chủ TCP độc lập không giao diện (Standalone Server ở cổng mặc định `5000`):**

  ```powershell
  mvn -f server-and-networking/pom.xml org.codehaus.mojo:exec-maven-plugin:3.5.0:java "-Dexec.mainClass=com.auction.server.ServerMain"
  ```

* **Đóng gói ứng dụng Windows x64 độc lập kèm runtime Java 25 (`dist\AureliaAuction\AureliaAuction.exe`):**

  ```powershell
  .\packaging\package-windows.ps1
  ```

  *(Thêm tham số `-BuildInstaller` nếu máy đã cài WiX Toolset để xuất thêm bộ cài đặt `.exe`).*

## 5. Hướng dẫn chạy Server và Client theo thứ tự cụ thể

Hệ thống hỗ trợ hai cách vận hành chuẩn. Trước khi chạy lần đầu tiên, hãy thực hiện **Bước chuẩn bị tài khoản Admin** dưới đây trên máy đóng vai trò Server/Host.

### Bước chuẩn bị (Chỉ làm 1 lần đầu tiên trên máy Server / Host) — Khởi tạo tài khoản Admin

Để đảm bảo an toàn bảo mật, hệ thống không nhúng mật khẩu mặc định trong mã nguồn. Trong cửa sổ PowerShell dùng để bật Server hoặc Host lần đầu, chạy 3 lệnh đặt biến môi trường sau:

```powershell
$env:AUCTION_ADMIN_USERNAME = "admin"
$env:AUCTION_ADMIN_PASSWORD = "AdminPassword123!"
$env:AUCTION_ADMIN_EMAIL = "admin@auction.local"
```

Ngay khi Server/Host khởi động, tài khoản `admin` sẽ được băm mật khẩu bằng PBKDF2 và lưu vĩnh viễn vào `users.dat`. Từ các lần chạy sau, không cần nhập lại 3 biến này.

### Cách A: Chạy theo mô hình Host / Join ngay trên giao diện Desktop (Khuyên dùng)

1. **Bước 1 — Biên dịch dự án:** Tại thư mục gốc, chạy lệnh `mvn clean install -DskipTests` (hoặc bỏ qua nếu dùng thẳng `.\run-client.ps1` ở bước 2).
2. **Bước 2 — Khởi động máy Host (Server + Client 1):**
   * Trong cùng cửa sổ PowerShell (đã đặt biến môi trường Admin ở lần đầu), chạy:

     ```powershell
     .\run-client.ps1
     ```
   * Tại màn hình chào mừng của ứng dụng, chọn **Host Authority**.
   * Ứng dụng sẽ tự khởi động máy chủ TCP nhúng ở cổng `5000`, tự kết nối giao diện của máy Host vào `127.0.0.1:5000` và hiển thị danh sách địa chỉ IPv4 LAN / Radmin VPN của máy Host. Nếu Windows Firewall hỏi quyền truy cập mạng, nhấn **Allow access**.
3. **Bước 3 — Khởi động các Client tham gia (Client 2, Client 3...):**
   * **Nếu mở thêm Client trên cùng một máy tính để kiểm thử:** Mở một cửa sổ PowerShell thứ hai tại thư mục gốc và chạy `mvn -pl client javafx:run`. Tại màn hình khởi động, chọn **Join Remote Host**, nhập địa chỉ `127.0.0.1` và cổng `5000`, sau đó nhấn kết nối.
   * **Nếu kết nối từ máy tính khác:** Đảm bảo máy khách nối cùng mạng Wi-Fi/LAN hoặc cùng phòng Radmin VPN (hoặc qua địa chỉ TCP Tunnel `ngrok` / `playit.gg`), mở ứng dụng, chọn **Join Remote Host**, nhập **địa chỉ IP của máy Host** và cổng `5000`, rồi nhấn kết nối.
4. **Bước 4 — Thực hiện nghiệp vụ:** Đăng nhập tài khoản `admin`, hoặc bấm **Create Account** để đăng ký tài khoản vai trò `SELLER` (tạo sản phẩm, mở phiên đấu giá) và các tài khoản `BIDDER` (đặt giá thủ công / đặt giá tự động cạnh tranh trực tiếp).

### Cách B: Chạy Server dòng lệnh độc lập trước, mở các giao diện Client sau

1. **Bước 1 — Biên dịch toàn bộ module:**

   ```powershell
   mvn clean install -DskipTests
   ```
2. **Bước 2 — Bật Server độc lập trước (Cửa sổ PowerShell số 1):**

   ```powershell
   mvn -f server-and-networking/pom.xml org.codehaus.mojo:exec-maven-plugin:3.5.0:java "-Dexec.mainClass=com.auction.server.ServerMain"
   ```

   Chờ đến khi màn hình in thông báo `Auction server is listening on port 5000`. *(Lưu ý: Khi Server độc lập đã chiếm cổng `5000`, các cửa sổ giao diện mở sau chỉ chọn **Join Remote Host**, không chọn **Host Authority** trên cùng cổng `5000`).*
3. **Bước 3 — Bật lần lượt các giao diện Client sau khi Server đã sẵn sàng (Cửa sổ PowerShell số 2, số 3...):**

   ```powershell
   mvn -pl client javafx:run
   ```

   Trên mỗi cửa sổ ứng dụng, chọn **Join Remote Host**, nhập `127.0.0.1` (nếu chạy cùng máy với Server) hoặc IP của máy chạy Server kèm cổng `5000` để bắt đầu phiên làm việc.

## 6. Danh sách chức năng đã hoàn thành

* **Đăng ký, Xác thực và Quản lý Tài khoản:**
  * Đăng ký tài khoản mới cho vai trò `BIDDER` và `SELLER` với kiểm tra định dạng dữ liệu đầu vào chặt chẽ.
  * Đăng nhập, đăng xuất theo phiên TCP (`ClientSession`), xác thực danh tính người dùng hoàn toàn ở phía máy chủ (không tin cậy ID do máy khách tự gửi).
  * Băm mật khẩu an toàn chuẩn `PBKDF2WithHmacSHA256`, hỗ trợ nút ẩn/hiện mật khẩu trực quan, cập nhật hồ sơ cá nhân, đổi mật khẩu và xem tổng hợp hoạt động đấu giá cá nhân.
* **Quản lý Danh mục Sản phẩm & Hình ảnh (Seller Studio):**
  * Thêm mới, chỉnh sửa, xóa sản phẩm theo 3 phân nhóm (`ElectronicItem`, `VehicleItem`, `OtherItem`) với các thuộc tính chuyên biệt.
  * Tải lên hình ảnh sản phẩm (PNG, JPG/JPEG, WebP dung lượng tối đa 1 MB), đồng bộ qua máy chủ dưới dạng Base64 và tối ưu bộ nhớ đệm hiển thị (`ImageCache`).
  * Ràng buộc toàn vẹn: tự động khóa chỉnh sửa/xóa đối với sản phẩm đã gắn vào phiên đấu giá.
* **Lập lịch và Quản lý Vòng đời Phiên đấu giá:**
  * Tạo phiên đấu giá với giá khởi điểm, bước giá tối thiểu và bộ chọn ngày giờ chuẩn định dạng Việt Nam (`dd/MM/yyyy` và `HH:mm` 24 giờ theo `Asia/Ho_Chi_Minh`), tự động quy đổi sang chuẩn UTC `Instant`.
  * Bộ lập lịch máy chủ `AuctionLifecycleScheduler` tự động kích hoạt chuyển trạng thái `OPEN` -> `RUNNING` -> `FINISHED` theo thời gian thực ngay cả khi không có thao tác từ giao diện, đồng thời phát thông báo cập nhật tới toàn bộ máy khách.
* **Đấu giá Thủ công và Giao diện Chi tiết Ảo hóa (`AuctionDetailDialog`):**
  * Hỗ trợ đặt giá nhanh bằng cả nút bấm lẫn phím `Enter`, khóa chống gửi trùng yêu cầu khi đang chờ phản hồi mạng và giữ nguyên hộp thoại mở để theo dõi diễn biến trực tiếp.
  * Lịch sử trả giá sử dụng `ListView` ảo hóa hiển thị mượt mà trên 1.000+ lượt đặt giá, giữ thanh đặt giá và bảng cấu hình Auto-Bid luôn cố định ở cạnh dưới màn hình.
  * Chặn người bán tự đặt giá vào sản phẩm của chính mình và kiểm tra chặt chẽ điều kiện bước giá tối thiểu.
* **Đấu giá Tự động — Proxy Bidding (`ProxyBidEngine`):**
  * Cho phép `BIDDER` thiết lập, nâng/hạ hạn mức tối đa hoặc hủy cấu hình đấu giá tự động trên từng phiên đang diễn ra.
  * Tự động tính toán mức giá công khai thấp nhất đủ để dẫn đầu dựa trên bước giá tối thiểu, hỗ trợ cạnh tranh trực tiếp giữa nhiều Auto-Bid với nhau và giữa Auto-Bid với đặt giá thủ công.
  * Giải quyết hòa hạn mức tất định (ưu tiên cấu hình đăng ký hợp lệ sớm hơn) và bảo mật tuyệt đối hạn mức trần trong `autobids.dat` (không bao giờ xuất hiện trong lịch sử công khai, gói tin broadcast hay nhật ký hệ thống).
* **Xử lý Đấu giá Đồng thời & Gia hạn Chống bắn tỉa (Anti-Sniping):**
  * Cơ chế khóa có đếm tham chiếu theo từng phiên `AuctionLockManager` đảm bảo an toàn đa luồng tuyệt đối trong cùng một phiên và xử lý song song không nghẽn giữa các phiên độc lập, kèm cơ chế khôi phục trạng thái (rollback) khi gặp lỗi ghi đĩa.
  * Tự động gia hạn thêm **120 giây** mỗi khi có lượt trả giá hợp lệ xuất hiện trong **30 giây cuối cùng** của phiên đấu giá, lưu số lần gia hạn và phát sự kiện `AUCTION_EXTENDED` tức thời tới tất cả người tham gia.
* **Phân hệ Quản trị Hệ thống (Admin Dashboard):**
  * Quản lý danh sách người dùng (xóa tài khoản không vướng ràng buộc lịch sử phiên), kiểm duyệt/gỡ bỏ sản phẩm vi phạm, hủy các phiên đấu giá sắp diễn ra (`OPEN`) và giám sát chỉ số sức khỏe máy chủ cùng kiểm tra toàn vẹn dữ liệu (`DataIntegrityChecker`).
* **Hạ tầng Mạng, Cấu hình, Di chuyển Dữ liệu & Đóng gói:**
  * Tệp cấu hình `auction.properties` hỗ trợ 3 chế độ `SELECT`, `HOST`, `JOIN`, kiểm tra kết nối định kỳ `PING` mỗi 15 giây, màn hình chẩn đoán lỗi mạng/tường lửa rõ ràng (tuyệt đối không tự tạo máy chủ cục bộ giả khi kết nối Join thất bại).
  * Tự động quản lý dữ liệu tại `%LOCALAPPDATA%\OnlineAuctionSystem\data` cho bản cài đặt Windows và di chuyển an toàn dữ liệu cũ từ `./data` kèm bản sao lưu có gắn nhãn thời gian.

## 7. Video demo

* **Liên kết Video Demo:** `https://drive.google.com/file/d/1qUoUpvRzY5lxkRzsxaiW4gFpoEKozmb9/view?usp=sharing`
* **Nội dung kịch bản minh họa trong video:**
  1. Khởi động máy chủ Host (kèm tài khoản `ADMIN`) và kết nối nhiều cửa sổ / máy khách qua TCP ở chế độ **Join Remote Host**.
  2. Đăng nhập tài khoản `SELLER`, thêm sản phẩm mới kèm hình ảnh và lên lịch mở phiên đấu giá theo giờ Việt Nam (`Asia/Ho_Chi_Minh`).
  3. Nhiều tài khoản `BIDDER` cùng mở màn hình chi tiết phiên đấu giá, thực hiện đặt giá thủ công và cấu hình **Đấu giá tự động (Proxy Auto-Bid)** cạnh tranh thời gian thực.
  4. Minh họa cơ chế **Anti-Sniping** tự động cộng thêm `120 giây` khi có lượt trả giá trong `30 giây` cuối và đồng bộ đồng hồ đếm ngược trên mọi máy khách.
  5. Minh họa kết thúc phiên đấu giá tự động qua `AuctionLifecycleScheduler` và các thao tác kiểm duyệt, chẩn đoán toàn vẹn dữ liệu trên màn hình **Admin Dashboard**.
