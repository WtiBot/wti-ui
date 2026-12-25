package net.wti.ui.demo.wtilang.api;

import net.wti.ui.components.wti.doc.WtiDocSource;
import net.wti.ui.demo.wtilang.editor.WtiRegionLocator;

/// Bundles the parser source, renderer adapter, and region locator for one {@link WtiDialectMode}.
public interface WtiDialectProvider {

    WtiDialectMode getMode();

    WtiDialectPin getDialectPin();

    WtiDemoRendererAdapter getRendererAdapter();

    WtiDocSource getDocSource();

    WtiRegionLocator getRegionLocator();
}
