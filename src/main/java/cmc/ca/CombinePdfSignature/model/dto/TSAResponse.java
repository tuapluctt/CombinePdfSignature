package cmc.ca.CombinePdfSignature.model.dto;

import lombok.Data;

@Data
public class TSAResponse {
    private boolean success;
    private String message;
    private int status;
    private String statusString;
    private boolean hasToken;
    private String timestampToken;
    private int tokenSize;
    private String generationTime;
    private String serialNumber;
}