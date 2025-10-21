package cmc.ca.CombinePdfSignature.service;

import cmc.ca.CombinePdfSignature.model.container.ExternalBlankSignatureContainer;
import cmc.ca.CombinePdfSignature.model.dto.*;
import com.itextpdf.io.font.FontProgram;
import com.itextpdf.io.font.FontProgramFactory;
import com.itextpdf.io.font.PdfEncodings;
import com.itextpdf.io.font.constants.StandardFonts;
import com.itextpdf.io.image.ImageData;
import com.itextpdf.io.image.ImageDataFactory;
import com.itextpdf.kernel.font.PdfFont;
import com.itextpdf.kernel.font.PdfFontFactory;
import com.itextpdf.kernel.geom.Rectangle;
import com.itextpdf.kernel.pdf.*;
import com.itextpdf.signatures.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.Security;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.text.SimpleDateFormat;
import java.util.Base64;
import java.util.Date;
import java.util.List;

@Service
@Slf4j
@RequiredArgsConstructor
public class PdfSignatureService {

    @Value("${tsa.proxy.url}")
    private String tsaUrl;
    @Value("${tsa.proxy.username}")
    private String username;
    @Value("${tsa.proxy.password}")
    private String password;

    static {
        if (Security.getProvider("BC") == null) {
            Security.addProvider(new BouncyCastleProvider());
        }
    }

    public GetHashResponse getHash(GetHashRequest request) throws Exception {
        validateGetHashRequest(request);
        String fieldName = request.getSignAppearanceRequest().getSignatureFieldName();
        if (fieldName == null || fieldName.trim().isEmpty()) {
            fieldName = "Signature_" + System.currentTimeMillis();
        }

        byte[] certDer = Base64.getDecoder().decode(request.getCertBase64());
        CertificateFactory cf = CertificateFactory.getInstance("X.509");
        X509Certificate cert;
        try (ByteArrayInputStream bais = new ByteArrayInputStream(certDer)) {
            cert = (X509Certificate) cf.generateCertificate(bais);
        }

        Certificate[] chain = new Certificate[]{cert};
        
        // Xử lý PDF từ Base64 input
        byte[] pdfBytes = Base64.getDecoder().decode(request.getPdfBase64());
        ExternalBlankSignatureContainer external = new ExternalBlankSignatureContainer();
        
        byte[] preparedPdfBytes;
        try (ByteArrayInputStream bis = new ByteArrayInputStream(pdfBytes);
             PdfReader reader = new PdfReader(bis);
             ByteArrayOutputStream baos = new ByteArrayOutputStream()) {

            PdfSigner signer = new PdfSigner(reader, baos, new StampingProperties().useAppendMode());
            signer.setFieldName(fieldName);
            setupCompleteSignatureAppearance(signer, cert, request.getSignAppearanceRequest());
            signer.signExternalContainer(external, 32768);
            preparedPdfBytes = baos.toByteArray();
        }
        
        // Lưu file _prepared.pdf trong thư mục tmp
        String preparedFileName = "tmp/prepared_" + System.currentTimeMillis() + ".pdf";
        new File("tmp").mkdirs();
        try (FileOutputStream fos = new FileOutputStream(preparedFileName)) {
            fos.write(preparedPdfBytes);
            log.info("Prepared PDF saved to: {}", preparedFileName);
        } catch (Exception e) {
            log.warn("Failed to save prepared PDF: {}", e.getMessage());
        }

        byte[] messageDigest = external.getMessageDigest();
        PdfPKCS7 pkcs7 = new PdfPKCS7(null, chain, DigestAlgorithms.SHA256, null, new BouncyCastleDigest(), false);
        byte[] authenticatedAttr = pkcs7.getAuthenticatedAttributeBytes(messageDigest, PdfSigner.CryptoStandard.CMS, null, null);
        byte[] hashToSign = DigestAlgorithms.digest(new ByteArrayInputStream(authenticatedAttr), MessageDigest.getInstance(DigestAlgorithms.SHA256));

        GetHashResponse resp = new GetHashResponse();
        resp.setHash(Base64.getEncoder().encodeToString(hashToSign));
        resp.setPreparedPdfBase64(preparedFileName); // Trả về đường dẫn file
        resp.setSignatureFieldName(fieldName);
        return resp;
    }

