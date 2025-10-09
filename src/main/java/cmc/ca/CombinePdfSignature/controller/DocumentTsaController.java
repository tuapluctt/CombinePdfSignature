package cmc.ca.CombinePdfSignature.controller;

import cmc.ca.CombinePdfSignature.model.dto.DocumentTsRequest;
import cmc.ca.CombinePdfSignature.service.TSAClientProxy;
import com.itextpdf.kernel.pdf.*;
import com.itextpdf.signatures.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.security.Security;
import java.util.List;

@Slf4j
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v2/pdf-signature")
public class DocumentTsaController {
    @Value("${tsa.proxy.url}")
    private String TSA_URL;

    @PostMapping(value = "/timestamp")
    public ResponseEntity<String> timestampOnly(@RequestBody DocumentTsRequest request) throws Exception {

        File file = new File(request.getPathFile());
        Security.addProvider(new BouncyCastleProvider());

        String outputPath = buildPreparedPath(request.getPathFile());
        FileOutputStream fos = new FileOutputStream(outputPath);
        PdfReader reader = new PdfReader(file);
        PdfSigner signer = new PdfSigner(reader, fos, new StampingProperties().useAppendMode());

        
        // Tạo field timestamp riêng
        String tsFieldName = "Timestamp_" + System.currentTimeMillis();
        ITSAClient tsaClient = new TSAClientBouncyCastle(TSA_URL,null,null,8192,"SHA-256"); // client để gọi TSA

        // Chữ ký timestamp riêng, không cần private key
        signer.timestamp(tsaClient, tsFieldName);

        return ResponseEntity.ok()
                .body(outputPath);
    }

    @PostMapping(value = "/timestamp-check")
    public ResponseEntity<String> timestampcheck(@RequestBody DocumentTsRequest request) throws Exception {

        try (PdfReader r = new PdfReader(request.getPathFile());
             PdfDocument d = new PdfDocument(r)) {
            SignatureUtil util = new SignatureUtil(d);
            List<String> names = util.getSignatureNames();
            for (String name : names) {
                PdfDictionary sig = util.getSignatureDictionary(name);
                System.out.println("Field=" + name
                        + " Filter=" + sig.getAsName(PdfName.Filter)
                        + " SubFilter=" + sig.getAsName(PdfName.SubFilter));
            }
        }
        return ResponseEntity.ok()
                .body("OK");
    }


    private static String buildPreparedPath(String originalPath) {
        java.io.File f = new java.io.File(originalPath);
        String name = f.getName();
        int dot = name.lastIndexOf('.');
        String base = (dot > 0) ? name.substring(0, dot) : name;
        return new java.io.File(f.getParent(), base + "_document-timestamp.pdf").getAbsolutePath();
    }
}
