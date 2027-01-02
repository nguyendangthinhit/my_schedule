# Ghi chú: dữ liệu, đồng bộ, giao diện web và app

Trạng thái: **user đã duyệt 2027-01-02** (D-45), được code. Đã lên mạng tới đâu: xem mục 7. Trước đây hoãn tới sau 15/02/2027 (D-30), user đưa lên làm ngay 2027-01-02.
Người đọc: agent ở repo `Agent` (làm server và web: mục 2, 3, 4, 6) và trợ lý code của app `my_schedule` (mục 2, 3, 5, 6). App chỉ bắt đầu sau khi server đã lên mạng (mục 7).
Nguồn: mã ngày 2027-01-02 của `calendar-agent/`, `agent-core/` và app `my_schedule` (`1403a63`, Room v10); `calendar-sync-my-schedule.md` (doc 14), `calendar-data-model.md` (doc 13); thẻ Trello "App ghi chú có AI + tích hợp Dot".

## 1. Tóm tắt

Một kho ghi chú, xem và sửa được ở hai nơi:

| Nơi | Là gì | Khi mất mạng |
|---|---|---|
| Web | Trang riêng `/notes` trên web của agent chính, mở ở laptop | Chỉ xem được phần đã tải; chưa lưu được |
| App `my_schedule` | Màn "Ghi chú" riêng | Xem và viết bình thường, có mạng thì tự đẩy lên |

```
 App my_schedule (Room) ──┐
                          ├─ HTTPS /sync/v1, bảng `notes` ──▶ Agent lịch (Cloudflare) ──▶ Supabase
 Web /notes ─▶ lõi Python ┘
```

- Bản gốc nằm ở Supabase. App và web không nối thẳng với nhau, nên laptop tắt thì app vẫn đồng bộ.
- Dùng lại đường đồng bộ lịch đang chạy, chỉ thêm một bảng.
- Chủ tự gõ nên lưu ngay, không qua bước duyệt. Luật duyệt (D-02) áp cho việc agent làm thay chủ.

**Bản đầu có:** tiêu đề, nội dung chữ thường, nhãn, ghim, tìm kiếm, thùng rác, tự lưu.
**Bản đầu chưa có:** AI đọc ghi chú, Dot, ảnh và file đính kèm, danh sách đánh dấu, chữ đậm nghiêng, hẹn giờ nhắc, chia sẻ. Muốn nhắc giờ thì thêm vào lịch.

## 2. Dữ liệu

### 2.1 Bảng `notes` trên server

Bảng độc lập, không có khoá ngoại.

| Cột | Kiểu | Ghi chú |
|---|---|---|
| `id` | UUID | Nơi tạo ghi chú tự sinh |
| `title` | text, tối đa 200 ký tự | Bắt buộc gửi, được để `""` |
| `body` | text, tối đa 20.000 ký tự | Bắt buộc gửi, được để `""`. Chữ thường, giữ xuống dòng |
| `label` | text, 1-40 ký tự, hoặc null | Một ghi chú một nhãn. Không có bảng nhãn riêng: danh sách nhãn lấy từ các ghi chú đang có |
| `is_pinned` | bool | Ghim lên đầu |
| `created_at` | epoch ms UTC | |
| `updated_at` | epoch ms UTC | Đổi ở **mọi** lần sửa, kể cả ghim và xoá |
| `deleted_at` | epoch ms UTC hoặc null | Có giá trị là đang ở thùng rác |
| `server_updated_at` | timestamptz | Server tự đặt, dùng làm con trỏ kéo về |

- Ghi chú chưa xoá phải có ít nhất một ký tự khác khoảng trắng ở tiêu đề hoặc nội dung.
- Mỗi lần sửa: `updated_at = max(giờ hiện tại, updated_at đang có + 1)`. Nhờ vậy mốc luôn tăng dù đồng hồ máy chạy chậm.
- Hai nhãn giống nhau khi bỏ khoảng trắng hai đầu và không phân biệt hoa thường là cùng một nhãn.

### 2.2 Xoá

| Thao tác | Ghi gì |
|---|---|
| Xoá | Đặt `deleted_at`, giữ nguyên chữ. Ghi chú vào Thùng rác |
| Khôi phục | `deleted_at = null` |
| Xoá hẳn (chỉ có trong Thùng rác, phải hỏi lại) | Giữ `deleted_at`, đặt `title = ""`, `body = ""`, `label = null` |