    public SignResponse sign(SignRequest req) throws Exception {
        validateSignRequest(req);

        byte[] sigBytes = Base64.getDecoder().decode(req.getSignatureBase64());
        byte[] certBytes = Base64.getDecoder().decode(req.getCertBase64());
        
        CertificateFactory cf = CertificateFactory.getInstance("X.509");
        X509Certificate signerCert;
        try (ByteArrayInputStream bais = new ByteArrayInputStream(certBytes)) {
            signerCert = (X509Certificate) cf.generateCertificate(bais);
        }

        Certificate[] chain = new Certificate[]{signerCert};
        
        // Đọc file prepared PDF từ đường dẫn
        byte[] preparedPdfBytes = Files.readAllBytes(Paths.get(req.getPreparedPdfBase64()));

        byte[] messageDigest = extractByteRangeDigest(preparedPdfBytes, req.getFieldName(), DigestAlgorithms.SHA256);
        PdfPKCS7 pkcs7 = new PdfPKCS7(null, chain, DigestAlgorithms.SHA256, null, new BouncyCastleDigest(), false);
        pkcs7.setExternalDigest(sigBytes, null, "RSA");

        ITSAClient tsaClient = new TSAClient(tsaUrl,username,password);
        byte[] cms = pkcs7.getEncodedPKCS7(messageDigest, PdfSigner.CryptoStandard.CMS, tsaClient, null, null);
        
        if (cms.length > 32768) {
            throw new IllegalArgumentException("Signature size vượt quá estimatedSize (32768).");
        }

        byte[] signedPdfBytes;
        try (ByteArrayInputStream bis = new ByteArrayInputStream(preparedPdfBytes);
             PdfDocument doc = new PdfDocument(new PdfReader(bis));
             ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            PdfSigner.signDeferred(doc, req.getFieldName(), baos, new cmc.ca.CombinePdfSignature.model.container.CmsSignatureContainer(cms));
            signedPdfBytes = baos.toByteArray();
        }
        log.info("Signed PDF created successfully");

        // ================================================
        // 🔒 Bổ sung phần bật LTV sau khi ký
        // ================================================
        byte[] finalPdfBytes;
        try (
                PdfReader reader = new PdfReader(new ByteArrayInputStream(signedPdfBytes));
                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                PdfDocument pdfDoc = new PdfDocument(reader, new PdfWriter(baos), new StampingProperties().useAppendMode())
        ) {
            // ✅ Khởi tạo OCSP + CRL client
            OCSPVerifier ocspVerifier = new OCSPVerifier(null, null);
            IOcspClient ocspClient = new OcspClientBouncyCastle(ocspVerifier);
            ICrlClient crlClient = new CrlClientOnline();

            // ✅ Lấy tên chữ ký cuối cùng trong PDF
            SignatureUtil signUtil = new SignatureUtil(pdfDoc);
            List<String> sigNames = signUtil.getSignatureNames();

            if (!sigNames.isEmpty()) {
                String signatureName = sigNames.get(sigNames.size() - 1);

                LtvVerification ltv = new LtvVerification(pdfDoc);
                ltv.addVerification(
                        signatureName,
                        ocspClient,
                        crlClient,
                        LtvVerification.CertificateOption.WHOLE_CHAIN,
                        LtvVerification.Level.OCSP_CRL,
                        LtvVerification.CertificateInclusion.YES
                );
                ltv.merge();
            }

            // 🔹 Phải đóng document để ghi DSS vào file
            pdfDoc.close();
            finalPdfBytes = baos.toByteArray();
        }

        log.info("LTV information added successfully");

// ================================================
// ✅ Trả về kết quả
// ================================================

        SignResponse signResponse = new SignResponse();
        signResponse.setMessage("Ký thành công");
        signResponse.setSignedPdfBase64(Base64.getEncoder().encodeToString(finalPdfBytes));
        return signResponse;
    }

