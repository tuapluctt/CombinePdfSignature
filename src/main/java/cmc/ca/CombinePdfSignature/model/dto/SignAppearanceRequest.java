package cmc.ca.CombinePdfSignature.model.dto;

import lombok.Data;

import javax.validation.constraints.Min;
import javax.validation.constraints.NotNull;

@Data
public class SignAppearanceRequest {

    // --- Chế độ hiển thị ---
    private boolean showImage;             // true = hiển thị ảnh, false = hiển thị text
    private String signatureImageBase64;   // Ảnh chữ ký (nếu có, base64)

    private boolean showSignerName;        // Có hiển thị tên người ký không

    // --- Thông tin mô tả ---
    private String reason;                 // Lý do ký (optional)
    private String contact;                // Thông tin liên hệ (optional)
    private String position;               // Chức vụ (optional)

    // --- Font ---
    @Min(6) // font size tối thiểu 6 cho dễ đọc
    private int fontSize = 9;              // Kích thước chữ (default = 9)

    // --- Vị trí ký (BẮT BUỘC) ---
    @NotNull(message = "X coordinate is required")
    private Float x;                       // tọa độ X

    @NotNull(message = "Y coordinate is required")
    private Float y;                       // tọa độ Y

    @NotNull(message = "Width is required")
    private Float width;                   // chiều rộng khung chữ ký

    @NotNull(message = "Height is required")
    private Float height;                  // chiều cao khung chữ ký

    @NotNull(message = "Page number is required")
    private Integer page;                  // Trang muốn ký

    // --- Field name ---
    private String signatureFieldName;     // Tên trường chữ ký trong PDF (nếu null thì sinh random)
}
