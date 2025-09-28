package cmc.ca.CombinePdfSignature.model.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class SignResponse {
    private String message;
    private String signedPdfPath;

    public SignResponse() {

    }
}
