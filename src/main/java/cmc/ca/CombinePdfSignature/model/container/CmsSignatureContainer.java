package cmc.ca.CombinePdfSignature.model.container;
import com.itextpdf.signatures.IExternalSignatureContainer;
import com.itextpdf.kernel.pdf.PdfDictionary;
import lombok.RequiredArgsConstructor;

import java.io.InputStream;

@RequiredArgsConstructor
public class CmsSignatureContainer implements IExternalSignatureContainer {
    private final byte[] cms;

    @Override
    public byte[] sign(InputStream data) { return cms; }

    @Override
    public void modifySigningDictionary(PdfDictionary signDic) {}
}
