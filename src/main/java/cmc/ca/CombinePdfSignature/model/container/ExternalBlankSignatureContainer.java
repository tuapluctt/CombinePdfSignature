package cmc.ca.CombinePdfSignature.model.container;

import com.itextpdf.kernel.pdf.PdfDictionary;
import com.itextpdf.kernel.pdf.PdfName;
import com.itextpdf.signatures.IExternalSignatureContainer;

import java.io.IOException;
import java.io.InputStream;
import java.security.GeneralSecurityException;

import com.itextpdf.signatures.DigestAlgorithms;
import lombok.Getter;

import java.io.*;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;

@Getter
public class ExternalBlankSignatureContainer implements IExternalSignatureContainer {
    private byte[] messageDigest;

    @Override
    public byte[] sign(InputStream data) throws GeneralSecurityException {
        try {
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] tmp = new byte[4096];
            int n;
            while ((n = data.read(tmp)) != -1) {
                buffer.write(tmp, 0, n);
            }
            byte[] bytes = buffer.toByteArray();

            messageDigest = DigestAlgorithms.digest(
                    new ByteArrayInputStream(bytes),
                    MessageDigest.getInstance(DigestAlgorithms.SHA256)
            );
        } catch (IOException e) {
            throw new GeneralSecurityException(e);
        }
        return new byte[0];
    }

    @Override
    public void modifySigningDictionary(PdfDictionary signDic) {
        signDic.put(PdfName.Filter, PdfName.Adobe_PPKLite);
        signDic.put(PdfName.SubFilter, PdfName.Adbe_pkcs7_detached);
    }
}