Dòng đã xoá hẳn còn lại một vỏ rỗng để máy khác biết mà xoá theo; web và app **không hiện** nó ở đâu cả. Không tự dọn Thùng rác theo thời gian.

## 3. Đồng bộ

Dùng `/sync/v1/push`, `/pull`, `/status` và các mã lỗi của doc 14 mục 3. Phần dưới chỉ ghi chỗ **khác** với lịch.

### 3.1 Vì sao phải khác

Lịch dùng luật "bản sửa sau thắng", bản kia mất. Với ghi chú, mất bản kia có thể là mất cả đoạn văn vừa gõ. Vì vậy: **hai nơi cùng sửa một ghi chú thì giữ cả hai bản**.

### 3.2 Đẩy lên

Mỗi dòng gửi đủ các cột ở mục 2.1 (trừ `server_updated_at`), thêm một trường:

- `base_updated_at`: `updated_at` của bản server mà máy này đã thấy gần nhất; null nếu ghi chú chưa từng lên server. Server chỉ dùng để so, không lưu.
- Trường đang null (`label`, `deleted_at`, `base_updated_at`) được bỏ trống như app đang làm; server hiểu thiếu là null, **không** phải "giữ nguyên".

| Trường hợp | Kết quả |
|---|---|
| Server chưa có `id` này | `applied`, chèn mới |
| Có, `base_updated_at` bằng `updated_at` trên server, và `updated_at` gửi lên lớn hơn | `applied`, ghi đè |
| Có, không thoả dòng trên | `stale`, không ghi, trả kèm `server_row` |
| Thiếu trường bắt buộc / sai dữ liệu, quá dài, rỗng | `rejected` với `missing_field` / `invalid_value` |

Ví dụ:

```json
{ "table": "notes", "rows": [ {
  "id": "0b8e7c1e-5a0f-4a55-9a53-0d6a3f1c2b11",
  "title": "Ý tưởng video", "body": "Mở đầu bằng câu hỏi...", "label": "Kênh MXH",
  "is_pinned": false, "created_at": 1798880000000, "updated_at": 1798880600000,
  "deleted_at": null, "base_updated_at": 1798880300000
} ] }
```

### 3.3 Khi nhận `stale`

App và web theo cùng bảng này (bản 2, user duyệt 2027-01-02). Đổi thì đổi cả hai bên.

**Bản gốc** là bản server mà máy này đã thấy gần nhất, tức là bản có `updated_at = base_updated_at`. Máy phải nhớ thêm **chữ** (tiêu đề, nội dung, nhãn; nhớ dấu băm cũng đủ) và **ghim** của bản gốc. Ghi chú chưa từng lên server thì không có bản gốc: coi như cả hai bên đều đã đổi chữ.

Xét lần lượt, dừng ở dòng đầu tiên đúng:

| # | Điều kiện | Làm gì |
|---|---|---|
| 1 | `server_row.updated_at` bằng một lần gửi trước chưa có câu trả lời; hoặc bằng lần gửi này **và** giống hệt về chữ, ghim, `deleted_at` | Là lần lưu của mình. Coi như `applied` cho lần gửi đó; đã gõ thêm thì lần đẩy sau dùng nó làm bản gốc |
| 2 | `server_row.updated_at` **nhỏ hơn** `base_updated_at` | Server vừa khôi phục từ bản sao lưu cũ. Giữ nguyên bản ở máy (kể cả đang xoá), lấy bản server làm bản gốc, đẩy lại |
| 3 | Bản ở máy chưa sửa gì (`updated_at` bằng `base_updated_at`) | Lấy bản server |
| 4 | Bản ở máy đang xoá | Lấy bản server. Nếu chữ ở máy khác bản gốc, khác bản server và không rỗng: giữ thành bản trùng **nằm sẵn trong Thùng rác** |
| 5 | Bản server đã xoá hẳn (vỏ rỗng), bản ở máy còn sống | Chữ ở máy thành bản trùng, lấy bản server cho ghi chú gốc |
| 6 | Chữ ở máy giống bản gốc hoặc giống bản server | Lấy bản server, kể cả khi nó đang ở Thùng rác. Server còn sống thì gộp ghim |
| 7 | Chữ trên server giống bản gốc, và bản server còn sống | Nơi khác chỉ đổi ghim: giữ chữ ở máy, gộp ghim, lấy bản server làm bản gốc, đẩy lại |
| 8 | Còn lại | Tạo bản trùng chứa chữ ở máy, lấy bản server cho ghi chú gốc |

