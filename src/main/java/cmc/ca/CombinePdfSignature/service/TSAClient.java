package cmc.ca.CombinePdfSignature.service;

import cmc.ca.CombinePdfSignature.model.dto.TsaResponse;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.itextpdf.signatures.ITSAClient;
import org.bouncycastle.cms.CMSSignedData;
import org.bouncycastle.tsp.TimeStampToken;
import org.bouncycastle.tsp.TimeStampTokenInfo;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Base64;

public class TSAClient implements ITSAClient {
    private final String TsaUrl;
    private final  String username;
    private final String password;
    private String authToken;
    private final ObjectMapper objectMapper;

    public TSAClient(String tsaUrl, String username, String password) {
        TsaUrl = tsaUrl;
        this.username = username;
        this.password = password;
        this.objectMapper = new ObjectMapper();
    }

    @Override
    public int getTokenSizeEstimate() {
        return 0;
    }

    @Override
    public MessageDigest getMessageDigest() throws GeneralSecurityException {
        return MessageDigest.getInstance("SHA-256");
    }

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
        // 1. Đăng nhập lấy token truy cập
        authenticate();

        // 2. Tạo hash base64
        String hashBase64 = Base64.getEncoder().encodeToString(bytes);
        System.out.println("Hash (Base64): " + hashBase64);

        // 3. Gửi hash đến TSA (REST API)
        URL url = new URL(TsaUrl);
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setRequestMethod("POST");
        conn.setDoOutput(true);
        conn.setRequestProperty("Content-Type", "application/json");
        conn.setRequestProperty("Accept", "application/json");
        conn.setRequestProperty("Authorization", "Bearer " + authToken);

        String jsonBody = String.format("{\"hash\": \"%s\"}", hashBase64);
        try (OutputStream os = conn.getOutputStream()) {
            os.write(jsonBody.getBytes(StandardCharsets.UTF_8));
        }

        int responseCode = conn.getResponseCode();
        InputStream responseStream = (responseCode >= 200 && responseCode < 300)
                ? conn.getInputStream()
                : conn.getErrorStream();

        // 4. Dùng Jackson parse JSON
        ObjectMapper mapper = new ObjectMapper();
        TsaResponse res = mapper.readValue(responseStream, TsaResponse.class);

        // 5. Kiểm tra phản hồi
        if (!res.isSuccess()) {
            String code = res.getError() != null ? res.getError().getCode() : "UNKNOWN";
            String msg = res.getError() != null ? res.getError().getMessage() : res.getMessage();
            throw new RuntimeException("❌ TSA Error [" + code + "]: " + msg);
        }

        // 6. Lấy token
        if (res.getData() == null || res.getData().getTimestampToken() == null) {
            throw new RuntimeException("Phản hồi không chứa timestampToken hợp lệ.");
        }

        byte[] tokenBytes = Base64.getDecoder().decode(res.getData().getTimestampToken());

        System.out.println("✅ Nhận TimeStampToken, kích thước: " + tokenBytes.length + " bytes");

        // 7. (Tuỳ chọn) xác thực token
        try {
            TimeStampToken tsToken = new TimeStampToken(new CMSSignedData(tokenBytes));
            TimeStampTokenInfo info = tsToken.getTimeStampInfo();
            System.out.println("GenTime: " + info.getGenTime());
            System.out.println("Policy: " + info.getPolicy());
        } catch (Exception e) {
            System.err.println("⚠ Không parse được TimeStampToken: " + e.getMessage());
        }

        // 8. Trả về token nhị phân (DER)
        return tokenBytes;
    }


}
