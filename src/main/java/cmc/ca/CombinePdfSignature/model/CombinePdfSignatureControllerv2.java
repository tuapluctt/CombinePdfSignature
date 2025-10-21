//package cmc.ca.CombinePdfSignature.model;
//
//import org.springframework.http.ResponseEntity;
//import org.springframework.web.bind.annotation.*;
//import org.springframework.util.StringUtils;
//
//import java.io.*;
//import java.nio.file.Files;
//import java.nio.file.Paths;
//import java.security.GeneralSecurityException;
//import java.security.MessageDigest;
//import java.security.NoSuchAlgorithmException;
//import java.security.Security;
//import java.security.cert.Certificate;
//import java.security.cert.CertificateFactory;
//import java.security.cert.X509Certificate;
//import java.util.Base64;
//import java.text.SimpleDateFormat;
//import java.util.Date;
//
//import com.itextpdf.kernel.pdf.*;
//import com.itextpdf.signatures.*;
//import com.itextpdf.forms.PdfAcroForm;
//import com.itextpdf.forms.fields.PdfFormField;
//import com.itextpdf.forms.fields.PdfSignatureFormField;
//import com.itextpdf.kernel.geom.Rectangle;
//import com.itextpdf.kernel.colors.ColorConstants;
//import com.itextpdf.kernel.font.PdfFont;
//import com.itextpdf.kernel.font.PdfFontFactory;
//import com.itextpdf.layout.Canvas;
//import com.itextpdf.layout.element.Paragraph;
//import com.itextpdf.layout.properties.TextAlignment;
//
//import org.bouncycastle.jce.provider.BouncyCastleProvider;
//
//@RestController
//@RequestMapping("/api/v2/combine-pdf-signature")
//public class CombinePdfSignatureControllerv2 {
//
//    static {
//        if (Security.getProvider("BC") == null) {
//            Security.addProvider(new BouncyCastleProvider());
//        }
//    }
//
//    // ===== DTOs =====
//    public static class GetHashRequest {
//        private String filePath;
//        private String certBase64;
//        private float signatureX = 50; // Vị trí x của chữ ký
//        private float signatureY = 50; // Vị trí y của chữ ký (từ dưới lên)
//        private float signatureWidth = 200; // Chiều rộng chữ ký
//        private float signatureHeight = 80; // Chiều cao chữ ký
//        private int pageNumber = 1; // Trang hiển thị chữ ký
//
//        // Getters and setters
//        public String getFilePath() { return filePath; }
//        public void setFilePath(String filePath) { this.filePath = filePath; }
//        public String getCertBase64() { return certBase64; }
//        public void setCertBase64(String certBase64) { this.certBase64 = certBase64; }
//        public float getSignatureX() { return signatureX; }
//        public void setSignatureX(float signatureX) { this.signatureX = signatureX; }
//        public float getSignatureY() { return signatureY; }
//        public void setSignatureY(float signatureY) { this.signatureY = signatureY; }
//        public float getSignatureWidth() { return signatureWidth; }
//        public void setSignatureWidth(float signatureWidth) { this.signatureWidth = signatureWidth; }
//        public float getSignatureHeight() { return signatureHeight; }
//        public void setSignatureHeight(float signatureHeight) { this.signatureHeight = signatureHeight; }
//        public int getPageNumber() { return pageNumber; }
//        public void setPageNumber(int pageNumber) { this.pageNumber = pageNumber; }
//    }
//
//    public static class GetHashResponse {
//        private String hash;
//        private String preparedPdfPath;
//        public GetHashResponse(String hash, String preparedPdfPath) {
//            this.hash = hash;
//            this.preparedPdfPath = preparedPdfPath;
//        }
//        public String getHash() { return hash; }
//        public String getPreparedPdfPath() { return preparedPdfPath; }
//    }
//
//    public static class SignRequest {
//        private String preparedPdfPath;
//        private String signatureBase64;
//        private String certPath;
//        private String rootCertPath;
//        public String getPreparedPdfPath() { return preparedPdfPath; }
//        public void setPreparedPdfPath(String preparedPdfPath) { this.preparedPdfPath = preparedPdfPath; }
//        public String getSignatureBase64() { return signatureBase64; }
//        public void setSignatureBase64(String signatureBase64) { this.signatureBase64 = signatureBase64; }
//        public String getCertPath() { return certPath; }
//        public void setCertPath(String certPath) { this.certPath = certPath; }
//        public String getRootCertPath() { return rootCertPath; }
//        public void setRootCertPath(String rootCertPath) { this.rootCertPath = rootCertPath; }
//    }
//
//    public static class SignResponse {
//        private String message;
//        private String signedPdfPath;
//        public SignResponse(String message, String signedPdfPath) {
//            this.message = message;
//            this.signedPdfPath = signedPdfPath;
//        }
//        public String getMessage() { return message; }
//        public String getSignedPdfPath() { return signedPdfPath; }
//    }
//
//    // ===== Containers =====
//    public static class ExternalBlankSignatureContainer implements IExternalSignatureContainer {
//        private byte[] messageDigest;
//        public byte[] getMessageDigest() { return messageDigest; }
//
//        @Override
//        public byte[] sign(InputStream data) throws GeneralSecurityException {
//            try {
//                ByteArrayOutputStream buffer = new ByteArrayOutputStream();
//                byte[] tmp = new byte[4096];
//                int n;
//                while ((n = data.read(tmp)) != -1) {
//                    buffer.write(tmp, 0, n);
//                }
//                byte[] bytes = buffer.toByteArray();
//
//                messageDigest = DigestAlgorithms.digest(
//                        new ByteArrayInputStream(bytes),
//                        MessageDigest.getInstance(DigestAlgorithms.SHA256)
//                );
//            } catch (IOException e) {
//                throw new GeneralSecurityException(e);
//            }
//            return new byte[0];
//        }
//
//        @Override
//        public void modifySigningDictionary(PdfDictionary signDic) {
//            signDic.put(PdfName.Filter, PdfName.Adobe_PPKLite);
//            signDic.put(PdfName.SubFilter, PdfName.Adbe_pkcs7_detached);
//        }
//    }
//
//    public static class CmsSignatureContainer implements IExternalSignatureContainer {
//        private final byte[] cms;
//        public CmsSignatureContainer(byte[] cms) { this.cms = cms; }
//        @Override
//        public byte[] sign(InputStream data) { return cms; }
//        @Override
//        public void modifySigningDictionary(PdfDictionary signDic) {}
//    }
//
//    // ===== Endpoint: getHash =====
//    @PostMapping("/getHash")
//    public ResponseEntity<?> getHash(@RequestBody GetHashRequest request) {
//        try {
//            // Validation
//            if (!StringUtils.hasText(request.getFilePath()) || !Files.exists(Paths.get(request.getFilePath()))) {
//                return ResponseEntity.badRequest().body("Đường dẫn file PDF không hợp lệ hoặc không tồn tại.");
//            }
//            if (!StringUtils.hasText(request.getCertBase64())) {
//                return ResponseEntity.badRequest().body("Chứng chỉ base64 không được rỗng.");
//            }
//
//            // Parse certificate
//            byte[] certDer;
//            try {
//                certDer = Base64.getDecoder().decode(request.getCertBase64());
//            } catch (IllegalArgumentException e) {
//                return ResponseEntity.badRequest().body("Chứng chỉ base64 không hợp lệ.");
//            }
//
//            CertificateFactory cf = CertificateFactory.getInstance("X.509");
//            X509Certificate cert;
//            try (ByteArrayInputStream bais = new ByteArrayInputStream(certDer)) {
//                cert = (X509Certificate) cf.generateCertificate(bais);
//            }
//
//            Certificate[] chain = new Certificate[]{cert};
//
//            String srcPath = request.getFilePath();
//            String destPath = buildPreparedPath(srcPath);
//
//            int estimatedSize = 32768;
//            ExternalBlankSignatureContainer external = new ExternalBlankSignatureContainer();
//
//            try (PdfReader reader = new PdfReader(srcPath);
//                 FileOutputStream fos = new FileOutputStream(destPath)) {
//
//                PdfSigner signer = new PdfSigner(reader, fos, new StampingProperties());
//
//                // QUAN TRỌNG: Thiết lập field name TRƯỚC KHI thiết lập appearance
//                signer.setFieldName("DigitalSignature2");
//
//                // Thiết lập signature appearance với đầy đủ thông tin
//                setupCompleteSignatureAppearance(signer, cert, request);
//
//                signer.signExternalContainer(external, estimatedSize);
//            }
//
//            byte[] messageDigest = external.getMessageDigest();
//
//            PdfPKCS7 pkcs7 = new PdfPKCS7(null, chain, DigestAlgorithms.SHA256, null, new BouncyCastleDigest(), false);
//            byte[] authenticatedAttr = pkcs7.getAuthenticatedAttributeBytes(messageDigest, PdfSigner.CryptoStandard.CMS, null, null);
//            byte[] hashToSign = DigestAlgorithms.digest(new ByteArrayInputStream(authenticatedAttr), MessageDigest.getInstance(DigestAlgorithms.SHA256));
//
//            String hashBase64 = Base64.getEncoder().encodeToString(hashToSign);
//
//            System.out.println("Prepared PDF created: " + destPath + " exists=" + new File(destPath).exists());
//
//            // Kiểm tra signature field đã được tạo
//            verifySignatureField(destPath);
//
//            return ResponseEntity.ok(new GetHashResponse(hashBase64, destPath));
//        } catch (Exception ex) {
//            ex.printStackTrace();
//            return ResponseEntity.status(500).body("Lỗi: " + ex.getMessage());
//        }
//    }
//
//    // ===== Endpoint: sign =====
//    @PostMapping("/sign")
//    public ResponseEntity<?> sign(@RequestBody SignRequest req) {
//        try {
//            // Validation
//            if (!StringUtils.hasText(req.getPreparedPdfPath()) || !Files.exists(Paths.get(req.getPreparedPdfPath()))) {
//                return ResponseEntity.badRequest().body("Đường dẫn prepared PDF không hợp lệ hoặc không tồn tại.");
//            }
//            if (!StringUtils.hasText(req.getSignatureBase64())) {
//                return ResponseEntity.badRequest().body("Chuỗi chữ ký base64 không được rỗng.");
//            }
//            if (!StringUtils.hasText(req.getCertPath()) || !Files.exists(Paths.get(req.getCertPath()))) {
//                return ResponseEntity.badRequest().body("Đường dẫn file .cer signer không hợp lệ hoặc không tồn tại.");
//            }
//            if (!StringUtils.hasText(req.getRootCertPath()) || !Files.exists(Paths.get(req.getRootCertPath()))) {
//                return ResponseEntity.badRequest().body("Đường dẫn file .cer rootCA không hợp lệ hoặc không tồn tại.");
//            }
//
//            byte[] sigBytes;
//            try {
//                sigBytes = Base64.getDecoder().decode(req.getSignatureBase64());
//            } catch (IllegalArgumentException e) {
//                return ResponseEntity.badRequest().body("Chuỗi chữ ký base64 không hợp lệ: " + e.getMessage());
//            }
//
//            // Load certificates
//            CertificateFactory cf = CertificateFactory.getInstance("X.509");
//            X509Certificate signerCert;
//            X509Certificate rootCert;
//            try (InputStream in = new FileInputStream(req.getCertPath())) {
//                signerCert = (X509Certificate) cf.generateCertificate(in);
//            }
//            try (InputStream in = new FileInputStream(req.getRootCertPath())) {
//                rootCert = (X509Certificate) cf.generateCertificate(in);
//            }
//
//            Certificate[] chain = new Certificate[]{signerCert, rootCert};
//
//            String prepared = req.getPreparedPdfPath();
//            String signedPath = buildSignedPathFromPrepared(prepared);
//
//            // Extract digest from prepared PDF
//            byte[] messageDigest = extractByteRangeDigest(prepared, "DigitalSignature", DigestAlgorithms.SHA256);
//
//            // Create PKCS7 signature
//            PdfPKCS7 pkcs7 = new PdfPKCS7(null, chain, DigestAlgorithms.SHA256, null, new BouncyCastleDigest(), false);
//            pkcs7.setExternalDigest(sigBytes, null, "RSA");
//            byte[] cms = pkcs7.getEncodedPKCS7(messageDigest, PdfSigner.CryptoStandard.CMS, null, null, null);
//
//            if (cms.length > 32768) {
//                return ResponseEntity.badRequest().body("Signature size vượt quá estimatedSize (32768).");
//            }
//
//            // Apply signature to PDF
//            try (PdfDocument doc = new PdfDocument(new PdfReader(prepared));
//                 FileOutputStream fos = new FileOutputStream(signedPath)) {
//                PdfSigner.signDeferred(doc, "DigitalSignature", fos, new CmsSignatureContainer(cms));
//            }
//
//            System.out.println("Signed PDF created: " + signedPath);
//
//            // Kiểm tra chữ ký trong file final
//            verifyFinalSignature(signedPath);
//
//            return ResponseEntity.ok(new SignResponse("Ký thành công", signedPath));
//        } catch (Exception e) {
//            e.printStackTrace();
//            return ResponseEntity.badRequest().body("Thất bại: " + e.getMessage());
//        }
//    }
//
//    // ===== Helper Methods =====
//    private void setupCompleteSignatureAppearance(PdfSigner signer, X509Certificate cert, GetHashRequest request) throws IOException {
//        PdfSignatureAppearance appearance = signer.getSignatureAppearance();
//
//        // Lấy thông tin từ certificate
//        String signerName = extractCommonName(cert.getSubjectX500Principal().getName());
//        String currentDate = new SimpleDateFormat("dd/MM/yyyy HH:mm:ss").format(new Date());
//
//        // Thiết lập thông tin cơ bản
//        appearance.setReason("Digital Document Signature");
//        appearance.setLocation("Vietnam");
//        appearance.setSignatureCreator(signerName);
//        appearance.setCertificate(cert);
//
//        // Thiết lập vị trí hiển thị
//        Rectangle rect = new Rectangle(
//                request.getSignatureX(),
//                request.getSignatureY(),
//                request.getSignatureWidth(),
//                request.getSignatureHeight()
//        );
//        appearance.setPageRect(rect);
//        appearance.setPageNumber(request.getPageNumber());
//
//        // QUAN TRỌNG: Thiết lập rendering mode để hiển thị
//        appearance.setRenderingMode(PdfSignatureAppearance.RenderingMode.DESCRIPTION);
//
//        // Tạo text hiển thị trên chữ ký
//        String layer2Text = String.format(
//                "Digitally signed by:\n%s\nDate: %s\nReason: %s",
//                signerName,
//                currentDate,
//                "Digital Document Signature"
//        );
//
//        appearance.setLayer2Text(layer2Text);
//        appearance.setLayer2FontSize(9.0f);
//
//        System.out.println("=== Signature Appearance Setup ===");
//        System.out.println("Signer: " + signerName);
//        System.out.println("Position: (" + request.getSignatureX() + ", " + request.getSignatureY() + ")");
//        System.out.println("Size: " + request.getSignatureWidth() + "x" + request.getSignatureHeight());
//        System.out.println("Page: " + request.getPageNumber());
//        System.out.println("Text: " + layer2Text);
//        System.out.println("===========================");
//    }
//
//    private void verifySignatureField(String pdfPath) {
//        try (PdfDocument doc = new PdfDocument(new PdfReader(pdfPath))) {
//            PdfAcroForm form = PdfAcroForm.getAcroForm(doc, false);
//            if (form != null) {
//                PdfFormField sigField = form.getField("DigitalSignature");
//                if (sigField != null) {
//                    System.out.println("✓ Signature field 'DigitalSignature' found");
//                    System.out.println("✓ Field type: " + sigField.getFormType());
//                    System.out.println("✓ Widgets count: " + sigField.getWidgets().size());
//
//                    if (!sigField.getWidgets().isEmpty()) {
//                        PdfArray rect = sigField.getWidgets().get(0).getRectangle();
//                        System.out.println("✓ Field rectangle: " + rect);
//                    }
//                } else {
//                    System.out.println("✗ Signature field 'DigitalSignature' NOT found!");
//                }
//
//                // List all fields
//                System.out.println("All form fields:");
//                for (String fieldName : form.getFormFields().keySet()) {
//                    System.out.println("  - " + fieldName);
//                }
//            } else {
//                System.out.println("✗ No AcroForm found in PDF!");
//            }
//        } catch (Exception e) {
//            System.err.println("Error verifying signature field: " + e.getMessage());
//        }
//    }
//
//    private void verifyFinalSignature(String signedPdfPath) {
//        try (PdfDocument doc = new PdfDocument(new PdfReader(signedPdfPath))) {
//            SignatureUtil sigUtil = new SignatureUtil(doc);
//            java.util.List<String> signatureNames = sigUtil.getSignatureNames();
//
//            System.out.println("=== Final Signature Verification ===");
//            System.out.println("Total signatures found: " + signatureNames.size());
//
//            for (String name : signatureNames) {
//                System.out.println("Signature: " + name);
//                PdfPKCS7 pkcs7 = sigUtil.readSignatureData(name);
//                if (pkcs7 != null) {
//                    System.out.println("  - Signer: " + pkcs7.getSignName());
//                    System.out.println("  - Sign date: " + pkcs7.getSignDate());
//                    System.out.println("  - Reason: " + pkcs7.getReason());
//                    System.out.println("  - Location: " + pkcs7.getLocation());
//                }
//
//                // Kiểm tra signature coverage
//                PdfSignature signature = sigUtil.getSignature(name);
//                if (signature != null) {
//                    System.out.println("  - Coverage: " + sigUtil.signatureCoversWholeDocument(name));
//                    System.out.println("  - Byte range: " + signature.getByteRange());
//                }
//            }
//            System.out.println("===========================");
//        } catch (Exception e) {
//            System.err.println("Error verifying final signature: " + e.getMessage());
//        }
//    }
//
//    private String extractCommonName(String subjectDN) {
//        if (subjectDN == null) return "Unknown Signer";
//
//        String[] parts = subjectDN.split(",");
//        for (String part : parts) {
//            part = part.trim();
//            if (part.startsWith("CN=")) {
//                return part.substring(3).trim();
//            }
//        }
//        return "Unknown Signer";
//    }
//
//    private static String buildPreparedPath(String originalPath) {
//        File f = new File(originalPath);
//        String name = f.getName();
//        int dot = name.lastIndexOf('.');
//        String base = (dot > 0) ? name.substring(0, dot) : name;
//        return new File(f.getParent(), base + "_prepared.pdf").getAbsolutePath();
//    }
//
//    private static String buildSignedPathFromPrepared(String preparedPath) {
//        File f = new File(preparedPath);
//        String name = f.getName();
//        if (name.endsWith("_prepared.pdf")) {
//            name = name.substring(0, name.length() - "_prepared.pdf".length()) + "_signed.pdf";
//        } else {
//            int dot = name.lastIndexOf('.');
//            String base = (dot > 0) ? name.substring(0, dot) : name;
//            name = base + "_signed.pdf";
//        }
//        return new File(f.getParent(), name).getAbsolutePath();
//    }
//
//    private static byte[] extractByteRangeDigest(String preparedPdfPath, String fieldName, String digestAlgo) throws IOException {
//        long[] byteRange;
//        try (PdfDocument doc = new PdfDocument(new PdfReader(preparedPdfPath))) {
//            SignatureUtil sigUtil = new SignatureUtil(doc);
//            PdfSignature signature = sigUtil.getSignature(fieldName);
//            if (signature == null) {
//                throw new IOException("Signature field '" + fieldName + "' không tồn tại trong prepared PDF.");
//            }
//            PdfArray byteRangeArray = signature.getByteRange();
//            byteRange = new long[byteRangeArray.size()];
//            for (int i = 0; i < byteRangeArray.size(); i++) {
//                byteRange[i] = byteRangeArray.getAsNumber(i).longValue();
//            }
//        }
//
//        try (RandomAccessFile raf = new RandomAccessFile(preparedPdfPath, "r")) {
//            raf.seek(byteRange[0]);
//            byte[] part1 = new byte[(int) byteRange[1]];
//            raf.readFully(part1);
//
//            raf.seek(byteRange[2]);
//            byte[] part2 = new byte[(int) byteRange[3]];
//            raf.readFully(part2);
//
//            ByteArrayOutputStream baos = new ByteArrayOutputStream(part1.length + part2.length);
//            baos.write(part1);
//            baos.write(part2);
//
//            return DigestAlgorithms.digest(new ByteArrayInputStream(baos.toByteArray()), MessageDigest.getInstance(digestAlgo));
//        } catch (NoSuchAlgorithmException e) {
//            throw new RuntimeException(e);
//        }
//    }
//}