**Gộp ghim:** ở máy đã đổi ghim so với bản gốc thì theo máy; không đổi thì theo server.

**Sau khi gộp** (dòng 6, 7), nếu kết quả khác bản server: `updated_at = max(giờ hiện tại, updated_at ở máy + 1, updated_at của server + 1)`, `base_updated_at = server_row.updated_at`, rồi đẩy lại ngay.

**Bản trùng:** `id` mới, `base_updated_at = null`, tiêu đề thêm đuôi ` (bản trùng 02/01 16:10)` (cắt bớt tiêu đề cho đủ 200 ký tự), giữ nhãn, không ghim. Riêng dòng 4 thì giữ thêm `deleted_at`.

**Hoàn tác ngay sau khi xoá:** nếu dòng 4 vừa tách bản trùng thì Hoàn tác phải khôi phục bản trùng đó, không phải ghi chú gốc.

Vì sao dòng 1 phải nhớ các lần gửi trước: gửi bản A, server đã ghi nhưng mạng rớt nên không có câu trả lời; chủ gõ tiếp thành bản B rồi gửi lại. Server trả bản A, khác `updated_at` của B. Không nhớ A thì sinh bản trùng giả.

**Giới hạn đã biết:**

- Dòng 2 chỉ nhận ra bản sao lưu cũ khi server còn cũ hơn bản gốc. Nếu khôi phục xong mà ghi chú đó bị sửa ở nơi khác **trước** khi app đồng bộ, thì trông như một lần sửa bình thường. Sau khi khôi phục server: quét lại QR trên điện thoại và để đồng bộ xong, rồi mới sửa ghi chú trên web.
- Ghi chú mới tạo, mất câu trả lời, rồi nơi khác sửa nó trước khi gửi lại: vẫn sinh một bản trùng thừa. Không mất chữ; hiếm nên không xử lý.

### 3.4 Kéo về

- Máy chưa có, hoặc có mà không có gì chờ đẩy: ghi đè bằng bản server.
- Có thay đổi chờ đẩy: **để yên**, không so giờ. Lần đẩy sau server sẽ trả `applied` hoặc `stale`.

### 3.5 Khoá truy cập

| Token | Ai giữ | Mở được gì |
|---|---|---|
| `sync` (đang có) | App | Như cũ, thêm bảng `notes`. **Không phải quét lại QR** |
| `notes` (mới) | Lõi trên laptop, file `.agent-secrets\calendar-agent-notes-token` | `/sync/v1/*` nhưng chỉ bảng `notes`; bảng khác và `/mcp` trả 401 |

Cần token riêng vì mỗi loại chỉ có một token còn sống: lõi mà dùng loại `sync` thì điện thoại bị ngắt kết nối.

### 3.6 Bao lâu thì thấy ở bên kia

| Chiều | Thời gian |
|---|---|
| Web → app đang mở | Khoảng 15 giây |
| Web → app đang đóng | Khoảng 15 phút, hoặc ngay khi mở app |
| App → web đang mở trang `/notes` | Khoảng 10 giây |

## 4. Web

### 4.1 Bố cục

Trang riêng `/notes`, mở từ link "Ghi chú" trên trang chính. Không có khung chat hay bảng công việc. Sáng tối theo máy như các trang hiện có.

```
┌────────────────────────────────────────────────────────────────────────┐
│ ← Trang chính      Ghi chú                          ● Đã đồng bộ 16:10 │
├─────────────────────────┬──────────────────────────────────────────────┤
│ [ + Ghi chú mới       ] │ Ý tưởng video                                │
│ [ Tìm trong ghi chú   ] │ Nhãn: [Kênh MXH ▾]      [Ghim]  [Xoá]        │
│ [Tất cả][Dự án][Kênh…]  │ ──────────────────────────────────────────── │
│─────────────────────────│ Mở đầu bằng câu hỏi...                       │
│ GHIM                    │                                              │
│ ▌Việc tuần này          │                                              │
│  Gọi thầy, nộp báo cáo… │                                              │
│ KHÁC                    │                                              │
│ ▌Ý tưởng video    16:10 │                                              │
│  Mở đầu bằng câu hỏi…   │                                              │
│  Sách cần mua     01/01 │                                              │
│─────────────────────────│ ──────────────────────────────────────────── │
│ Thùng rác (3)           │ Đã lưu 16:10                   412 / 20.000  │
└─────────────────────────┴──────────────────────────────────────────────┘
```

Màn hẹp (dưới 700 px): chỉ hiện danh sách; bấm một ghi chú thì hiện phần viết, có nút quay lại.

