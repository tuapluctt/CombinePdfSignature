package cmc.ca.CombinePdfSignature.service;

import com.itextpdf.io.font.FontProgram;
import com.itextpdf.io.font.FontProgramFactory;
import com.itextpdf.io.font.PdfEncodings;
import com.itextpdf.kernel.font.PdfFont;
import com.itextpdf.kernel.font.PdfFontFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;

public class FontUtils {

    private static final Logger log = LoggerFactory.getLogger(FontUtils.class);

    /**
     * Load font từ thư mục resources/fonts
     *
     * @param fontName tên font (không cần .ttf) ví dụ: "Arial" -> fonts/Arial.ttf
     * @return PdfFont đã load, fallback HELVETICA nếu lỗi
     */
    public static PdfFont loadFont(String fontName) {
        try {
            // Thử tìm trong /app/fonts (Docker)
            String dockerFontPath = "/app/fonts/" + fontName + ".ttf";
            File dockerFont = new File(dockerFontPath);
            if (dockerFont.exists()) {
                return PdfFontFactory.createFont(
                        dockerFontPath,
                        PdfEncodings.IDENTITY_H,
                        PdfFontFactory.EmbeddingStrategy.PREFER_EMBEDDED
                );
            }
            
            // Fallback về resources (local)
            String fontPath = "fonts/" + fontName + ".ttf";
            URL fontUrl = FontUtils.class.getClassLoader().getResource(fontPath);
            if (fontUrl != null) {
                String fontFilePath = new File(fontUrl.getFile()).getAbsolutePath();
                return PdfFontFactory.createFont(
                        fontFilePath,
                        PdfEncodings.IDENTITY_H,
                        PdfFontFactory.EmbeddingStrategy.PREFER_EMBEDDED
                );
            }
        } catch (Exception e) {
            log.warn("Cannot load font {}: {}", fontName, e.getMessage());
        }
        
        // Fallback to default font
        try {
            return PdfFontFactory.createFont();
        } catch (IOException e) {
            throw new RuntimeException("Cannot create default font", e);
        }
    }
}
