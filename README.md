# HuangMPPParser

Chương trình Java độc lập sử dụng thư viện **MPXJ** để đọc và trích xuất dữ liệu tiến độ từ file Microsoft Project (`.mpp`) sang định dạng JSON chuẩn hóa (ISO 8601), phục vụ xử lý dữ liệu đầu vào cho hệ thống **Huang Build**.

> **Phạm vi giai đoạn hiện tại:** Chạy cục bộ (CLI) trên Windows, xuất file JSON vào thư mục `output`. Không triển khai API, không kết nối Supabase hoặc Vercel, không chỉnh sửa mã nguồn Huang Build.

---

## 1. Công nghệ sử dụng

- **Java:** Biên dịch chuẩn **Java 21** (`--release 21`, tương thích JDK 21 trở lên).
- **Build tool:** Apache Maven.
- **Đọc file MPP:** `net.sf.mpxj:mpxj:16.11.0` (Maven Central, package `org.mpxj.*`).
- **Xuất JSON:** Jackson `2.22.4` (`jackson-databind`, `jackson-datatype-jsr310`).
- **Kiểm thử:** JUnit 5 (`5.14.5`).

---

## 2. Cấu trúc thư mục dự án

```text
Huang MPP Parser/
├── pom.xml
├── README.md
├── output/                                      # Tự động tạo khi chạy CLI
├── target/
│   └── HuangMPPParser.jar                       # File JAR độc lập (uber-JAR) sau khi build
└── src/
    ├── main/java/com/huangbuild/mpp/
    │   ├── HuangMPPParserApp.java               # Entry point CLI
    │   ├── io/
    │   │   ├── JsonOutputWriter.java            # Xuất JSON UTF-8, ISO 8601, chống ghi đè file gốc
    │   │   └── WindowsPathResolver.java         # Khôi phục đường dẫn tiếng Việt Unicode trên Windows CLI
    │   ├── model/
    │   │   ├── AssignmentData.java              # Phân bổ nguồn lực (Resource Assignment)
    │   │   ├── CalendarData.java                # Lịch làm việc & ngày nghỉ ngoại lệ
    │   │   ├── DurationData.java                # Thời lượng (value, unit, display)
    │   │   ├── ParseResult.java                 # Cấu trúc JSON gốc
    │   │   ├── ProjectData.java                 # Thông tin chung dự án
    │   │   ├── RelationData.java                # Quan hệ công việc (FS, SS, FF, SF + lag)
    │   │   ├── ResourceData.java                # Nguồn lực (nhân lực, máy móc, vật tư, chi phí)
    │   │   ├── TaskData.java                    # Công việc & cây WBS
    │   │   ├── TimephasedAssignmentData.java    # Phân bổ theo thời gian của từng assignment
    │   │   ├── TimephasedDailyData.java         # Phân bổ chi tiết theo ngày (nếu file có dữ liệu)
    │   │   └── TimephasedSegmentData.java       # Khối dữ liệu timephased gốc từ MPXJ
    │   └── parser/
    │       ├── MppParserService.java            # Đọc file MPP/MS Project và xử lý lỗi
    │       ├── ProjectDataExtractor.java        # Trích xuất dữ liệu từ ProjectFile -> ParseResult
    │       └── TimephasedExtractor.java         # Trích xuất Timephased Assignment từ MPXJ
    └── test/java/com/huangbuild/mpp/
        ├── HuangMPPParserAppTest.java           # Kiểm thử CLI & chống ghi đè
        ├── MppParserServiceTest.java            # Kiểm thử đọc file thật & các trường hợp lỗi
        └── ProjectDataExtractorTest.java        # Kiểm thử WBS nhiều cấp, quan hệ, nguồn lực, timephased, thiếu baseline/resource
```

---

## 3. Biên dịch và đóng gói

Mở PowerShell / Command Prompt tại thư mục dự án và chạy:

```powershell
mvn clean package
```

Sau khi biên dịch thành công, file JAR độc lập (đã tích hợp sẵn MPXJ, Jackson và các thư viện phụ thuộc) được tạo tại:

```text
target\HuangMPPParser.jar
```

Để chỉ chạy bộ kiểm thử tự động:

```powershell
mvn test
```

---

## 4. Cách chạy chương trình

### Chạy cơ bản (xuất vào thư mục `.\output`)

```powershell
java -jar target\HuangMPPParser.jar "D:\DuLieu\TienDo.mpp"
```

Hoặc nếu sao chép file `target\HuangMPPParser.jar` ra thư mục hiện tại:

```powershell
java -jar HuangMPPParser.jar "D:\DuLieu\TienDo.mpp"
```

