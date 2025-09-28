package cmc.ca.CombinePdfSignature.model.dto;

import lombok.Data;

@Data
public class SignRequest {
    private String preparedPdfPath;
    private String signatureBase64;
    private String certPath;
    private String fieldName;
    private String tsaUrl; // URL của dịch vụ TSA
}
