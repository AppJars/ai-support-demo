/*-
 * #%L
 * AI Support - Demo
 * %%
 * Copyright (C) 2023 - 2026 Flowing Code
 * %%
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 * #L%
 */
package com.appjars.aisupport.demo.tools;

import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import dev.langchain4j.data.image.Image;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.LocalDate;
import java.util.Base64;
import java.util.Locale;
import java.util.Map;
import javax.imageio.ImageIO;
import org.springframework.context.annotation.Description;
import org.springframework.stereotype.Component;

/**
 * Customer-facing tools over a small, fictional registry of Zephyr One mowers. The Support Assistant
 * is assigned this whole class, so it also receives any tool added here later.
 */
@Component
@Description("Look up registered Zephyr One mowers, their warranty and the dock wiring")
public class MowerRegistryTools {

    /** Warranty periods from the Zephyr One Support Guide, section 3. */
    private static final int MOWER_WARRANTY_MONTHS = 36;
    private static final int BATTERY_WARRANTY_MONTHS = 60;
    private static final int DOCK_WARRANTY_MONTHS = 24;

    record Mower(String owner, LocalDate purchased, String firmware, String batteryBatch,
            String boundaryModule) {}

    static final Map<String, Mower> REGISTRY = Map.of(
            "ZO-2207-0418", new Mower("Sophia", LocalDate.of(2024, 4, 12), "ZephyrOS 3.1",
                    "PowerCell L2, batch 2022-11", "standard"),
            "ZO-2311-1093", new Mower("Leo", LocalDate.of(2025, 5, 20), "ZephyrOS 3.2",
                    "PowerCell L2, batch 2024-08", "B12"),
            "ZO-2402-0077", new Mower("Leo", LocalDate.of(2023, 9, 2), "ZephyrOS 3.2",
                    "PowerCell L2, batch 2023-06", "standard"));

    @Tool("Finds a registered Zephyr One by its serial number: owner, purchase date, firmware, "
            + "battery batch and boundary module")
    public String lookUpMower(@P("serial number, such as ZO-2207-0418") String serialNumber) {
        final Mower mower = REGISTRY.get(normalize(serialNumber));
        if (mower == null) {
            return notFound(serialNumber);
        }
        return """
                Serial: %s
                Owner: %s
                Purchased: %s
                Firmware: %s
                Battery: %s
                Boundary module: %s""".formatted(normalize(serialNumber), mower.owner(), mower.purchased(),
                mower.firmware(), mower.batteryBatch(), mower.boundaryModule());
    }

    @Tool("Checks which parts of a Zephyr One are still under warranty today")
    public String checkWarranty(@P("serial number, such as ZO-2207-0418") String serialNumber) {
        final Mower mower = REGISTRY.get(normalize(serialNumber));
        if (mower == null) {
            return notFound(serialNumber);
        }
        final LocalDate today = LocalDate.now();
        return """
                Serial: %s (purchased %s)
                Mower unit: %s
                PowerCell L2 battery: %s
                HomeBase Z dock: %s""".formatted(normalize(serialNumber), mower.purchased(),
                coverage(mower.purchased(), MOWER_WARRANTY_MONTHS, today),
                coverage(mower.purchased(), BATTERY_WARRANTY_MONTHS, today),
                coverage(mower.purchased(), DOCK_WARRANTY_MONTHS, today));
    }

    /** Returns an image, which ai-support stores with the answer and hands to models that read it. */
    @Tool("Shows a diagram of the boundary-wire connectors on the HomeBase Z dock")
    public Image showDockWiringDiagram() {
        return Image.builder()
                .base64Data(Base64.getEncoder().encodeToString(drawWiringDiagram()))
                .mimeType("image/png")
                .build();
    }

    private static String coverage(LocalDate purchased, int months, LocalDate today) {
        final LocalDate end = purchased.plusMonths(months);
        return (end.isAfter(today) ? "covered until " : "expired on ") + end;
    }

    private static String notFound(String serialNumber) {
        return "No Zephyr One is registered with serial " + serialNumber
                + ". Serial numbers look like ZO-XXXX-YYYY.";
    }

    private static String normalize(String serialNumber) {
        return serialNumber == null ? "" : serialNumber.strip().toUpperCase(Locale.ROOT);
    }

    private static byte[] drawWiringDiagram() {
        final BufferedImage image = new BufferedImage(480, 280, BufferedImage.TYPE_INT_RGB);
        final Graphics2D g = image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, 480, 280);

            // Boundary wire leaving each connector
            g.setStroke(new BasicStroke(4));
            g.setColor(new Color(0x2E7D32));
            g.drawPolyline(new int[] {190, 90, 40}, new int[] {150, 150, 60}, 3);
            g.drawPolyline(new int[] {290, 390, 440}, new int[] {150, 150, 60}, 3);

            // Dock
            g.setStroke(new BasicStroke(2));
            g.setColor(new Color(0xECEFF1));
            g.fillRoundRect(170, 100, 140, 110, 18, 18);
            g.setColor(new Color(0x37474F));
            g.drawRoundRect(170, 100, 140, 110, 18, 18);

            // Connectors
            for (int x : new int[] {190, 290}) {
                g.setColor(new Color(0xFFB300));
                g.fillOval(x - 12, 138, 24, 24);
                g.setColor(new Color(0x37474F));
                g.drawOval(x - 12, 138, 24, 24);
            }

            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 14));
            g.drawString("L", 186, 132);
            g.drawString("R", 286, 132);
            g.drawString("HomeBase Z", 202, 192);
            g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 13));
            g.drawString("Boundary wire (left)", 20, 48);
            g.drawString("Boundary wire (right)", 330, 48);
            g.drawString("Press each connector in until it clicks; a loose one shows E-27.", 40, 250);
        } finally {
            g.dispose();
        }
        final ByteArrayOutputStream png = new ByteArrayOutputStream();
        try {
            ImageIO.write(image, "png", png);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return png.toByteArray();
    }
}
