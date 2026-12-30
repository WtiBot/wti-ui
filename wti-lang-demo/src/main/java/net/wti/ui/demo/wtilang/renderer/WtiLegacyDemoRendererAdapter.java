package net.wti.ui.demo.wtilang.renderer;

import net.wti.ui.components.wti.doc.WtiDocEmbed;
import net.wti.ui.components.wti.doc.WtiDocLink;
import net.wti.ui.components.wti.doc.WtiDocResult;
import net.wti.ui.components.wti.doc.WtiDocSource;
import net.wti.ui.components.wti.doc.WtiDocUnsupported;
import net.wti.ui.components.wti.legacy.WtiLegacyDocSource;
import net.wti.ui.components.wti.view.WtiDocListener;
import net.wti.ui.components.wti.view.WtiDocStyle;
import net.wti.ui.demo.wtilang.api.WtiDemoInteractionListener;
import net.wti.ui.demo.wtilang.api.WtiDemoRendererAdapter;
import net.wti.ui.demo.wtilang.api.WtiDialectPin;
import net.wti.ui.demo.wtilang.api.WtiExampleEntry;
import net.wti.ui.demo.wtilang.api.WtiRenderedDocument;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

/// {@link WtiDemoRendererAdapter} wiring the real {@link WtiLegacyDocSource} and real
/// {@link net.wti.ui.components.wti.view.WtiDocPage} (via {@link ObservingWtiDocPage}) into
/// the standalone demo shell.
public final class WtiLegacyDemoRendererAdapter implements WtiDemoRendererAdapter {

    private static final char[] HEX_DIGITS = "0123456789abcdef".toCharArray();

    private final WtiDocSource source;
    private final WtiDocStyle style;
    private final WtiDialectPin dialectPin;

    /// Creates an adapter backed by the pinned {@link WtiLegacyDocSource}.
    ///
    /// @param style page visual style; must not be null
    public WtiLegacyDemoRendererAdapter(WtiDocStyle style) {
        this(new WtiLegacyDocSource(), style, WtiDialectPin.legacyPinned());
    }

    /// Creates an adapter with an injectable {@link WtiDocSource} seam while keeping the real
    /// {@link net.wti.ui.components.wti.view.WtiDocPage} renderer.
    ///
    /// @param source parser source seam; must not be null
    /// @param style  page visual style; must not be null
    public WtiLegacyDemoRendererAdapter(WtiDocSource source, WtiDocStyle style) {
        this(source, style, WtiDialectPin.legacyPinned());
    }

    /// Creates an adapter with explicit parser source, visual style, and dialect pin metadata.
    ///
    /// @param source     parser source seam; must not be null
    /// @param style      page visual style; must not be null
    /// @param dialectPin pinned revision metadata; must not be null
    public WtiLegacyDemoRendererAdapter(WtiDocSource source, WtiDocStyle style, WtiDialectPin dialectPin) {
        if (source == null) {
            throw new IllegalArgumentException("source must not be null");
        }
        if (style == null) {
            throw new IllegalArgumentException("style must not be null");
        }
        if (dialectPin == null) {
            throw new IllegalArgumentException("dialectPin must not be null");
        }
        this.source = source;
        this.style = style;
        this.dialectPin = dialectPin;
    }

    @Override
    public WtiDialectPin getDialectPin() {
        return dialectPin;
    }

    @Override
    public WtiRenderedDocument render(WtiExampleEntry entry, WtiDemoInteractionListener listener) {
        if (entry == null) {
            throw new IllegalArgumentException("entry must not be null");
        }
        final WtiDemoInteractionListener hostListener = listener == null
                ? WtiDemoInteractionListener.NONE
                : listener;
        // Pass source verbatim without trimming or line-ending normalization.
        final String sourceText = entry.getSourceText();
        final String revision = buildRevision(entry.getId(), sourceText);
        final WtiDocResult result = source.parse(revision, sourceText);
        if (result == null) {
            throw new IllegalStateException("WtiDocSource returned null for revision " + revision);
        }

        final WtiDocListener docListener = new WtiDocListener() {
            @Override
            public void linkOpened(WtiDocLink link) {
                hostListener.onLinkOpened(link);
            }

            @Override
            public void separateEmbedOpened(WtiDocEmbed embed) {
                hostListener.onSeparateEmbedOpened(embed);
            }
        };

        final ObservingWtiDocPage page = new ObservingWtiDocPage(style, docListener, new Consumer<List<String>>() {
            @Override
            public void accept(List<String> openAddresses) {
                hostListener.onViewStateChanged(openAddresses);
            }
        });
        page.show(result, sourceText);
        page.beginObserving();

        final List<WtiDocUnsupported> unsupportedNodes = result.isSuccess()
                ? WtiLegacyRenderedDocument.collectUnsupported(result.getDoc())
                : Collections.<WtiDocUnsupported>emptyList();

        return new WtiLegacyRenderedDocument(page, result, hostListener, unsupportedNodes, revision);
    }

    /// Builds a deterministic, collision-resistant revision id from entry id and UTF-8 SHA-256.
    private static String buildRevision(String entryId, String sourceText) {
        return entryId + "@" + sha256Hex(sourceText);
    }

    private static String sha256Hex(String text) {
        try {
            final MessageDigest digest = MessageDigest.getInstance("SHA-256");
            final byte[] bytes = digest.digest(text.getBytes(StandardCharsets.UTF_8));
            final char[] hex = new char[bytes.length * 2];
            for (int i = 0; i < bytes.length; i++) {
                final int value = bytes[i] & 0xFF;
                hex[i * 2] = HEX_DIGITS[value >>> 4];
                hex[i * 2 + 1] = HEX_DIGITS[value & 0x0F];
            }
            return new String(hex);
        } catch (NoSuchAlgorithmException e) {
            // SHA-256 is required on every Java 8 runtime.
            throw new IllegalStateException("SHA-256 MessageDigest unavailable", e);
        }
    }
}
