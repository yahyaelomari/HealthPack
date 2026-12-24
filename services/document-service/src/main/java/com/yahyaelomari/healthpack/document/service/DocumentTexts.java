package com.yahyaelomari.healthpack.document.service;

import com.yahyaelomari.healthpack.document.domain.PdfFile;
import com.yahyaelomari.healthpack.document.domain.StoredDocument;
import com.yahyaelomari.healthpack.document.exception.UnusableFileException;
import com.yahyaelomari.healthpack.document.storage.DocumentStore;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Service;

/** What a document says, read from its file each time. The text is about a patient, so it is neither kept nor logged. */
@Service
@RequiredArgsConstructor
public class DocumentTexts {

    private final DocumentStore store;

    /**
     * @return one text for each page
     * @throws UnusableFileException when the file is lost or isn't the one that was stored. Never an empty text, which
     *     would look like a document that says nothing
     */
    public List<String> pagesOf(StoredDocument document) {
        byte[] pdf = store.find(document.getObjectKey())
                .orElseThrow(() -> new UnusableFileException(document.getId(), "is not in the storage"));
        if (!PdfFile.fingerprintOf(pdf).equals(document.getSha256())) {
            throw new UnusableFileException(document.getId(), "was changed in the storage");
        }
        try (PDDocument file = Loader.loadPDF(pdf)) {
            PDFTextStripper reader = new PDFTextStripper();
            List<String> pages = new ArrayList<>();
            for (int page = 1; page <= file.getNumberOfPages(); page++) {
                reader.setStartPage(page);
                reader.setEndPage(page);
                pages.add(reader.getText(file));
            }
            return pages;
        } catch (IOException e) {
            // Without the cause, because it can quote the file
            throw new UnusableFileException(document.getId(), "is not a PDF");
        }
    }
}
