package cmc.ca.CombinePdfSignature.service;


import com.itextpdf.signatures.ITSAClient;
import lombok.RequiredArgsConstructor;
import org.bouncycastle.tsp.TSPAlgorithms;
import org.bouncycastle.tsp.TimeStampRequest;
import org.bouncycastle.tsp.TimeStampRequestGenerator;
import org.bouncycastle.tsp.TimeStampResponse;
import org.springframework.beans.factory.annotation.Value;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigInteger;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

@RequiredArgsConstructor
public class TSAClientProxy implements ITSAClient {

    @Value("${tsa.proxy.url}")
    private String proxyUrl;

    @Override
    public int getTokenSizeEstimate() {
        return 4096;
    }

    @Override
    public MessageDigest getMessageDigest() throws GeneralSecurityException {
        return MessageDigest.getInstance("SHA-256");
    }

    @Override
    public byte[] getTimeStampToken(byte[] bytes) throws Exception {
        String hashBase64 = Base64.getEncoder().encodeToString(bytes);
        System.out.println("Hash (Base64): " + hashBase64);

        // Tạo TimeStampReq bằng BouncyCastle
        TimeStampRequestGenerator reqGen = new TimeStampRequestGenerator();
        reqGen.setCertReq(true);

        BigInteger nonce = new BigInteger(64, new SecureRandom());

        TimeStampRequest request = reqGen.generate(
                TSPAlgorithms.SHA256,
                bytes,
                nonce
        );
        byte[] requestBytes = request.getEncoded();

        // Tạo URL với query param ?hash=...
        URL url = new URL(proxyUrl);
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setRequestMethod("POST");
        conn.setDoOutput(true);
        conn.setRequestProperty("Content-Type", "application/timestamp-query");
        conn.setRequestProperty("Accept", "application/timestamp-reply");
        // TSA có thể yêu cầu header khác, API key, basic auth, puclic

    //    conn.setRequestProperty("X-API-Key", "demo-api-key-123"); // truyền API key nếu STA yêu cầu

        // Thêm Basic Auth nếu TSA yêu cầu basic auth
//        String username = "demo-user";
//        String password = "demo-pass";
//        String auth = username + ":" + password;
//        String encodedAuth = Base64.getEncoder().encodeToString(auth.getBytes());
//        conn.setRequestProperty("Authorization", "Basic " + encodedAuth);

        // Gửi request (có thể gửi trống body nếu proxy chỉ dùng query param)
        try (OutputStream os = conn.getOutputStream()) {
            os.write(requestBytes);
        }

        // Đọc TSR trả về
        // Đọc TSR trả về thủ công (Java 8)
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (InputStream is = conn.getInputStream()) {
            byte[] buffer = new byte[4096];
            int len;
            while ((len = is.read(buffer)) != -1) {
                baos.write(buffer, 0, len);
            }
        }
        byte[] respBytes = baos.toByteArray();

        // Parse response để kiểm tra (optional)
        TimeStampResponse tsResp = new TimeStampResponse(respBytes);
        tsResp.validate(request);

        System.out.println("TSR status: " + tsResp.getStatusString());
        System.out.println("Policy: " + tsResp.getTimeStampToken().getTimeStampInfo().getPolicy());
        System.out.println("GenTime: " + tsResp.getTimeStampToken().getTimeStampInfo().getGenTime());

        // Trả về nguyên token (DER)
        return tsResp.getTimeStampToken().getEncoded();
    }
}
