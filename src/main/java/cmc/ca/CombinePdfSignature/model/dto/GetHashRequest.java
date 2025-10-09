package cmc.ca.CombinePdfSignature.model.dto;

import lombok.Data;

@Data
public class GetHashRequest {
    private String pdfBase64;
    private String certBase64;
    private SignAppearanceRequest signAppearanceRequest;
}