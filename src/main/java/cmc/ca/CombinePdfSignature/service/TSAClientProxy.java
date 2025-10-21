package cmc.ca.CombinePdfSignature.service;


import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.itextpdf.signatures.ITSAClient;
import org.bouncycastle.tsp.TSPAlgorithms;
import org.bouncycastle.tsp.TimeStampRequest;
import org.bouncycastle.tsp.TimeStampRequestGenerator;
import org.bouncycastle.tsp.TimeStampResponse;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigInteger;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

public class TSAClientProxy implements ITSAClient {
    
    private final String TsaUrl;
    private final  String username;
    private final String password;
    private String authToken;
    private final ObjectMapper objectMapper;

    public TSAClientProxy(String TsaUrl, String username, String password) {
        this.TsaUrl = TsaUrl;
        this.username = username;
        this.password = password;
        this.objectMapper = new ObjectMapper();
    }


    @Override
    public int getTokenSizeEstimate() {
        return 4096;
    }

    @Override
    public MessageDigest getMessageDigest() throws GeneralSecurityException {
        return MessageDigest.getInstance("SHA-256");
    }

    // Đăng nhập lấy JWT token
    private void authenticate() throws Exception {
        if (authToken != null) {
            return; // Đã có token
        }

        URL loginUrl = new URL("http://localhost:3001/api/auth/login");
        HttpURLConnection conn = (HttpURLConnection) loginUrl.openConnection();
        conn.setRequestMethod("POST");
        conn.setDoOutput(true);
        conn.setRequestProperty("Content-Type", "application/json");

        // Tạo login request
        String loginJson = String.format("{\"username\":\"%s\",\"password\":\"%s\"}", username, password);

        try (OutputStream os = conn.getOutputStream()) {
            os.write(loginJson.getBytes());
        }

        // Đọc response
        if (conn.getResponseCode() == 200) {
            try (InputStream is = conn.getInputStream()) {
                JsonNode response = objectMapper.readTree(is);
                authToken = response.get("token").asText();
                System.out.println("Authentication successful");
            }
        } else {
            throw new Exception("Authentication failed: " + conn.getResponseCode());
        }
    }

    @Override
    public byte[] getTimeStampToken(byte[] bytes) throws Exception {
        // 1. Đăng nhập lấy token
        authenticate();

        String hashBase64 = Base64.getEncoder().encodeToString(bytes);
        System.out.println("Hash (Base64): " + hashBase64);

        // 2. Tạo TimeStampReq bằng BouncyCastle
        TimeStampRequestGenerator reqGen = new TimeStampRequestGenerator();
        reqGen.setCertReq(true);

        BigInteger nonce = new BigInteger(64, new SecureRandom());

        TimeStampRequest request = reqGen.generate(
                TSPAlgorithms.SHA256,
                bytes,
                nonce
        );
        byte[] requestBytes = request.getEncoded();

        // 3. Tạo URL với query param ?hash=...
        URL url = new URL(TsaUrl);
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setRequestMethod("POST");
        conn.setDoOutput(true);
        conn.setRequestProperty("Content-Type", "application/timestamp-query");
        conn.setRequestProperty("Accept", "application/timestamp-reply");
        conn.setRequestProperty("Authorization", "Bearer " + authToken);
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