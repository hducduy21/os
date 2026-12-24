package com.orivo.OS.service.impl;

import java.util.List;

/**
 * The signing method clause of SD-epic-3 §24.9 (US-121), the same in the contract and the appendix.
 *
 * @author Claude Code
 */
final class SigningClause {

    static final List<String> SENTENCES = List.of(
            "Hai Bên thống nhất giao kết Hợp đồng và các phụ lục bằng phương thức điện tử trên Hệ thống Orivo.",
            "Trước khi Bên A ký, nhân sự của Bên B xác minh danh tính người ký của Bên A qua cuộc gọi video, gặp "
                    + "trực tiếp, điện thoại hoặc phương thức phù hợp khác, và ghi nhận kết quả trên Hệ thống Orivo.",
            "Bên A ký bằng chữ ký vẽ trên Hệ thống Orivo và xác nhận bằng mã dùng một lần gửi đến địa chỉ email của "
                    + "tài khoản. Bên A chịu trách nhiệm bảo mật tài khoản, email và mã xác nhận của mình.",
            "Bên A đồng ý để Hệ thống Orivo ghi nhận địa chỉ email, thời điểm ký, địa chỉ IP, thông tin thiết bị và "
                    + "mã băm của tài liệu được ký, nhằm làm chứng cứ cho việc giao kết.",
            "Hai Bên công nhận giá trị ràng buộc của tài liệu được ký theo Điều này và không phủ nhận hiệu lực chỉ vì "
                    + "tài liệu được ký bằng phương thức điện tử.");

    private SigningClause() {
    }
}
