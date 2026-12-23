package com.yahyaelomari.healthpack.document.service;

import com.yahyaelomari.healthpack.document.config.ClinicProperties;
import com.yahyaelomari.healthpack.document.config.SigningProperties;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.cert.X509Certificate;
import java.time.Clock;
import java.time.Instant;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.TimeZone;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.interactive.digitalsignature.PDSignature;
import org.apache.pdfbox.pdmodel.interactive.digitalsignature.SignatureOptions;
import org.bouncycastle.asn1.ASN1EncodableVector;
import org.bouncycastle.asn1.DERSet;
import org.bouncycastle.asn1.cms.Attribute;
import org.bouncycastle.asn1.cms.AttributeTable;
import org.bouncycastle.asn1.cms.CMSAttributes;
import org.bouncycastle.asn1.ess.ESSCertIDv2;
import org.bouncycastle.asn1.ess.SigningCertificateV2;
import org.bouncycastle.asn1.pkcs.PKCSObjectIdentifiers;
import org.bouncycastle.cert.jcajce.JcaCertStore;
import org.bouncycastle.cms.CMSAttributeTableGenerator;
import org.bouncycastle.cms.CMSException;
import org.bouncycastle.cms.CMSProcessableByteArray;
import org.bouncycastle.cms.CMSSignedDataGenerator;
import org.bouncycastle.cms.DefaultSignedAttributeTableGenerator;
import org.bouncycastle.cms.jcajce.JcaSignerInfoGeneratorBuilder;
import org.bouncycastle.operator.OperatorCreationException;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import org.bouncycastle.operator.jcajce.JcaDigestCalculatorProviderBuilder;
import org.springframework.core.io.FileSystemResource;
import org.springframework.stereotype.Service;

/**
 * Puts the clinic's digital signature on a PDF (PAdES, level B-B). It proves who issued the file and that
 * nobody has changed it since. It is added behind the finished file, so what was rendered stays as it is.
 */
@Service
public class PdfSigner {

    /** What a PAdES signature is called inside a PDF. */
    private static final COSName PADES = COSName.getPDFName("ETSI.CAdES.detached");

    /** Room for the signature and its certificate. PDFBox leaves the space before it signs. */
    private static final int SIGNATURE_BYTES = 16 * 1024;

    private final ClinicProperties clinic;
    private final Clock clock;
    private final PrivateKey key;
    private final X509Certificate certificate;

    /** A wrong file or password stops the service when it starts, and not at the first document. */
    public PdfSigner(SigningProperties settings, ClinicProperties clinic, Clock clock)
            throws IOException, GeneralSecurityException {
        this.clinic = clinic;
        this.clock = clock;
        if (!settings.isOn()) {
            this.key = null;
            this.certificate = null;
            return;
        }
        char[] password =
                settings.password() == null ? new char[0] : settings.password().toCharArray();
        KeyStore keys = KeyStore.getInstance("PKCS12");
        try (InputStream file = new FileSystemResource(settings.keystore()).getInputStream()) {
            keys.load(file, password);
        }
        String alias = Collections.list(keys.aliases()).getFirst();
        this.key = (PrivateKey) keys.getKey(alias, password);
        this.certificate = (X509Certificate) keys.getCertificate(alias);
    }

    public boolean isOn() {
        return key != null;
    }

    public byte[] sign(byte[] pdf) {
        Instant now = clock.instant();
        try (PDDocument document = Loader.loadPDF(pdf);
                SignatureOptions space = new SignatureOptions()) {
            // Nobody would trust a signature that was made with an expired certificate
            certificate.checkValidity(Date.from(now));
            space.setPreferredSignatureSize(SIGNATURE_BYTES);
            PDSignature signature = new PDSignature();
            signature.setFilter(PDSignature.FILTER_ADOBE_PPKLITE);
            signature.setSubFilter(PADES);
            signature.setName(clinic.name());
            signature.setSignDate(calendar(now));
            document.addSignature(signature, content -> sealFor(content.readAllBytes()), space);
            ByteArrayOutputStream signed = new ByteArrayOutputStream();
            document.saveIncremental(signed);
            return signed.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("The clinic's signing certificate can't be used", e);
        }
    }

    private byte[] sealFor(byte[] content) throws IOException {
        try {
            String algorithm = "EC".equals(key.getAlgorithm()) ? "SHA256withECDSA" : "SHA256withRSA";
            CMSSignedDataGenerator generator = new CMSSignedDataGenerator();
            generator.addSignerInfoGenerator(
                    new JcaSignerInfoGeneratorBuilder(new JcaDigestCalculatorProviderBuilder().build())
                            .setSignedAttributeGenerator(signedAttributes())
                            .build(new JcaContentSignerBuilder(algorithm).build(key), certificate));
            generator.addCertificates(new JcaCertStore(List.of(certificate)));
            return generator
                    .generate(new CMSProcessableByteArray(content), false)
                    .getEncoded();
        } catch (OperatorCreationException | CMSException | GeneralSecurityException e) {
            throw new IOException(e);
        }
    }

    /**
     * PAdES asks for two things on top of a plain signature: the certificate's fingerprint is signed too, so
     * nobody can swap the certificate, and the time is in the PDF only.
     */
    private CMSAttributeTableGenerator signedAttributes() throws GeneralSecurityException {
        byte[] fingerprint = MessageDigest.getInstance("SHA-256").digest(certificate.getEncoded());
        ASN1EncodableVector extra = new ASN1EncodableVector();
        extra.add(new Attribute(
                PKCSObjectIdentifiers.id_aa_signingCertificateV2,
                new DERSet(new SigningCertificateV2(new ESSCertIDv2(fingerprint)))));
        CMSAttributeTableGenerator usual = new DefaultSignedAttributeTableGenerator(new AttributeTable(extra));
        return parameters -> usual.getAttributes(parameters).remove(CMSAttributes.signingTime);
    }

    private static Calendar calendar(Instant time) {
        Calendar calendar = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        calendar.setTime(Date.from(time));
        return calendar;
    }
}