Kết quả sẽ được lưu tại `.\output\TienDo.json` (giữ nguyên tên file gốc, không bao giờ ghi đè file đầu vào).

### Các tùy chọn dòng lệnh

| Tham số | Mô tả |
|---|---|
| `-o, --output <dir>` | Chỉ định thư mục xuất file JSON (mặc định: `./output`). |
| `-p, --password <pwd>` | Mật khẩu mở file `.mpp` nếu file được đặt mật khẩu bảo vệ. |
| `--input-env <VAR>` | Đọc đường dẫn file từ biến môi trường (hỗ trợ đầy đủ Unicode trên Windows). |
| `-h, --help` | Hiển thị hướng dẫn sử dụng. |

Ví dụ:

```powershell
java -jar target\HuangMPPParser.jar "D:\DuLieu\TienDo.mpp" --output "D:\KetQua" --password "matkhau"
```

### Mã thoát (Exit codes)

- `0`: Đọc file và xuất JSON thành công.
- `1`: Tham số dòng lệnh không hợp lệ.
- `2`: Không tìm thấy file, file rỗng, file lỗi, sai mật khẩu hoặc định dạng không được MPXJ hỗ trợ.
- `3`: Lỗi ghi file JSON đầu ra.

---

## 5. Cấu trúc file JSON đầu ra

File JSON sử dụng mã hóa **UTF-8**, ngày giờ theo chuẩn **ISO 8601** (ví dụ `2026-03-02T08:00:00`), giữ nguyên giá trị `null` hoặc danh sách rỗng `[]` cho các trường không tồn tại trong file MPP (không tự suy diễn dữ liệu):

```json
{
  "metadata": {
    "parserName": "HuangMPPParser",
    "parserVersion": "1.0.0",
    "mpxjVersion": "16.11.0",
    "sourceFile": "D:\\DuLieu\\TienDo.mpp",
    "parsedAt": "2026-12-03T18:55:00+07:00"
  },
  "project": {
    "name": "...",
    "startDate": "2026-03-02T08:00:00",
    "finishDate": "2026-05-29T17:00:00",
    "statusDate": "2026-03-15T17:00:00",
    "defaultCalendar": { "..." },
    "calendars": []
  },
  "tasks": [],
  "relations": [],
  "resources": [],
  "assignments": [],
  "timephasedData": [],
  "warnings": [],
  "errors": []
}
```

---

## 6. Lưu ý và hạn chế hiện tại

1. **Định dạng `.mpp` chỉ hỗ trợ đọc:** Thư viện MPXJ chỉ hỗ trợ đọc file nhị phân `.mpp` (MS Project 98 / 2000–2003 / 2007 / 2010–2024), không hỗ trợ ghi ngược lại file `.mpp`.
2. **Dữ liệu Timephased Assignment:** Chỉ được trích xuất khi file `.mpp` thực sự có khối dữ liệu timephased (raw timephased work/cost). Nếu assignment không có dữ liệu timephased trong file, chương trình không tự suy diễn mà ghi nhận cảnh báo trong `warnings`. Khoảng thời gian phân bổ theo ngày (`dailyDistribution`) được giới hạn tối đa 3.650 ngày (10 năm) cho mỗi assignment để tránh lỗi dữ liệu ngày bất thường gây tràn bộ nhớ.
3. **Phân biệt nhân lực và máy móc:** Microsoft Project mặc định gộp cả nhân lực và máy móc vào loại `WORK` (hoặc `NON_LABOR` nếu xuất từ Primavera P6/công cụ khác). Chương trình xuất nguyên trạng các trường `type`, `group`, `code`, `materialLabel` để Huang Build phân loại theo quy ước nghiệp vụ.
4. **Nhiều Baseline (Baseline 1–10):** Hiện tại chương trình trích xuất Baseline chính (Baseline 0: `baselineStart`, `baselineFinish`, `baselineDuration`, `baselineWork`, `RAW_TIMEPHASED_BASELINE_WORK(0)`). Các Baseline phụ 1–10 chưa được tách ra trường riêng.
5. **Trường tùy biến (Enterprise/Custom Fields: Text1–30, Number1–20, Cost/Earned Value, Subproject liên kết ngoài):** Chưa đưa vào schema giai đoạn 1; có thể mở rộng dễ dàng trong `ProjectDataExtractor` khi Huang Build có yêu cầu cụ thể.
6. **File `.mpp` mã hóa nâng cao:** MPXJ hỗ trợ mật khẩu đọc tiêu chuẩn qua `--password`, tuy nhiên một số file bị mã hóa ở cấp độ hệ thống/DRM (Microsoft Information Protection) sẽ không thể đọc được.