### 4.2 Cách hoạt động

| Việc | Cách làm |
|---|---|
| Ghi chú mới | Mở ô trống, con trỏ ở nội dung. Chưa có chữ thì chưa lưu gì |
| Lưu | Tự lưu sau khi ngừng gõ 1 giây, gõ liên tục thì 10 giây một lần, và khi chuyển ghi chú. Không có nút Lưu |
| Trạng thái | "Đang lưu…", "Đã lưu 16:10", "Chưa lưu được, đang thử lại" (5 giây một lần). Đóng trang khi chưa lưu xong thì trình duyệt hỏi lại |
| Danh sách | Ghim lên đầu, rồi sửa gần nhất trước. Không có tiêu đề thì hiện dòng đầu của nội dung |
| Tìm | Tìm ngay khi gõ trong tiêu đề, nội dung, nhãn; không phân biệt hoa thường và dấu ("y tuong" ra "Ý tưởng") |
| Nhãn | Chọn nhãn đã có hoặc gõ nhãn mới. Hàng nút lọc chỉ hiện nhãn đang dùng |
| Xoá | Vào Thùng rác, hiện "Đã xoá · Hoàn tác" trong 10 giây |
| Xoá sạch chữ của ghi chú cũ | Không lưu bản rỗng; rời đi khi vẫn rỗng thì bản đã lưu gần nhất vào Thùng rác |
| Nơi khác vừa sửa ghi chú đang mở | Chưa gõ gì mới thì tự cập nhật. Đang gõ dở thì theo mục 3.3: phần đang gõ thành bản trùng, trang chuyển sang bản đó và báo một dòng kèm link về bản gốc |

### 4.3 Phần lõi Python

- Lõi **không lưu ghi chú xuống ổ đĩa** (giữ D-07). Nó giữ một bản trong bộ nhớ kèm con trỏ; mở lại lõi thì kéo lại từ đầu.
- Trang hỏi lõi 5 giây một lần khi đang được nhìn thấy. Lõi chỉ hỏi server khi trang hỏi, nên đóng trang thì không tốn yêu cầu nào.

| Đường dẫn | Vào | Ra |
|---|---|---|
| `GET /api/notes?rev=<mã>` | `rev` của lần trước, lần đầu bỏ trống | `{ "ok": true, "rev", "changed", "notes"?, "synced_at", "error"? }`. Không đổi thì không có `notes`. Mất mạng thì vẫn trả bản trong bộ nhớ, kèm `error` |
| `POST /api/notes` | Một ghi chú đủ trường, kèm `base` (bản gốc ở mục 3.3: `updated_at`, chữ, ghim; null nếu chưa lên server), `unanswered` (các `updated_at` đã gửi mà chưa có câu trả lời) và `copy_id` (`id` cho bản trùng, nếu phải tách). Ghim, xoá, khôi phục, xoá hẳn đều đi đường này | `{ "ok": true, "status": "saved", "note" }` hoặc `{ "ok": true, "status": "conflict", "note", "copy" }`; `copy` là null khi không phải tách bản. Gộp được (dòng 6, 7) thì là `saved`, `note` là bản đã gộp |

- Khi web phải chọn mốc lớn hơn mốc cũ vì đồng hồ chạy chậm, nó cộng một số ngẫu nhiên 1-1000 thay vì cộng 1, để không trùng mốc với máy khác.
- Trình duyệt đặt `id` và `updated_at`, nhớ các lần gửi chưa có câu trả lời (nên mở lại lõi giữa lúc lưu cũng không sinh bản trùng giả). Lõi xử lý `stale` theo mục 3.3 và tạo bản trùng.
- `POST` cần token phiên như nút Duyệt (D-22). Lõi vừa khởi động lại thì token cũ bị 403: trang tự lấy token mới từ `/notes` rồi gửi lại một lần, không làm mất chữ.
- Một ghi chú chỉ có một yêu cầu lưu chạy tại một lúc; gõ tiếp thì chờ câu trả lời rồi mới gửi bản sau.
- Chữ luôn hiện bằng `textContent` hoặc ô nhập, không bao giờ là HTML.
- File: `notes_client.py` (gọi `/sync/v1`), `notes_store.py` (bộ nhớ, kéo, lưu, bản trùng), `notes_merge.py` (dòng 4 tới 8 của mục 3.3), `static/notes.html`, `notes.css`, `notes-sync.js` (lưu, thử lại, không đụng giao diện nên test bằng Node), `notes.js` (vẽ). Không thêm thư viện.

