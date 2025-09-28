package cmc.ca.CombinePdfSignature.model.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class GetHashResponse {
    private String hash;
    private String preparedPdfPath;
    private String signatureFieldName;

    public GetHashResponse() {

    }
}