    private void validateGetHashRequest(GetHashRequest request) {
        if (!StringUtils.hasText(request.getPdfBase64())) {
            throw new IllegalArgumentException("PDF Base64 không được rỗng.");
        }
        if (!StringUtils.hasText(request.getCertBase64())) {
            throw new IllegalArgumentException("Chứng chỉ base64 không được rỗng.");
        }
    }

    private void validateSignRequest(SignRequest req) {
        if (!StringUtils.hasText(req.getPreparedPdfBase64())) {
            throw new IllegalArgumentException("Prepared PDF path không được rỗng.");
        }
        
        // Kiểm tra file tồn tại - thử cả đường dẫn gốc và system temp
        String filePath = req.getPreparedPdfBase64();
        if (!Files.exists(Paths.get(filePath))) {
            // Nếu là đường dẫn tương đối, thử trong system temp
            if (filePath.startsWith("tmp/")) {
                String tempDir = System.getProperty("java.io.tmpdir");
                String fileName = filePath.substring(4); // bỏ "tmp/"
                filePath = Paths.get(tempDir, fileName).toString();
                if (!Files.exists(Paths.get(filePath))) {
                    throw new IllegalArgumentException("Prepared PDF file không tồn tại: " + req.getPreparedPdfBase64());
                }
                // Cập nhật lại path trong request
                req.setPreparedPdfBase64(filePath);
            } else {
                throw new IllegalArgumentException("Prepared PDF file không tồn tại: " + req.getPreparedPdfBase64());
            }
        }
        if (!StringUtils.hasText(req.getSignatureBase64())) {
            throw new IllegalArgumentException("Chuỗi chữ ký base64 không được rỗng.");
        }
        if (!StringUtils.hasText(req.getCertBase64())) {
            throw new IllegalArgumentException("Chứng chỉ base64 không được rỗng.");
        }
    }


    private void setupCompleteSignatureAppearance(PdfSigner signer,
                                                  X509Certificate cert,
                                                  SignAppearanceRequest appearanceRequest) throws IOException {
        PdfSignatureAppearance appearance = signer.getSignatureAppearance();

        // Lấy signerName: ưu tiên từ request, nếu null thì lấy từ cert
        String signerName = extractCommonName(cert.getSubjectX500Principal().getName());

        String currentDate = new SimpleDateFormat("dd/MM/yyyy HH:mm:ss").format(new Date());
        String reason = (appearanceRequest.getReason() != null) ? appearanceRequest.getReason() : "Digital Document Signature";

        // Set metadata
        appearance.setReason(reason);
        appearance.setLocation("Vietnam");
        appearance.setSignatureCreator(signerName);
        appearance.setCertificate(cert);

        // Vị trí chữ ký
        Rectangle rect = new Rectangle(
                appearanceRequest.getX(),
                appearanceRequest.getY(),
                appearanceRequest.getWidth(),
                appearanceRequest.getHeight()
        );
        appearance.setPageRect(rect);
        appearance.setPageNumber(appearanceRequest.getPage());

        // Nếu showImage = true và có imageBase64 → render image
        if (appearanceRequest.isShowImage() && appearanceRequest.getSignatureImageBase64() != null) {
            byte[] imgBytes = Base64.getDecoder().decode(appearanceRequest.getSignatureImageBase64());
            ImageData img = ImageDataFactory.create(imgBytes);
            appearance.setSignatureGraphic(img);
            appearance.setRenderingMode(PdfSignatureAppearance.RenderingMode.GRAPHIC);
        } else {
            // Render text
            StringBuilder textBuilder = new StringBuilder();

            if (appearanceRequest.isShowSignerName()) {
                textBuilder.append("Digitally signed by: ").append(signerName).append("\n");
            }

            textBuilder.append("Date: ").append(currentDate).append("\n");
            textBuilder.append("Reason: ").append(reason);

            if (appearanceRequest.getPosition() != null) {
                textBuilder.append("\nPosition: ").append(appearanceRequest.getPosition());
            }
            if (appearanceRequest.getContact() != null) {
                textBuilder.append("\nContact: ").append(appearanceRequest.getContact());
            }

            PdfFont unicodeFont = FontUtils.loadFont("Arial");
            appearance.setLayer2Font(unicodeFont);

            // Áp dụng vào chữ ký
            appearance.setLayer2Text(textBuilder.toString());

            appearance.setLayer2Text(textBuilder.toString());
            appearance.setLayer2FontSize((float) appearanceRequest.getFontSize());
            appearance.setRenderingMode(PdfSignatureAppearance.RenderingMode.DESCRIPTION);
        }

        // Logging debug
        log.info("=== Signature Appearance Setup ===");
        log.info("Signer: {}", signerName);
        log.info("Position: ({}, {})", appearanceRequest.getX(), appearanceRequest.getY());
        log.info("Size: {}x{}", appearanceRequest.getWidth(), appearanceRequest.getHeight());
        log.info("Page: {}", appearanceRequest.getPage());
        log.info("Show Image: {}", appearanceRequest.isShowImage());
        log.info("Text/Info: {}", appearance.getLayer2Text());
        log.info("===========================");
    }