## 5. App `my_schedule`

### 5.1 Giao diện

```
┌──────────────────────────┐   ┌──────────────────────────┐
│ Ghi chú            🔍  ⋮ │   │ ←            📌  🏷  🗑  │
│ [Tất cả][Dự án][Kênh MXH]│   │ Ý tưởng video            │
│ GHIM                     │   │ Kênh MXH                 │
│ ┌──────────────────────┐ │   │ ──────────────────────── │
│ │ Việc tuần này        │ │   │ Mở đầu bằng câu hỏi...   │
│ │ Gọi thầy, nộp báo cáo│ │   │                          │
│ └──────────────────────┘ │   │                          │
│ KHÁC                     │   │                          │
│ ┌──────────────────────┐ │   │                          │
│ │ Ý tưởng video  16:10 │ │   │                          │
│ └──────────────────────┘ │   │                          │
│                     (+)  │   │ Đã lưu trên máy          │
└──────────────────────────┘   └──────────────────────────┘
   Menu ⋮: Thùng rác
```

- Cách hoạt động giống mục 4.2: tự lưu, thứ tự, tìm không dấu, nhãn, Thùng rác, hoàn tác.
- Lưu vào Room trước, rồi mới đồng bộ. Cũng lưu khi rời màn hoặc app xuống nền.
- Ghi chú chưa lên server có dấu nhỏ "chờ đồng bộ". Dòng bị từ chối tính vào số dòng lỗi đang có trong Cài đặt.
- Thanh dưới: Việc cần làm, Lịch trình, AI, **Ghi chú**, Cài đặt. Màn Thống kê giữ nguyên, mở bằng nút ở đầu màn "Lịch trình".

### 5.2 Room (v11, có migration và test)

Bảng `notes`: các cột ở mục 2.1 trừ `server_updated_at`, thêm năm cột chỉ có ở máy:

- `dirty`: có thay đổi chờ đẩy.
- `base_updated_at` (null được): mục 3.2.
- `unanswered` (text, mặc định rỗng): các `updated_at` đã gửi mà chưa có câu trả lời, cách nhau dấu phẩy, giữ 20 số gần nhất. Dùng cho dòng 1 ở mục 3.3. App đặt tên cột là `unconfirmed_versions`.
- `base_text_hash` (text, null được) và `base_is_pinned` (bool): chữ và ghim của bản gốc (mục 3.3).

### 5.3 Đồng bộ

Chạy `notes` sau khi lịch đã đẩy **và** kéo xong, không chỉ đặt cuối danh sách, để lỗi của ghi chú không chặn phần kéo lịch. Luồng chung trong `SyncEngine` chưa đủ, cần thêm:

| Lúc | Việc |
|---|---|
| Trước khi gửi | Thêm `updated_at` của dòng vào `unanswered`. Nhận `applied` hoặc `stale` và xử lý xong thì xoá rỗng. Nhận `rejected` thì **giữ**: lần này hỏng nhưng một lần gửi trước có thể đã được lưu |
| `applied` | **Luôn** đặt `base_updated_at` = `updated_at` đã gửi, kể cả khi chủ đã gõ tiếp. `dirty = false` chỉ khi dòng chưa đổi từ lúc gửi. Quên vế đầu thì mỗi lần gõ tiếp sẽ sinh bản trùng giả |
| `stale` | Mục 3.3, trong một transaction Room. Dòng 1: đặt bản gốc như `applied`. So với dòng đang có trong Room, không phải dòng lúc gửi |
| Kéo về | `dirty = true` thì bỏ qua dòng đó. Ghi dòng server thì đặt `base_updated_at` = `updated_at`, `dirty = false` |
| Quét lại QR (`markEverythingForPush`) | Đặt `dirty = true`, **không** đổi `updated_at` và `base_updated_at` |
| Cỡ lô | Đẩy 20 dòng, kéo 50 dòng một lần (ghi chú dài hơn lịch nhiều) |
| Sau khi đổi | Chỉ vẽ lại màn ghi chú; không đụng chuông và widget (`affectsAlarms = false`) |

Màn viết đang mở mà ghi chú bị tách bản trùng: chuyển sang bản trùng, báo một dòng, không làm mất chữ đang gõ.

Ghi chú không được đưa vào ngữ cảnh gửi cho AI trong app (`AIScheduleContextHelper`).

## 6. Bảo mật và riêng tư

