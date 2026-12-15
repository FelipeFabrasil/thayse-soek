package com.sabrinadecker.scheduling.service;

import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.Image;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import com.sabrinadecker.scheduling.domain.ServiceOffering;
import com.sabrinadecker.scheduling.repository.ServiceOfferingRepository;
import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.text.NumberFormat;
import java.util.List;
import java.util.Locale;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PriceCatalogPdfService {

    private static final Color INK = new Color(0x5b, 0x2c, 0x2c);
    private static final Color ACCENT = new Color(0xc4, 0x8e, 0x82);
    private static final Color BLUSH = new Color(0xf5, 0xe0, 0xdb);
    private static final Color MUTED = new Color(0x8a, 0x6a, 0x66);
    private static final String LOGO_PATH = "brand/sabrina-decker-logo.jpg";
    private static final NumberFormat BRL =
            NumberFormat.getCurrencyInstance(Locale.forLanguageTag("pt-BR"));

    private final ServiceOfferingRepository repository;

    public PriceCatalogPdfService(ServiceOfferingRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public byte[] generate() {
        List<ServiceOffering> services =
                repository.findAllByOrderByNameAsc().stream().filter(ServiceOffering::isActive).toList();

        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Document document = new Document(PageSize.A4, 42, 42, 36, 36);
            PdfWriter.getInstance(document, out);
            document.open();

            addBrandHeader(document);
            addTitle(document);
            addTagline(document, "Cada detalhe, uma extensão da sua beleza.");
            document.add(spacer(8));
            addServicesTable(document, services);
            document.add(spacer(16));
            addClosing(document);

            document.close();
            return out.toByteArray();
        } catch (DocumentException | IOException ex) {
            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR, "Falha ao gerar tabela de valores", ex);
        }
    }

    private void addBrandHeader(Document document) throws DocumentException, IOException {
        PdfPTable header = new PdfPTable(2);
        header.setWidthPercentage(100);
        header.setWidths(new float[] {1.0f, 4.0f});

        PdfPCell logoCell = new PdfPCell();
        logoCell.setBorder(PdfPCell.NO_BORDER);
        logoCell.setVerticalAlignment(Element.ALIGN_MIDDLE);
        Image logo = loadLogo();
        if (logo != null) {
            logo.scaleToFit(56, 56);
            logoCell.addElement(logo);
        }
        header.addCell(logoCell);

        PdfPCell textCell = new PdfPCell();
        textCell.setBorder(PdfPCell.NO_BORDER);
        textCell.setVerticalAlignment(Element.ALIGN_MIDDLE);
        textCell.setPaddingLeft(8);

        Font brandFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 16, INK);
        Font roleFont = FontFactory.getFont(FontFactory.HELVETICA, 9, MUTED);
        Paragraph brand = new Paragraph("Sabrina Decker", brandFont);
        brand.setSpacingAfter(2);
        Paragraph role = new Paragraph("Nail Designer", roleFont);
        textCell.addElement(brand);
        textCell.addElement(role);
        header.addCell(textCell);

        document.add(header);
        document.add(spacer(6));

        PdfPTable rule = new PdfPTable(1);
        rule.setWidthPercentage(100);
        PdfPCell line = new PdfPCell();
        line.setFixedHeight(2f);
        line.setBackgroundColor(ACCENT);
        line.setBorder(PdfPCell.NO_BORDER);
        rule.addCell(line);
        document.add(rule);
    }

    private void addTitle(Document document) throws DocumentException {
        Font titleFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 20, INK);
        Paragraph title = new Paragraph("Tabela de Valores", titleFont);
        title.setAlignment(Element.ALIGN_CENTER);
        title.setSpacingBefore(12);
        title.setSpacingAfter(4);
        document.add(title);
    }

    private void addTagline(Document document, String text) throws DocumentException {
        Font tagFont = FontFactory.getFont(FontFactory.HELVETICA_OBLIQUE, 10, MUTED);
        Paragraph tagline = new Paragraph(text, tagFont);
        tagline.setAlignment(Element.ALIGN_CENTER);
        tagline.setSpacingAfter(2);
        document.add(tagline);
    }

    private void addServicesTable(Document document, List<ServiceOffering> services)
            throws DocumentException {
        if (services.isEmpty()) {
            Font emptyFont = FontFactory.getFont(FontFactory.HELVETICA, 11, MUTED);
            Paragraph empty = new Paragraph("Nenhum serviço ativo no momento.", emptyFont);
            empty.setAlignment(Element.ALIGN_CENTER);
            document.add(empty);
            return;
        }

        PdfPTable table = new PdfPTable(2);
        table.setWidthPercentage(100);
        table.setWidths(new float[] {3.4f, 1.2f});
        table.setSpacingBefore(4);

        Font headerFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10, INK);
        table.addCell(headerCell("Serviço", headerFont, Element.ALIGN_LEFT));
        table.addCell(headerCell("Valor", headerFont, Element.ALIGN_RIGHT));

        Font nameFont = FontFactory.getFont(FontFactory.HELVETICA, 10, INK);
        Font descFont = FontFactory.getFont(FontFactory.HELVETICA, 8, MUTED);
        Font priceFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10, INK);

        boolean stripe = false;
        for (ServiceOffering service : services) {
            Color bg = stripe ? BLUSH : Color.WHITE;
            stripe = !stripe;

            Phrase namePhrase = new Phrase();
            namePhrase.add(new Phrase(service.getName(), nameFont));
            if (service.getDescription() != null && !service.getDescription().isBlank()) {
                namePhrase.add(new Phrase("\n" + service.getDescription().trim(), descFont));
            }

            PdfPCell nameCell = new PdfPCell(namePhrase);
            nameCell.setBorder(PdfPCell.NO_BORDER);
            nameCell.setBackgroundColor(bg);
            nameCell.setPadding(7);
            nameCell.setPaddingBottom(8);
            table.addCell(nameCell);

            PdfPCell priceCell = new PdfPCell(new Phrase(formatPrice(service.getPrice()), priceFont));
            priceCell.setBorder(PdfPCell.NO_BORDER);
            priceCell.setBackgroundColor(bg);
            priceCell.setHorizontalAlignment(Element.ALIGN_RIGHT);
            priceCell.setVerticalAlignment(Element.ALIGN_MIDDLE);
            priceCell.setPadding(7);
            table.addCell(priceCell);
        }

        document.add(table);
    }

    private void addClosing(Document document) throws DocumentException {
        Font thanksFont = FontFactory.getFont(FontFactory.HELVETICA_OBLIQUE, 11, ACCENT);
        Paragraph thanks = new Paragraph("Obrigada pela confiança!", thanksFont);
        thanks.setAlignment(Element.ALIGN_CENTER);
        document.add(thanks);
    }

    private PdfPCell headerCell(String text, Font font, int alignment) {
        PdfPCell cell = new PdfPCell(new Phrase(text, font));
        cell.setBorder(PdfPCell.NO_BORDER);
        cell.setBorderWidthBottom(1f);
        cell.setBorderColorBottom(ACCENT);
        cell.setPadding(6);
        cell.setPaddingBottom(8);
        cell.setHorizontalAlignment(alignment);
        return cell;
    }

    private Paragraph spacer(float points) {
        Paragraph p = new Paragraph(" ");
        p.setLeading(points);
        return p;
    }

    private String formatPrice(BigDecimal price) {
        if (price == null) {
            return "Sob consulta";
        }
        return BRL.format(price);
    }

    private Image loadLogo() {
        try {
            ClassPathResource resource = new ClassPathResource(LOGO_PATH);
            if (!resource.exists()) {
                return null;
            }
            try (InputStream in = resource.getInputStream()) {
                return Image.getInstance(in.readAllBytes());
            }
        } catch (Exception ignored) {
            return null;
        }
    }
}
