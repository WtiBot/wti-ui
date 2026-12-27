package net.wti.ui.demo.wtilang.r2;

import com.badlogic.gdx.scenes.scene2d.Actor;
import net.wti.ui.components.wti.doc.WtiDoc;
import net.wti.ui.components.wti.doc.WtiDocEmbed;
import net.wti.ui.components.wti.doc.WtiDocFailure;
import net.wti.ui.components.wti.doc.WtiDocLink;
import net.wti.ui.components.wti.doc.WtiDocResult;
import net.wti.ui.components.wti.doc.WtiDocUnsupported;
import net.wti.ui.components.wti.view.WtiDocListener;
import net.wti.ui.components.wti.view.WtiDocStyle;
import net.wti.ui.demo.wtilang.api.WtiDemoInteractionListener;
import net.wti.ui.demo.wtilang.api.WtiDemoRendererAdapter;
import net.wti.ui.demo.wtilang.api.WtiDialectPin;
import net.wti.ui.demo.wtilang.api.WtiExampleEntry;
import net.wti.ui.demo.wtilang.api.WtiRenderedDocument;
import net.wti.ui.demo.wtilang.renderer.ObservingWtiDocPage;
import net.wti.ui.demo.wtilang.renderer.WtiLegacyRenderedDocument;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;
import java.util.function.Consumer;

/// {@link WtiDemoRendererAdapter} wiring the vendored lossless r2 parser ({@link WtiR2DocSource})
/// into the shared {@link net.wti.ui.components.wti.view.WtiDocPage} renderer.
public final class WtiR2DemoRendererAdapter implements WtiDemoRendererAdapter {

    private static final char[] HEX_DIGITS = "0123456789abcdef".toCharArray();

    private final WtiR2DocSource source;
    private final WtiDocStyle style;
    private final WtiDialectPin dialectPin;

    public WtiR2DemoRendererAdapter(WtiDocStyle style) {
        this(new WtiR2DocSource(), style, WtiDialectPin.r2Pinned());
    }

    public WtiR2DemoRendererAdapter(WtiR2DocSource source, WtiDocStyle style, WtiDialectPin dialectPin) {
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
        final String sourceText = entry.getSourceText();
        final String revision = entry.getId() + "@" + sha256Hex(sourceText);
        final WtiR2DocSource.ParseSnapshot snapshot = source.parseWithDiagnostics(revision, sourceText);
        final WtiDocResult result = snapshot.getDocResult();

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
                : java.util.Collections.<WtiDocUnsupported>emptyList();
        final WtiLegacyRenderedDocument delegate = new WtiLegacyRenderedDocument(
                page, result, hostListener, unsupportedNodes, revision);
        return new R2RenderedDocument(delegate, snapshot);
    }

    private static final class R2RenderedDocument implements WtiRenderedDocument {

        private final WtiLegacyRenderedDocument delegate;
        private final WtiR2DocSource.ParseSnapshot snapshot;

        R2RenderedDocument(WtiLegacyRenderedDocument delegate, WtiR2DocSource.ParseSnapshot snapshot) {
            this.delegate = delegate;
            this.snapshot = snapshot;
        }

        @Override
        public Actor getActor() {
            return delegate.getActor();
        }

        @Override
        public WtiDoc getDocument() {
            return delegate.getDocument();
        }

        @Override
        public WtiDocFailure getFailure() {
            return delegate.getFailure();
        }

        @Override
        public List<WtiDocUnsupported> getUnsupportedNodes() {
            return delegate.getUnsupportedNodes();
        }

        @Override
        public boolean isSuccess() {
            return delegate.isSuccess();
        }

        @Override
        public String getStatusSummary() {
            final List<String> diags = snapshot.getFormattedDiagnostics();
            final int unsupportedCount = delegate.getUnsupportedNodes().size();
            if (diags.isEmpty() && unsupportedCount == 0) {
                return "Parsed cleanly (wti-r2 lossless).";
            }
            if (!diags.isEmpty()) {
                return "wti-r2: " + diags.size() + " diagnostic(s) — first: " + diags.get(0);
            }
            return "wti-r2 parsed with " + unsupportedCount + " marker node(s).";
        }

        @Override
        public boolean toggleEmbed(String address) {
            return delegate.toggleEmbed(address);
        }

        @Override
        public void collapseAll() {
            delegate.collapseAll();
        }

        @Override
        public void jumpTo(String address) {
            delegate.jumpTo(address);
        }

        @Override
        public List<String> getOpenEmbedAddresses() {
            return delegate.getOpenEmbedAddresses();
        }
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
            throw new IllegalStateException("SHA-256 MessageDigest unavailable", e);
        }
    }
}
