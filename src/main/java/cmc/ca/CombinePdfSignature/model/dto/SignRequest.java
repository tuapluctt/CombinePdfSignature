package cmc.ca.CombinePdfSignature.model.dto;

import lombok.Data;

@Data
public class SignRequest {
    private String preparedPdfBase64;
    private String signatureBase64;
    private String certBase64;
    private String fieldName;
}
