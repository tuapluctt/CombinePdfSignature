package cmc.ca.CombinePdfSignature.controller;

import cmc.ca.CombinePdfSignature.model.dto.*;
import cmc.ca.CombinePdfSignature.service.PdfSignatureService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import javax.validation.Valid;
import java.io.FileNotFoundException;

@Slf4j
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v2/pdf-signature")
public class CombinePdfSignatureController {

    private final PdfSignatureService pdfSignService;

    /**
     * API lấy hash
     */
    @PostMapping("/getHash")
    public ResponseEntity<?> getHash(@RequestBody @Valid GetHashRequest request) {
        try {
            GetHashResponse hashResponse = pdfSignService.getHash(request);
            return ResponseEntity.ok(hashResponse);
        }catch (FileNotFoundException e) {
            log.error("File not found", e);
            return ResponseEntity.badRequest().build(); // hoặc trả message đơn giản
        } catch (Exception e) {
            log.error("Error in getHash", e);
            return ResponseEntity.internalServerError().build();
        }
    }

    @PostMapping("/sign")
    public ResponseEntity<?> sign(@RequestBody @Valid SignRequest req) {
        try {
            SignResponse result = pdfSignService.sign(req);
            return ResponseEntity.ok(result);
        } catch (Exception e) {
            log.error("Error in sign", e);
            return ResponseEntity.badRequest()
                    .body(new SignResponse("Ký thất bại: " + e.getMessage(), null));
        }
    }
}
