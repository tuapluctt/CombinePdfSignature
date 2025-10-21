package cmc.ca.CombinePdfSignature.model.dto;

import lombok.Data;

@Data
public class TsaResponse {
    private boolean success;
    private String message;
    private DataContent data;
    private String timestamp;
    private ErrorContent error;

    @Data
    public static class DataContent {
        private String transactionId;
        private String timestampToken;
    }

    @Data
    public static class ErrorContent {
        private String code;
        private String message;
        private String timestamp;
    }
}