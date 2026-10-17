"""Chính sách dùng chung: app hiển thị đúng phiên bản server yêu cầu."""
VERSION = "2026-10-13.1"
TEXT = """NutriSnap lưu hồ sơ, mục tiêu, nhật ký dinh dưỡng và ảnh món ăn trên Supabase để cung cấp chức năng ứng dụng. Token đăng nhập trên thiết bị được mã hóa bằng Android Keystore.

Khi bạn đồng ý dùng AI, ảnh món ăn được gửi tới Google Gemini để nhận diện; chat gửi nội dung bạn nhập, các tin gần đây và một phần dữ liệu dinh dưỡng: nhóm tuổi, chế độ ăn, dị ứng, lưu ý sức khỏe, mục tiêu và số liệu nhật ký. Thực đơn và nhận xét cũng dùng dữ liệu cần thiết cho chức năng tương ứng. Backend không chủ động gửi tên, email, mã người dùng, ngày sinh, đường dẫn ảnh hay số đo cơ thể trong ngữ cảnh chat. Nội dung bạn tự nhập có thể chứa thông tin cá nhân; hãy tránh nhập các thông tin này.

Ở gói AI miễn phí, dữ liệu gửi tới nhà cung cấp có thể được dùng để cải thiện dịch vụ. Yêu cầu AI được cấu hình không lưu trạng thái hội thoại phía API; điều này không phải cam kết nhà cung cấp không xử lý hay giữ dữ liệu theo chính sách của họ.

Bạn có thể xem thời điểm đồng ý, rút lại đồng ý và xóa lịch sử chat trong Cài đặt AI. Rút lại sẽ chặn yêu cầu AI mới, không thu hồi dữ liệu đã gửi hoặc hủy yêu cầu đang xử lý, và không tự xóa lịch sử đã lưu. Nhật ký và nhập món thủ công vẫn dùng được.

AI có thể sai. Hãy kiểm tra tên món và khẩu phần trước khi lưu; dinh dưỡng được tính từ cơ sở dữ liệu thực phẩm. Chatbot và thực đơn chỉ mang tính tham khảo, không thay thế bác sĩ hay chuyên gia dinh dưỡng và không phải kênh khẩn cấp.

Ứng dụng tắt sao lưu dữ liệu cục bộ và loại trừ dữ liệu nhạy cảm khỏi sao lưu/chuyển thiết bị. Chính sách này mô tả bản đồ án hiện tại; chưa có trang chính sách công khai."""