- Ghi chú nằm trên Supabase của chủ ở dạng đọc được, **không mã hoá riêng**. Không nên ghi mật khẩu, mã OTP, số thẻ.
- Server, lõi và app không ghi tiêu đề, nội dung, nhãn hay token vào log; chỉ ghi số dòng.
- Không gửi ghi chú cho model ở bản đầu. Sau này cho AI đọc thì phải chốt riêng: gửi gì, khi nào.
- Nội dung ghi chú là dữ liệu, không bao giờ là lệnh (D-03).
- "Xoá hẳn" xoá chữ khỏi database đang dùng và khỏi các máy sau khi chúng đồng bộ; bản sao lưu của Supabase, nếu có, không bị đụng tới.

## 7. Thứ tự làm

Phải theo thứ tự. App gửi `notes` tới server cũ sẽ nhận HTTP 400 và **dừng cả đồng bộ lịch**.

| # | Việc | Ai |
|---|---|---|
| 1 | User đọc lại doc; agent chép file này sang `docs/agent-chinh/` của app | User, agent |
| 2 | Xong 2027-01-02. Server: `0008_notes.sql` (bảng, hàm ghi, `sync_push`, `sync_pull`, loại token `notes`), `sync-routes.ts`, `app.ts`, `auth.ts`, `new-token.mjs`, test | Agent |
| 3 | Xong 2027-01-02. Chạy `0008` trên Supabase | User |
| 4 | Xong 2027-01-02. Deploy Worker; chạy `node scripts/new-token.mjs notes` trong `calendar-agent/`; kiểm trên mạng | Agent, user |
| 5 | Web và lõi (mục 4) | Agent |
| 5 | App (mục 5), làm song song với web được | Bên app |
| 6 | Nghiệm thu (mục 8) | User |

App cũ vẫn chạy bình thường với server mới.

## 8. Nghiệm thu

1. Viết trên web, app đang mở: thấy sau khoảng 15 giây. Viết trên app: web thấy sau khoảng 10 giây.
2. Tắt mạng điện thoại, viết 2 ghi chú, bật lại: cả hai lên web, không trùng.
3. Tắt mạng điện thoại, sửa một ghi chú; sửa chính nó trên web; bật mạng: còn đủ hai bản, không mất chữ nào.
4. Gõ liền 1 phút trên app khi có mạng: không sinh bản trùng.
5. Mất câu trả lời lúc lưu rồi thử lại: không sinh bản trùng.
6. Xoá trên web: app chuyển vào Thùng rác. Khôi phục trên app: web thấy lại. Xoá hẳn: mất ở cả hai, cột chữ trên server rỗng.
7. Xoá ở app lúc offline, trong khi web vừa sửa: ghi chú còn, với nội dung của web. Nếu đã gõ thêm trước khi xoá: chữ đó ở Thùng rác, Hoàn tác lấy lại được.
8. Tìm "y tuong" ra "Ý tưởng". Ghi chú có `<b>` hiện đúng chữ `<b>`.
9. Đang gõ trên web thì mở lại lõi: chữ vẫn còn và lưu được.
10. Cài lại app, quét QR: đủ ghi chú, không có bản trùng.
11. Token `notes` gọi bảng `events` hoặc `/mcp`: 401. Lịch vẫn đồng bộ như trước.
12. Ghim ở một nơi, sửa chữ ở nơi kia, theo cả hai chiều: còn **một** ghi chú, có chữ mới và đúng ghim.
13. Khôi phục ở một nơi trong khi nơi kia xoá hẳn: chữ không mất.
14. Server khôi phục từ bản sao lưu cũ, quét lại QR: bản mới hơn trong điện thoại lên lại server.
15. Trùng `updated_at` mà khác chữ: còn đủ hai bản.

Ca 3, 5, 7, 10 đến 15 phải có thêm test tự động ở phía tương ứng.

## 9. Đã chốt (user, 2027-01-02, D-45)

| # | Chốt |
|---|---|
| 1 | "App" là app lịch `my_schedule`, có màn ghi chú riêng trong app. Không làm ở app agent |
| 2 | Ghi chú thay chỗ "Thống kê" ở thanh dưới; Thống kê mở bằng nút ở đầu màn "Lịch trình" |
| 3 | Mỗi ghi chú một nhãn tự đặt |
| 4 | Xoá thì vào Thùng rác, khôi phục được, có nút "Xoá hẳn" |
| 5 | Bản đầu AI không đọc ghi chú, cả ở agent chính lẫn trong app |
