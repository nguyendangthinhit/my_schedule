# Ghi chú: luật mới khi nhận `stale` (gửi cho repo `Agent`)

Ngày 2027-01-02. Từ phía app `my_schedule`. User đã đồng ý đổi luật này cho cả app và web.

App đã làm xong theo luật dưới đây, có test. Việc của repo `Agent`:

1. Thay bảng ở mục 3.3 của `docs/notes-design-web-and-app.md` bằng bảng mới (mục 2 dưới đây).
2. Sửa phần web theo luật đó (mục 4).
3. Sửa vài chỗ khác trong doc cho khớp (mục 5), rồi gửi bản doc mới sang app.

Server **không phải sửa gì**: `0008_notes.sql`, cột gửi lên và câu trả lời giữ nguyên.

## 1. Vì sao đổi

Làm đúng bảng 3.3 hiện tại thì gặp bốn lỗi:

| Lỗi | Chuyện xảy ra |
|---|---|
| A. Bản trùng thừa | Một bên chỉ ghim, bên kia sửa chữ. Không ai đụng chữ của ai, nhưng vẫn tách hai bản; có khi mất luôn ghim |
| B. Mất chữ khi xoá | Gõ thêm rồi xoá, trong khi nơi khác vừa sửa. Lấy bản server theo dòng 3 thì chữ vừa gõ không còn ở đâu, Hoàn tác cũng không lấy lại được |
| C. Bản cũ đè bản mới | Server khôi phục từ bản sao lưu cũ, app quét lại QR. Dòng 2 lấy bản server, tức là bản cũ hơn |
| D. Trùng mốc | Đồng hồ một máy từng chạy nhanh rồi chỉnh lại, hai nơi có thể đặt cùng một `updated_at` cho hai bản khác chữ. Dòng 1 coi là bản của mình, lần sửa sau đè mất bản kia |

## 2. Bảng mới thay cho mục 3.3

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

**Bản trùng** như cũ: `id` mới, `base_updated_at = null`, tiêu đề thêm đuôi ` (bản trùng 02/01 16:10)`, giữ nhãn, không ghim. Riêng dòng 4 thì giữ thêm `deleted_at`.

**Hoàn tác ngay sau khi xoá:** nếu dòng 4 vừa tách bản trùng thì Hoàn tác phải khôi phục bản trùng đó, không phải ghi chú gốc.

## 3. Giới hạn đã biết

- Dòng 2 chỉ nhận ra bản sao lưu cũ khi server còn cũ hơn bản gốc. Nếu khôi phục xong mà ghi chú đó bị sửa ở nơi khác **trước** khi app đồng bộ, thì trông như một lần sửa bình thường. Sau khi khôi phục server: quét lại QR trên điện thoại và để đồng bộ xong, rồi mới sửa ghi chú trên web.
- Ghi chú mới tạo, mất câu trả lời, rồi nơi khác sửa nó trước khi gửi lại: vẫn sinh một bản trùng thừa. Không mất chữ; hiếm nên không xử lý.

## 4. Phần web cần sửa

Đọc code chưa commit lúc 17:50 ngày 02/01. Đây là nhận xét khi đọc, chưa chạy thử.

| File | Hiện tại | Cần |
|---|---|---|
| `static/notes-sync.js` | `draft.base` chỉ là số `updated_at`. `stored` bị thay khi `refresh()`, nên lúc `stale` thì không còn chữ của bản gốc | Khi tạo nháp, chép cả chữ và ghim của bản gốc vào nháp; cập nhật khi lưu xong; gửi kèm `POST /api/notes` (ví dụ trường `base`) |
| `notes_store.py`, `_push` | `server_row.updated_at == note.updated_at` thì coi là `applied` ngay | So thêm chữ, ghim, `deleted_at` (dòng 1, lỗi D) |
| `notes_store.py`, `_save` | Đang xoá thì trả `copy: null` | Dòng 4: chữ chưa từng lên server thì tạo bản trùng có `deleted_at` (lỗi B) |
| `notes_store.py`, `_save` | Khác chữ là tách bản trùng | Dòng 6, 7: gộp khi chỉ một bên đổi chữ (lỗi A) |
| `notes_store.py`, `_save` | Chưa so với bản gốc | Dòng 2: server cũ hơn `base_updated_at` thì đẩy lại với bản gốc mới (lỗi C) |
| `notes_store.py`, `_keep` | Bỏ qua bản có `updated_at` nhỏ hơn hoặc bằng bản trong bộ nhớ | Ở dòng 2, hoặc khi trùng mốc mà khác chữ, phải nhận bản server; nếu không, trang vẫn hiện bản cũ tới khi mở lại lõi |
| `static/notes-sync.js`, `#send` | `conflict` có `copy` thì chuyển trang sang bản trùng | Bản trùng nằm trong Thùng rác thì không chuyển sang, nhưng Hoàn tác phải trỏ tới nó |

Phần "mất câu trả lời rồi gõ tiếp" web đã xử lý đúng (`unanswered`), không phải sửa.

## 5. Chỗ khác trong doc cần sửa theo

- **Mục 3.3:** bảng mới ở trên.
- **Mục 4.3:** trường mới của `POST /api/notes` mang chữ và ghim của bản gốc.
- **Mục 5.2 (Room v11):** thêm hai cột chỉ có ở máy: `base_text_hash` (text, null được) và `base_is_pinned` (bool), là chữ và ghim của bản gốc. Ba cột cũ giữ nguyên.
- **Mục 5.3, dòng "Trước khi gửi":** nhận `rejected` thì **không** xoá `unanswered`. Lần gửi này hỏng, nhưng một lần gửi trước có thể đã được lưu; xoá đi thì sinh bản trùng giả. App đang làm như vậy.
- **Mục 5.3:** app chạy `notes` sau khi lịch đã đẩy **và** kéo xong, không chỉ đặt cuối danh sách. Nhờ vậy lỗi ở ghi chú không chặn phần kéo lịch. Câu "push hết sáu bảng, rồi pull hết sáu bảng" trong `docs/calendar-sync-my-schedule.md` cũng nên sửa theo.
- **Mục 8, thêm các ca** (app đã có test tự động):
  - Ghim ở một nơi, sửa chữ ở nơi kia, theo cả hai chiều: còn **một** ghi chú, có chữ mới và đúng ghim.
  - Gõ thêm rồi xoá trong khi nơi khác vừa sửa: bản của nơi khác còn trong danh sách, chữ vừa gõ ở Thùng rác, Hoàn tác lấy lại được.
  - Khôi phục ở một nơi trong khi nơi kia xoá hẳn: chữ không mất.
  - Server khôi phục từ bản sao lưu cũ, quét lại QR: bản mới hơn trong điện thoại lên lại server.
  - Trùng `updated_at` mà khác chữ: còn đủ hai bản.

## 6. Tham khảo

- Code app: `C:\Users\ADMIN\AndroidStudioProjects\my_schedule\app\src\main\java\com\example\sync\NoteStaleResolver.kt`
- Test app: `C:\Users\ADMIN\AndroidStudioProjects\my_schedule\app\src\test\java\com\example\sync\NoteSyncTest.kt`