    private String extractCommonName(String subjectDN) {
        if (subjectDN == null) return "Unknown Signer";

        String[] parts = subjectDN.split(",");
        for (String part : parts) {
            part = part.trim();
            if (part.startsWith("CN=")) {
                return part.substring(3).trim();
            }
        }
        return "Unknown Signer";
    }

    private static String buildPreparedPath(String originalPath) {
        java.io.File f = new java.io.File(originalPath);
        String name = f.getName();
        int dot = name.lastIndexOf('.');
        String base = (dot > 0) ? name.substring(0, dot) : name;
        return new java.io.File(f.getParent(), base + "_prepared.pdf").getAbsolutePath();
    }

    private static String buildSignedPathFromPrepared(String preparedPath) {
        java.io.File f = new java.io.File(preparedPath);
        String name = f.getName();
        if (name.endsWith("_prepared.pdf")) {
            name = name.substring(0, name.length() - "_prepared.pdf".length()) + "_signed.pdf";
        } else {
            int dot = name.lastIndexOf('.');
            String base = (dot > 0) ? name.substring(0, dot) : name;
            name = base + "_signed.pdf";
        }
        return new java.io.File(f.getParent(), name).getAbsolutePath();
    }

    private static byte[] extractByteRangeDigest(byte[] preparedPdfBytes, String fieldName, String digestAlgo) throws IOException {
        long[] byteRange;
        try (ByteArrayInputStream bis = new ByteArrayInputStream(preparedPdfBytes);
             PdfDocument doc = new PdfDocument(new PdfReader(bis))) {
            SignatureUtil sigUtil = new SignatureUtil(doc);
            PdfSignature signature = sigUtil.getSignature(fieldName);
            if (signature == null) {
                throw new IOException("Signature field '" + fieldName + "' không tồn tại trong prepared PDF.");
            }
            PdfArray byteRangeArray = signature.getByteRange();
            byteRange = new long[byteRangeArray.size()];
            for (int i = 0; i < byteRangeArray.size(); i++) {
                byteRange[i] = byteRangeArray.getAsNumber(i).longValue();
            }
        }

        byte[] part1 = new byte[(int) byteRange[1]];
        byte[] part2 = new byte[(int) byteRange[3]];
        
        System.arraycopy(preparedPdfBytes, (int) byteRange[0], part1, 0, part1.length);
        System.arraycopy(preparedPdfBytes, (int) byteRange[2], part2, 0, part2.length);

        ByteArrayOutputStream baos = new ByteArrayOutputStream(part1.length + part2.length);
        baos.write(part1);
        baos.write(part2);

        try {
            return DigestAlgorithms.digest(new ByteArrayInputStream(baos.toByteArray()), MessageDigest.getInstance(digestAlgo));
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException(e);
        }
    }
}