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

@Service
@Slf4j
@RequiredArgsConstructor
public class PdfSignatureService {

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
        String srcPath = request.getFilePath();
        String destPath = buildPreparedPath(srcPath);

        ExternalBlankSignatureContainer external = new ExternalBlankSignatureContainer();

        try (PdfReader reader = new PdfReader(srcPath);
             FileOutputStream fos = new FileOutputStream(destPath)) {

            PdfSigner signer = new PdfSigner(reader, fos, new StampingProperties().useAppendMode());
            signer.setFieldName(fieldName);
            setupCompleteSignatureAppearance(signer, cert, request.getSignAppearanceRequest());
            signer.signExternalContainer(external, 32768);
        }

        byte[] messageDigest = external.getMessageDigest();
        PdfPKCS7 pkcs7 = new PdfPKCS7(null, chain, DigestAlgorithms.SHA256, null, new BouncyCastleDigest(), false);
        byte[] authenticatedAttr = pkcs7.getAuthenticatedAttributeBytes(messageDigest, PdfSigner.CryptoStandard.CMS, null, null);
        byte[] hashToSign = DigestAlgorithms.digest(new ByteArrayInputStream(authenticatedAttr), MessageDigest.getInstance(DigestAlgorithms.SHA256));

        GetHashResponse resp = new GetHashResponse();
        resp.setHash(Base64.getEncoder().encodeToString(hashToSign));
        resp.setPreparedPdfPath(destPath);
        resp.setSignatureFieldName(fieldName);
        return resp;
    }

    public SignResponse sign(SignRequest req) throws Exception {
        validateSignRequest(req);

        byte[] sigBytes = Base64.getDecoder().decode(req.getSignatureBase64());

        CertificateFactory cf = CertificateFactory.getInstance("X.509");
        X509Certificate signerCert;
        try (InputStream in = new FileInputStream(req.getCertPath())) {
            signerCert = (X509Certificate) cf.generateCertificate(in);
        }

        Certificate[] chain = new Certificate[]{signerCert};
        String prepared = req.getPreparedPdfPath();
        String signedPath = buildSignedPathFromPrepared(prepared);

        byte[] messageDigest = extractByteRangeDigest(prepared, req.getFieldName(), DigestAlgorithms.SHA256);
        PdfPKCS7 pkcs7 = new PdfPKCS7(null, chain, DigestAlgorithms.SHA256, null, new BouncyCastleDigest(), false);
        pkcs7.setExternalDigest(sigBytes, null, "RSA");


        ITSAClient tsaClient = new TSAClientProxy();


        byte[] cms = pkcs7.getEncodedPKCS7(messageDigest, PdfSigner.CryptoStandard.CMS, tsaClient, null, null);
//        byte[] cms = pkcs7.getEncodedPKCS7(messageDigest, PdfSigner.CryptoStandard.CMS, null, null, null);
        if (cms.length > 32768) {
            throw new IllegalArgumentException("Signature size vượt quá estimatedSize (32768).");
        }

        try (PdfDocument doc = new PdfDocument(new PdfReader(prepared));
             FileOutputStream fos = new FileOutputStream(signedPath)) {
            PdfSigner.signDeferred(doc, req.getFieldName(), fos, new cmc.ca.CombinePdfSignature.model.container.CmsSignatureContainer(cms));
        }

        log.info("Signed PDF created: {}", signedPath);

        SignResponse signResponse = new SignResponse();
        signResponse.setMessage("Ký thành công");
        signResponse.setSignedPdfPath(signedPath);
        return signResponse;
    }

    private void validateGetHashRequest(GetHashRequest request) {
        if (!StringUtils.hasText(request.getFilePath()) || !Files.exists(Paths.get(request.getFilePath()))) {
            throw new IllegalArgumentException("Đường dẫn file PDF không hợp lệ hoặc không tồn tại.");
        }
        if (!StringUtils.hasText(request.getCertBase64())) {
            throw new IllegalArgumentException("Chứng chỉ base64 không được rỗng.");
        }
    }

    private void validateSignRequest(SignRequest req) {
        if (!StringUtils.hasText(req.getPreparedPdfPath()) || !Files.exists(Paths.get(req.getPreparedPdfPath()))) {
            throw new IllegalArgumentException("Đường dẫn prepared PDF không hợp lệ hoặc không tồn tại.");
        }
        if (!StringUtils.hasText(req.getSignatureBase64())) {
            throw new IllegalArgumentException("Chuỗi chữ ký base64 không được rỗng.");
        }
        if (!StringUtils.hasText(req.getCertPath()) || !Files.exists(Paths.get(req.getCertPath()))) {

            throw new IllegalArgumentException("Đường dẫn file .cer signer không hợp lệ hoặc không tồn tại.");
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

    private static byte[] extractByteRangeDigest(String preparedPdfPath, String fieldName, String digestAlgo) throws IOException {
        long[] byteRange;
        try (PdfDocument doc = new PdfDocument(new PdfReader(preparedPdfPath))) {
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

        try (RandomAccessFile raf = new RandomAccessFile(preparedPdfPath, "r")) {
            raf.seek(byteRange[0]);
            byte[] part1 = new byte[(int) byteRange[1]];
            raf.readFully(part1);

            raf.seek(byteRange[2]);
            byte[] part2 = new byte[(int) byteRange[3]];
            raf.readFully(part2);

            ByteArrayOutputStream baos = new ByteArrayOutputStream(part1.length + part2.length);
            baos.write(part1);
            baos.write(part2);

            return DigestAlgorithms.digest(new ByteArrayInputStream(baos.toByteArray()), MessageDigest.getInstance(digestAlgo));
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException(e);
        }
    }
}