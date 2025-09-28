package cmc.ca.CombinePdfSignature.model.dto;

import lombok.Data;

@Data
public class GetHashRequest {
    private String filePath;
    private String certBase64;
    private SignAppearanceRequest signAppearanceRequest;
}