package com.yahyaelomari.healthpack.document.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.yahyaelomari.healthpack.document.config.ClinicProperties;
import com.yahyaelomari.healthpack.document.config.SigningProperties;
import com.yahyaelomari.healthpack.document.support.PdfA;
import com.yahyaelomari.healthpack.document.support.SigningKey;
import com.yahyaelomari.healthpack.document.support.TestPdf;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.interactive.digitalsignature.PDSignature;
import org.bouncycastle.asn1.ASN1InputStream;
import org.bouncycastle.asn1.cms.AttributeTable;
import org.bouncycastle.asn1.cms.CMSAttributes;
import org.bouncycastle.asn1.pkcs.PKCSObjectIdentifiers;
import org.bouncycastle.cert.X509CertificateHolder;
import org.bouncycastle.cms.CMSException;
import org.bouncycastle.cms.CMSProcessableByteArray;
import org.bouncycastle.cms.CMSSignedData;
import org.bouncycastle.cms.CMSSignerDigestMismatchException;
import org.bouncycastle.cms.SignerInformation;
import org.bouncycastle.cms.jcajce.JcaSimpleSignerInfoVerifierBuilder;
import org.bouncycastle.operator.OperatorCreationException;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PdfSignerTest {

    private static final ClinicProperties CLINIC =
            new ClinicProperties("HealthPack Clinic", "1 Example Street, 75000 Paris", "+33 1 00 00 00 00");

    private static SigningProperties key;

    @BeforeAll
    static void makeKey(@TempDir Path directory) throws IOException, InterruptedException {
        key = SigningKey.createIn(directory);
    }

    @Test
    void theSignatureIsTheClinicsAndTheFileStillKeepsTheArchivalStandard() throws Exception {
        byte[] original = TestPdf.confirmation();

        byte[] signed = signer(Clock.systemUTC()).sign(original);

        assertThat(signed).startsWith(original); // it is added behind the file
        assertThat(PdfA.violations(signed)).isEmpty();
        PDSignature signature = signatureOf(signed);
        assertThat(signature.getName()).isEqualTo("HealthPack Clinic");
        assertThat(signature.getSubFilter()).isEqualTo("ETSI.CAdES.detached");
        assertThat(isGenuine(signed)).isTrue();

        AttributeTable signedToo = signerOf(new CMSSignedData(sealIn(signed))).getSignedAttributes();
        assertThat(signedToo.get(PKCSObjectIdentifiers.id_aa_signingCertificateV2))
                .isNotNull();
        assertThat(signedToo.get(CMSAttributes.signingTime)).isNull();
    }

    @Test
    void oneChangedByteBreaksTheSignature() throws Exception {
        byte[] signed = signer(Clock.systemUTC()).sign(TestPdf.confirmation());
        int title = new String(signed, StandardCharsets.ISO_8859_1).indexOf("/Producer");
        signed[title + 12]++;

        assertThatThrownBy(() -> isGenuine(signed)).isInstanceOf(CMSSignerDigestMismatchException.class);
    }

    @Test
    void anExpiredCertificateSignsNothing() throws Exception {
        PdfSigner signer = signer(Clock.offset(Clock.systemUTC(), Duration.ofDays(1000)));
        byte[] pdf = TestPdf.confirmation();

        assertThatThrownBy(() -> signer.sign(pdf)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void aWrongPasswordStopsTheServiceWhenItStarts() {
        SigningProperties wrong = new SigningProperties(key.keystore(), "wrong");

        assertThatThrownBy(() -> new PdfSigner(wrong, CLINIC, Clock.systemUTC()))
                .isInstanceOf(IOException.class);
        assertThat(key).asString().doesNotContain(key.password());
    }

    @Test
    void withoutAKeyNothingIsSigned() throws Exception {
        assertThat(new PdfSigner(new SigningProperties("", ""), CLINIC, Clock.systemUTC()).isOn())
                .isFalse();
        assertThat(signer(Clock.systemUTC()).isOn()).isTrue();
    }

    private static PdfSigner signer(Clock clock) throws GeneralSecurityException, IOException {
        return new PdfSigner(key, CLINIC, clock);
    }

    private static PDSignature signatureOf(byte[] pdf) throws IOException {
        try (PDDocument document = Loader.loadPDF(pdf)) {
            List<PDSignature> signatures = document.getSignatureDictionaries();
            assertThat(signatures).hasSize(1);
            return signatures.getFirst();
        }
    }

    /** Checks it the way a PDF reader does: against the file as it is now, with the certificate inside. */
    private static boolean isGenuine(byte[] pdf)
            throws IOException, CMSException, GeneralSecurityException, OperatorCreationException {
        PDSignature signature = signatureOf(pdf);
        CMSSignedData seal =
                new CMSSignedData(new CMSProcessableByteArray(signature.getSignedContent(pdf)), sealIn(pdf));
        SignerInformation signer = signerOf(seal);
        X509CertificateHolder certificate = (X509CertificateHolder)
                seal.getCertificates().getMatches(signer.getSID()).iterator().next();
        return signer.verify(new JcaSimpleSignerInfoVerifierBuilder().build(certificate));
    }

    /** The signature without the zeros that fill the rest of its space. */
    private static byte[] sealIn(byte[] pdf) throws IOException {
        try (ASN1InputStream space = new ASN1InputStream(signatureOf(pdf).getContents(pdf))) {
            return space.readObject().getEncoded();
        }
    }

    private static SignerInformation signerOf(CMSSignedData seal) {
        return seal.getSignerInfos().getSigners().iterator().next();
    }
}
