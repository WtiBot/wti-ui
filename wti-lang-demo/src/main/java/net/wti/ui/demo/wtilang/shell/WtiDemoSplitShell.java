package net.wti.ui.demo.wtilang.shell;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.SelectBox;
import com.badlogic.gdx.scenes.scene2d.ui.Stack;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.Array;
import net.wti.ui.components.wti.doc.WtiDocEmbed;
import net.wti.ui.components.wti.doc.WtiDocFailure;
import net.wti.ui.components.wti.doc.WtiDocLink;
import net.wti.ui.components.wti.doc.WtiDocSource;
import net.wti.ui.components.wti.doc.WtiDocUnsupported;
import net.wti.ui.components.wti.legacy.WtiLegacyDocSource;
import net.wti.ui.demo.wtilang.api.WtiDemoInteractionListener;
import net.wti.ui.demo.wtilang.api.WtiDemoRendererAdapter;
import net.wti.ui.demo.wtilang.api.WtiDemoShellView;
import net.wti.ui.demo.wtilang.api.WtiExampleCatalog;
import net.wti.ui.demo.wtilang.api.WtiExampleEntry;
import net.wti.ui.demo.wtilang.api.WtiFeatureStatus;
import net.wti.ui.demo.wtilang.api.WtiRenderedDocument;
import net.wti.ui.demo.wtilang.editor.InMemoryWtiDocumentStore;
import net.wti.ui.demo.wtilang.editor.WtiDocumentStore;
import net.wti.ui.demo.wtilang.editor.WtiLegacyEmbedSpanScanner;
import net.wti.ui.demo.wtilang.editor.WtiRegionLocator;
import net.wti.ui.demo.wtilang.editor.ui.WtiScopedEditorBridge;
import net.wti.ui.demo.wtilang.editor.ui.WtiScopedEditorPanel;
import net.wti.ui.demo.wtilang.live.model.InMemoryWtiCitationProvider;
import net.wti.ui.demo.wtilang.live.model.InMemoryWtiLinkTargetProvider;
import net.wti.ui.demo.wtilang.live.model.WtiCitationHelper;
import net.wti.ui.demo.wtilang.live.model.WtiCitationStatement;
import net.wti.ui.demo.wtilang.live.model.WtiLinkTargetProvider;
import net.wti.ui.demo.wtilang.live.model.WtiLiveEditorSession;
import net.wti.ui.demo.wtilang.live.ui.WtiCrossPanelCitationProvider;
import net.wti.ui.demo.wtilang.live.ui.WtiEditorWorkspaceHost;
import net.wti.ui.demo.wtilang.live.ui.WtiMultiPanelBoardView;
import net.wti.ui.demo.wtilang.live.ui.WtiStructuredDocumentView;
import net.wti.ui.demo.wtilang.r2.WtiR2DemoRendererAdapter;
import net.wti.ui.demo.wtilang.r2.WtiR2DocSource;
import net.wti.ui.demo.wtilang.r2.WtiR2EmbedRegionLocator;

import java.io.IOException;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/// Standalone split-pane Scene2D shell for inspecting built-in WTI-lang examples.
///
/// The left pane displays the exact verbatim source text alongside its UTF-8 byte count and
/// detected line-ending style without ever trimming or normalizing the string. The right
/// pane mounts the rendered document actor on a light paper card and surfaces an explicit
/// banner whenever parsing fails or unsupported/marker-only nodes are present.
public final class WtiDemoSplitShell extends Table implements WtiDemoShellView {

    /// Callback interface wired by the host app for interactive UI zoom controls.
    public interface ZoomListener {

        /// Steps effective UI scale down.
        void onZoomOut();

        /// Resets interactive zoom to 100%.
        void onZoomReset();

        /// Steps effective UI scale up.
        void onZoomIn();
    }

    private static final String PREV_GLYPH = "\u2039";
    private static final String NEXT_GLYPH = "\u203a";

    private final WtiExampleCatalog catalog;
    private final WtiDemoRendererAdapter renderer;
    private final WtiDemoShellTheme theme;
    private final List<WtiExampleEntry> entries;

    private final SelectBox<WtiExampleEntry> selectBox;
    private final TextButton zoomOutButton;
    private final TextButton zoomResetButton;
    private final TextButton zoomInButton;
    private final Label dialectPinLabel;
    private final Label statusBadgeLabel;
    private final Label featureAreaLabel;
    private final Label referencesLabel;
    private final Label expectedLabel;
    private final Label limitationLabel;
    private final Label sourceHeaderStatsLabel;
    private final Label sourceLabel;
    private final ScrollPane sourceScrollPane;
    private final Label renderHeaderStatsLabel;
    private final TextButton liveEditorModeButton;
    private final TextButton editEmbedButton;
    private final Table warningSlot;
    private final Table warningBanner;
    private final Label warningBannerLabel;
    private final Table limitationSlot;
    private final Table paperCard;
    private final ScrollPane renderedScrollPane;
    private final Label footerStatusLabel;
    private final WtiDemoSeparateEmbedOverlay overlay;
    private final WtiDemoInteractionListener hostListener;
    private final WtiScopedEditorBridge editorBridge;
    private final WtiDocumentStore documentStoreRef;
    private final WtiEditorWorkspaceHost workspaceHost;
    private final WtiCrossPanelCitationProvider crossPanelCitationProvider;
    private final WtiStructuredDocumentView liveEditorView;
    private final WtiMultiPanelBoardView multiPanelView;
    private final WtiDirtySwitchBanner dirtySwitchBanner;
    private final Table citationSourceSlot;
    private final Table citationSourceBanner;
    private final Label citationSourceLabel;
    private final TextButton citationOpenPanelButton;
    private WtiCitationStatement shownCitationStatement;
    private int shownCitationStart;
    private int shownCitationEnd;
    private final TextButton multiPanelModeButton;
    private final TextButton detailsToggleButton;
    private final TextButton sourceToggleButton;
    private Table metadataSlot;
    private Table metadataBarRef;
    private Table splitTableRef;
    private Table leftPaneRef;
    private Table splitDividerRef;
    private Table rightPaneRef;
    private boolean liveEditorEnabled;
    private boolean multiPanelEnabled;
    private boolean detailsVisible;
    private boolean sourcePaneVisible = true;

    private ZoomListener zoomListener;
    private boolean updatingSelection;
    private boolean restoringOpenEmbeds;
    private int selectedIndex = -1;
    private WtiExampleEntry selectedEntry;
    private WtiRenderedDocument currentRender;
    private String displayedSourceText = "";
    private String lineEndingSummary = "None";
    private String warningBannerText = "";
    private String lastEventMessage = "Ready";
    private String statusMessage = "";
    private int openInlineEmbedCount;
    private Set<String> previousOpenInlineAddresses = new LinkedHashSet<String>();
    private String lastOpenedInlineAddress;

    /// Constructs the split shell with an in-memory document store and selects the first entry.
    public WtiDemoSplitShell(
            WtiExampleCatalog catalog,
            WtiDemoRendererAdapter renderer,
            WtiDemoShellTheme theme) {
        this(catalog, renderer, theme, new InMemoryWtiDocumentStore());
    }

    /// Constructs the split shell with an explicit {@link WtiDocumentStore} for M2 scoped edits.
    public WtiDemoSplitShell(
            WtiExampleCatalog catalog,
            WtiDemoRendererAdapter renderer,
            WtiDemoShellTheme theme,
            WtiDocumentStore documentStore) {
        if (catalog == null) {
            throw new IllegalArgumentException("catalog must not be null");
        }
        if (renderer == null) {
            throw new IllegalArgumentException("renderer must not be null");
        }
        if (theme == null) {
            throw new IllegalArgumentException("theme must not be null");
        }
        this.catalog = catalog;
        this.renderer = renderer;
        this.theme = theme;
        final List<WtiExampleEntry> rawEntries = catalog.getEntries();
        this.entries = rawEntries == null ? Collections.<WtiExampleEntry>emptyList() : rawEntries;

        setFillParent(true);
        if (theme.getPanel() != null) {
            setBackground(theme.getPanel());
        }

        this.selectBox = new SelectBox<WtiExampleEntry>(theme.getSelectBox());
        this.zoomOutButton = new TextButton("A-", theme.getButton());
        this.zoomOutButton.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                if (zoomListener != null) {
                    zoomListener.onZoomOut();
                }
            }
        });
        this.zoomResetButton = new TextButton("100%", theme.getButton());
        this.zoomResetButton.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                if (zoomListener != null) {
                    zoomListener.onZoomReset();
                }
            }
        });
        this.zoomInButton = new TextButton("A+", theme.getButton());
        this.zoomInButton.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                if (zoomListener != null) {
                    zoomListener.onZoomIn();
                }
            }
        });
        this.dialectPinLabel = new Label(catalog.getDialectPin().toSummaryLine(), theme.getMuted());
        this.dialectPinLabel.setEllipsis(true);
        this.dialectPinLabel.setAlignment(Align.left);

        this.statusBadgeLabel = new Label("", theme.getBadgeWorks());
        this.statusBadgeLabel.setAlignment(Align.center);
        this.featureAreaLabel = new Label("", theme.getHeading());
        this.featureAreaLabel.setAlignment(Align.left);
        this.referencesLabel = new Label("", theme.getMuted());
        this.referencesLabel.setAlignment(Align.left);
        this.referencesLabel.setWrap(true);
        this.expectedLabel = new Label("", theme.getUi());
        this.expectedLabel.setWrap(true);
        this.expectedLabel.setAlignment(Align.topLeft);
        this.limitationLabel = new Label("", theme.getMuted());
        this.limitationLabel.setWrap(true);
        this.limitationLabel.setAlignment(Align.topLeft);
        this.limitationSlot = new Table();
        this.limitationSlot.top().left();

        this.sourceHeaderStatsLabel = new Label("", theme.getMuted());
        this.sourceHeaderStatsLabel.setAlignment(Align.right);
        this.sourceLabel = new Label("", theme.getSource());
        this.sourceLabel.setWrap(true);
        this.sourceLabel.setAlignment(Align.topLeft);

        final Table sourceContent = new Table();
        sourceContent.top().left();
        sourceContent.add(sourceLabel).growX().top().left().pad(12f);
        this.sourceScrollPane = new ScrollPane(sourceContent, theme.getScrollPane());
        this.sourceScrollPane.setScrollingDisabled(true, false);
        this.sourceScrollPane.setFadeScrollBars(false);
        this.sourceScrollPane.setOverscroll(false, false);

        this.renderHeaderStatsLabel = new Label("", theme.getMuted());
        this.renderHeaderStatsLabel.setAlignment(Align.right);
        this.renderHeaderStatsLabel.setEllipsis(true);

        this.editEmbedButton = new TextButton("Edit Open Embed", theme.getButton());
        this.editEmbedButton.setDisabled(true);
        this.editEmbedButton.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                if (!editEmbedButton.isDisabled()) {
                    editOpenEmbed();
                }
            }
        });

        this.warningBannerLabel = new Label("", labelStyleWithoutBackground(theme.getWarning()));
        this.warningBannerLabel.setWrap(true);
        this.warningBannerLabel.setAlignment(Align.topLeft);
        this.warningBanner = new Table();
        if (theme.getWarning().background != null) {
            this.warningBanner.setBackground(theme.getWarning().background);
        }
        this.warningBanner.add(warningBannerLabel).growX().minWidth(0f).top().left().pad(6f, 10f, 6f, 10f);
        this.warningSlot = new Table();
        this.warningSlot.top().left();

        this.paperCard = new Table();
        if (theme.getPaper() != null) {
            this.paperCard.setBackground(theme.getPaper());
        }
        this.paperCard.top().left();
        this.renderedScrollPane = new ScrollPane(paperCard, theme.getScrollPane());
        this.renderedScrollPane.setScrollingDisabled(true, false);
        this.renderedScrollPane.setFadeScrollBars(false);
        this.renderedScrollPane.setOverscroll(false, false);

        this.footerStatusLabel = new Label("", theme.getStatus());
        this.footerStatusLabel.setWrap(true);
        this.footerStatusLabel.setAlignment(Align.left);

        this.hostListener = createInteractionListener();
        final boolean useR2 = renderer instanceof WtiR2DemoRendererAdapter;
        final WtiDocSource editorSource = useR2
                ? WtiR2DocSource.strictForEditing()
                : new WtiLegacyDocSource();
        final WtiRegionLocator editorLocator = useR2
                ? new WtiR2EmbedRegionLocator()
                : new WtiLegacyEmbedSpanScanner();
        this.documentStoreRef = documentStore == null ? new InMemoryWtiDocumentStore() : documentStore;
        this.editorBridge = new WtiScopedEditorBridge(
                editorSource,
                editorLocator,
                this.documentStoreRef,
                theme,
                createEditorHostCallbacks());
        this.overlay = new WtiDemoSeparateEmbedOverlay(theme, hostListener, new Runnable() {
            @Override
            public void run() {
                if (overlay.isOverlayOpen()) {
                    lastEventMessage = "Viewing separate embed: " + overlay.getCurrentEmbedLabel();
                } else {
                    lastEventMessage = "Closed separate embed overlay";
                    if (getStage() != null) {
                        getStage().setScrollFocus(renderedScrollPane);
                    }
                }
                refreshStatusMessage();
            }
        });
        this.liveEditorEnabled = useR2;
        this.detailsVisible = !useR2;
        this.detailsToggleButton = new TextButton(detailsVisible ? "Hide Details" : "Details", theme.getButton());
        this.detailsToggleButton.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                toggleDetailsVisible();
            }
        });
        this.sourceToggleButton = new TextButton("Hide Source", theme.getButton());
        this.sourceToggleButton.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                toggleSourcePaneVisible();
            }
        });
        this.liveEditorModeButton = new TextButton(useR2 ? "Reader View" : "Live Editor", theme.getButton());
        this.liveEditorModeButton.setVisible(useR2);
        this.liveEditorModeButton.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                toggleLiveEditorMode();
            }
        });
        this.multiPanelModeButton = new TextButton("Multi-Panel", theme.getButton());
        this.multiPanelModeButton.setVisible(useR2);
        this.multiPanelModeButton.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                toggleMultiPanelMode();
            }
        });
        this.dirtySwitchBanner = new WtiDirtySwitchBanner(theme, new WtiDirtySwitchBanner.Callbacks() {
            @Override
            public void onSaveAndSwitch(int targetIndex) {
                if (liveEditorView != null) {
                    final WtiLiveEditorSession.SaveResult res = liveEditorView.getSession().save(documentStoreRef);
                    if (!res.isSaved()) {
                        lastEventMessage = res.getMessage();
                        refreshStatusMessage();
                        return;
                    }
                }
                selectIndex(targetIndex);
            }

            @Override
            public void onDiscardAndSwitch(int targetIndex) {
                if (liveEditorView != null) {
                    liveEditorView.getSession().revertToSaved();
                }
                selectIndex(targetIndex);
            }

            @Override
            public void onCancel() {
                lastEventMessage = "Kept current draft";
                refreshStatusMessage();
                if (liveEditorEnabled && liveEditorView != null) {
                    liveEditorView.focusCaretBlock();
                }
            }
        });
        this.citationSourceLabel = new Label("", labelStyleWithoutBackground(theme.getStatus()));
        this.citationSourceLabel.setWrap(true);
        this.citationSourceLabel.setAlignment(Align.topLeft);
        this.citationOpenPanelButton = new TextButton("Open Panel \u2197", theme.getButton());
        this.citationOpenPanelButton.setVisible(false);
        this.citationOpenPanelButton.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                if (shownCitationStatement != null && shownCitationStatement.isLivePanel()) {
                    jumpToCitationSource(shownCitationStatement, shownCitationStart, shownCitationEnd);
                }
            }
        });
        final TextButton citationCloseBtn = new TextButton("Close", theme.getButton());
        citationCloseBtn.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                hideCitationSourceBanner();
            }
        });
        this.citationSourceBanner = new Table();
        if (theme.getBar() != null) {
            this.citationSourceBanner.setBackground(theme.getBar());
        }
        this.citationSourceBanner.pad(6f, 10f, 6f, 10f);
        this.citationSourceBanner.add(citationSourceLabel).growX().minWidth(0f).left().padRight(8f);
        this.citationSourceBanner.add(citationOpenPanelButton).padRight(4f);
        this.citationSourceBanner.add(citationCloseBtn).right();
        this.citationSourceSlot = new Table();
        this.citationSourceSlot.top().left();

        if (useR2) {
            final WtiLinkTargetProvider provider = new InMemoryWtiLinkTargetProvider(this.entries);
            this.workspaceHost = new WtiEditorWorkspaceHost(theme);
            this.crossPanelCitationProvider = new WtiCrossPanelCitationProvider(
                    new InMemoryWtiCitationProvider(),
                    this.workspaceHost);
            this.liveEditorView = new WtiStructuredDocumentView(
                    this.workspaceHost,
                    WtiStructuredDocumentView.ToolbarMode.ALWAYS_VISIBLE,
                    provider,
                    this.documentStoreRef,
                    new WtiStructuredDocumentView.HostListener() {
                        @Override
                        public void onSourceChanged(String newSource, String liveStatus) {
                            if (!liveEditorEnabled || multiPanelEnabled) {
                                return;
                            }
                            displayedSourceText = newSource == null ? "" : newSource;
                            lineEndingSummary = detectLineEndings(displayedSourceText);
                            final int bytes = displayedSourceText.getBytes(StandardCharsets.UTF_8).length;
                            sourceHeaderStatsLabel.setText(bytes + " B \u2022 " + lineEndingSummary);
                            sourceLabel.setText(displayedSourceText);
                            if (liveStatus != null && !liveStatus.isEmpty()) {
                                lastEventMessage = liveStatus;
                                refreshStatusMessage();
                            }
                        }
                    });
            this.liveEditorView.setCitationProvider(this.crossPanelCitationProvider);
            this.liveEditorView.setCitationJumpListener(new WtiStructuredDocumentView.CitationJumpListener() {
                @Override
                public void onJumpToCitationSource(WtiCitationStatement statement, int sliceStart, int sliceEnd) {
                    jumpToCitationSource(statement, sliceStart, sliceEnd);
                }
            });
            this.liveEditorView.setEnclosingScrollPane(this.renderedScrollPane);
            this.multiPanelView = new WtiMultiPanelBoardView(
                    this.workspaceHost,
                    provider,
                    this.crossPanelCitationProvider,
                    this.documentStoreRef,
                    new WtiMultiPanelBoardView.HostListener() {
                        @Override
                        public void onActiveSourceChanged(String panelTitle, String newSource, String liveStatus) {
                            if (!multiPanelEnabled) {
                                return;
                            }
                            displayedSourceText = newSource == null ? "" : newSource;
                            lineEndingSummary = detectLineEndings(displayedSourceText);
                            final int bytes = displayedSourceText.getBytes(StandardCharsets.UTF_8).length;
                            sourceHeaderStatsLabel.setText(panelTitle + " \u2022 " + bytes + " B \u2022 " + lineEndingSummary);
                            sourceLabel.setText(displayedSourceText);
                            if (liveStatus != null && !liveStatus.isEmpty()) {
                                lastEventMessage = panelTitle + ": " + liveStatus;
                                refreshStatusMessage();
                            }
                        }

                        @Override
                        public void onCitationJumpRequested(WtiCitationStatement statement, int sliceStart, int sliceEnd) {
                            showCitationSourceBanner(statement, sliceStart, sliceEnd);
                        }
                    });
            this.multiPanelView.setEnclosingScrollPane(this.renderedScrollPane);
        } else {
            this.workspaceHost = null;
            this.crossPanelCitationProvider = null;
            this.liveEditorView = null;
            this.multiPanelView = null;
        }

        buildLayout();
        populateSelectBox();

        if (!entries.isEmpty()) {
            selectIndex(0);
        } else {
            showEmptyCatalogState();
        }
    }

    private WtiDemoInteractionListener createInteractionListener() {
        return new WtiDemoInteractionListener() {
            @Override
            public void onLinkOpened(WtiDocLink link) {
                if (link == null) {
                    return;
                }
                if (crossPanelCitationProvider != null && link.getTarget() != null
                        && link.getTarget().startsWith("cite:")) {
                    final WtiCitationStatement stmt = crossPanelCitationProvider.resolveByTarget(link.getTarget());
                    if (stmt != null) {
                        final WtiCitationHelper.InitialSlice slice =
                                WtiCitationHelper.resolveInitialSlice(stmt, link.getTarget(), "");
                        jumpToCitationSource(stmt, slice.start, slice.end);
                        return;
                    }
                    lastEventMessage = "Cited source unavailable: " + link.getTarget();
                    refreshStatusMessage();
                    return;
                }
                final String kind = link.isExternal() ? "external" : "internal";
                lastEventMessage = "Link activated (" + kind + "): " + link.getTarget();
                refreshStatusMessage();
            }

            @Override
            public void onSeparateEmbedOpened(WtiDocEmbed embed) {
                if (embed == null) {
                    return;
                }
                if (editorBridge.getPanel().isPanelOpen()) {
                    editorBridge.closeEditor();
                }
                final String parentRev = resolveCurrentRevision();
                overlay.showEmbed(parentRev, embed);
                final String mode = embed.isSmall() ? "peek" : "page";
                lastEventMessage = "Opened separate embed (" + mode + "): " + embed.getLabel();
                refreshStatusMessage();
            }

            @Override
            public void onViewStateChanged(List<String> openAddresses) {
                final Set<String> currentOpen = new LinkedHashSet<String>();
                if (openAddresses != null) {
                    currentOpen.addAll(openAddresses);
                }
                openInlineEmbedCount = currentOpen.size();
                if (!restoringOpenEmbeds) {
                    final List<String> closed = new ArrayList<String>();
                    for (String addr : previousOpenInlineAddresses) {
                        if (!currentOpen.contains(addr)) {
                            closed.add(addr);
                        }
                    }
                    final List<String> opened = new ArrayList<String>();
                    for (String addr : currentOpen) {
                        if (!previousOpenInlineAddresses.contains(addr)) {
                            opened.add(addr);
                        }
                    }
                    for (int i = 0; i < closed.size(); i++) {
                        editorBridge.onInlineEmbedCollapsed(closed.get(i));
                    }
                    for (int i = 0; i < opened.size(); i++) {
                        final String addr = opened.get(i);
                        lastOpenedInlineAddress = addr;
                        editorBridge.onInlineEmbedReopened(addr);
                    }
                }
                previousOpenInlineAddresses = currentOpen;
                if (lastOpenedInlineAddress != null && !currentOpen.contains(lastOpenedInlineAddress)) {
                    lastOpenedInlineAddress = currentOpen.isEmpty()
                            ? null
                            : new ArrayList<String>(currentOpen).get(currentOpen.size() - 1);
                }
                refreshEditButtonState();
                lastEventMessage = openInlineEmbedCount == 0
                        ? "All inline embeds closed"
                        : "Open inline embeds: " + openInlineEmbedCount;
                refreshStatusMessage();
            }
        };
    }

    private WtiScopedEditorBridge.HostCallbacks createEditorHostCallbacks() {
        return new WtiScopedEditorBridge.HostCallbacks() {
            @Override
            public void onDocumentSaved(
                    String documentId,
                    String newSource,
                    String newRevision,
                    String editedAddress,
                    String statusDetail) {
                final Set<String> toRestore = new LinkedHashSet<String>(previousOpenInlineAddresses);
                applyUpdatedSource(newSource, statusDetail, toRestore);
            }

            @Override
            public void onDocumentReopened(
                    String documentId,
                    String reopenedSource,
                    String reopenedRevision,
                    String statusDetail) {
                final Set<String> toRestore = new LinkedHashSet<String>(previousOpenInlineAddresses);
                applyUpdatedSource(reopenedSource, statusDetail, toRestore);
            }

            @Override
            public void onEditorStateChanged(String statusDetail) {
                if (statusDetail != null && !statusDetail.isEmpty()) {
                    lastEventMessage = statusDetail;
                    refreshStatusMessage();
                }
                refreshEditButtonState();
            }
        };
    }

    private void buildLayout() {
        this.metadataBarRef = buildMetadataBar();
        this.metadataSlot = new Table();
        this.metadataSlot.top().left();
        refreshMetadataSlot();

        final Table content = new Table();
        content.top().left();
        content.add(buildTopBar()).growX().row();
        content.add(buildDivider(1f, true)).height(1f).growX().row();
        content.add(metadataSlot).growX().row();
        content.add(buildSplitArea()).grow().row();
        content.add(buildDivider(1f, true)).height(1f).growX().row();
        content.add(buildFooterBar()).growX();

        final Stack layers = new Stack();
        layers.add(content);
        layers.add(overlay);
        add(layers).grow();
    }

    private Table buildTopBar() {
        final TextButton prevButton = new TextButton(PREV_GLYPH, theme.getButton());
        prevButton.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                selectPrevious();
            }
        });

        final TextButton nextButton = new TextButton(NEXT_GLYPH, theme.getButton());
        nextButton.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                selectNext();
            }
        });

        final TextButton collapseButton = new TextButton("Collapse All", theme.getButton());
        collapseButton.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                collapseAll();
            }
        });

        selectBox.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                if (updatingSelection) {
                    return;
                }
                final WtiExampleEntry chosen = selectBox.getSelected();
                if (chosen != null) {
                    if (!selectExample(chosen.getId())) {
                        event.cancel();
                    }
                    focusSelectBox();
                }
            }
        });
        selectBox.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                focusSelectBox();
            }
        });
        selectBox.getList().addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                focusSelectBox();
            }
        });
        selectBox.addListener(new InputListener() {
            @Override
            public boolean keyDown(InputEvent event, int keycode) {
                if (entries.isEmpty() || overlay.isOverlayOpen() || isSelectBoxOpen()) {
                    return false;
                }
                if (Gdx.input != null && (Gdx.input.isKeyPressed(Input.Keys.CONTROL_LEFT)
                        || Gdx.input.isKeyPressed(Input.Keys.CONTROL_RIGHT)
                        || Gdx.input.isKeyPressed(Input.Keys.SYM)
                        || Gdx.input.isKeyPressed(Input.Keys.ALT_LEFT)
                        || Gdx.input.isKeyPressed(Input.Keys.ALT_RIGHT))) {
                    return false;
                }
                if (keycode == Input.Keys.UP) {
                    selectAdjacent(-1);
                    focusSelectBox();
                    return true;
                }
                if (keycode == Input.Keys.DOWN) {
                    selectAdjacent(1);
                    focusSelectBox();
                    return true;
                }
                return false;
            }
        });

        final Table controls = new Table();
        controls.add(prevButton).width(42f).height(38f).padRight(6f);
        controls.add(selectBox).growX().minWidth(140f).height(38f).padRight(6f);
        controls.add(nextButton).width(42f).height(38f).padRight(8f);
        controls.add(sourceToggleButton).height(38f).padRight(4f);
        controls.add(detailsToggleButton).height(38f).padRight(8f);
        controls.add(zoomOutButton).height(38f).padRight(4f);
        controls.add(zoomResetButton).height(38f).padRight(4f);
        controls.add(zoomInButton).height(38f).padRight(8f);
        controls.add(collapseButton).height(38f);

        final Table topBar = new Table();
        if (theme.getBar() != null) {
            topBar.setBackground(theme.getBar());
        }
        topBar.pad(8f, 12f, 6f, 12f);
        topBar.add(controls).growX().row();
        topBar.add(dialectPinLabel).growX().minWidth(0f).padTop(4f);
        return topBar;
    }

    private Table buildMetadataBar() {
        final Table headingRow = new Table();
        headingRow.left();
        headingRow.add(statusBadgeLabel).padRight(10f);
        headingRow.add(featureAreaLabel).padRight(12f);
        headingRow.add(referencesLabel).growX().minWidth(0f);

        final Table metaBar = new Table();
        if (theme.getPanel() != null) {
            metaBar.setBackground(theme.getPanel());
        }
        metaBar.pad(6f, 12f, 6f, 12f);
        metaBar.add(headingRow).growX().left().row();
        metaBar.add(expectedLabel).growX().left().padTop(3f).row();
        metaBar.add(limitationSlot).growX().left();
        return metaBar;
    }

    private Table buildSplitArea() {
        final Table leftHeader = new Table();
        if (theme.getBar() != null) {
            leftHeader.setBackground(theme.getBar());
        }
        leftHeader.pad(5f, 12f, 5f, 12f);
        leftHeader.add(new Label("Source (exact verbatim)", theme.getUi())).left().expandX();
        leftHeader.add(sourceHeaderStatsLabel).right();

        final Table leftPane = new Table();
        leftPane.setClip(true);
        if (theme.getPanel() != null) {
            leftPane.setBackground(theme.getPanel());
        }
        leftPane.top().left();
        leftPane.add(leftHeader).growX().row();
        leftPane.add(buildDivider(1f, true)).height(1f).growX().row();
        leftPane.add(sourceScrollPane).grow();

        final Table rightHeader = new Table();
        if (theme.getBar() != null) {
            rightHeader.setBackground(theme.getBar());
        }
        rightHeader.pad(5f, 12f, 5f, 12f);
        rightHeader.add(new Label("Rendered Output", theme.getUi())).left().padRight(10f);
        rightHeader.add(liveEditorModeButton).height(34f).padRight(6f);
        rightHeader.add(multiPanelModeButton).height(34f).padRight(8f);
        rightHeader.add(editEmbedButton).height(34f).padRight(10f);
        rightHeader.add(renderHeaderStatsLabel).growX().minWidth(0f).right();

        final Table rightPane = new Table();
        rightPane.setClip(true);
        if (theme.getPanel() != null) {
            rightPane.setBackground(theme.getPanel());
        }
        rightPane.top().left();
        rightPane.add(rightHeader).growX().minWidth(0f).row();
        rightPane.add(buildDivider(1f, true)).height(1f).growX().row();
        rightPane.add(dirtySwitchBanner).growX().minWidth(0f).row();
        rightPane.add(citationSourceSlot).growX().minWidth(0f).row();
        rightPane.add(warningSlot).growX().minWidth(0f).row();
        rightPane.add(renderedScrollPane).grow().minWidth(0f).row();
        rightPane.add(editorBridge.getPanel()).growX().minWidth(0f);

        final Table split = new Table();
        this.splitTableRef = split;
        this.leftPaneRef = leftPane;
        this.splitDividerRef = buildDivider(2f, false);
        this.rightPaneRef = rightPane;
        rebuildSplitPanes();
        return split;
    }

    private void rebuildSplitPanes() {
        if (splitTableRef == null || rightPaneRef == null) {
            return;
        }
        splitTableRef.clearChildren();
        if (sourcePaneVisible && leftPaneRef != null) {
            splitTableRef.add(leftPaneRef).grow().uniformX().minWidth(0f);
            splitTableRef.add(splitDividerRef).width(2f).growY();
            splitTableRef.add(rightPaneRef).grow().uniformX().minWidth(0f);
        } else {
            splitTableRef.add(rightPaneRef).grow().minWidth(0f);
        }
        invalidateHierarchy();
    }

    private void refreshMetadataSlot() {
        if (metadataSlot == null || metadataBarRef == null) {
            return;
        }
        metadataSlot.clearChildren();
        if (detailsVisible) {
            metadataSlot.add(metadataBarRef).growX().row();
            metadataSlot.add(buildDivider(1f, true)).height(1f).growX();
        }
        invalidateHierarchy();
    }

    public void toggleDetailsVisible() {
        detailsVisible = !detailsVisible;
        detailsToggleButton.setText(detailsVisible ? "Hide Details" : "Details");
        refreshMetadataSlot();
    }

    public void toggleSourcePaneVisible() {
        sourcePaneVisible = !sourcePaneVisible;
        sourceToggleButton.setText(sourcePaneVisible ? "Hide Source" : "Show Source");
        rebuildSplitPanes();
    }

    public boolean isSourcePaneVisible() {
        return sourcePaneVisible;
    }

    public boolean isDetailsVisible() {
        return detailsVisible;
    }

    private Table buildFooterBar() {
        final Table footer = new Table();
        if (theme.getBar() != null) {
            footer.setBackground(theme.getBar());
        }
        footer.pad(5f, 12f, 6f, 12f);
        footer.add(footerStatusLabel).growX().minWidth(0f);
        return footer;
    }

    private Table buildDivider(float size, boolean horizontal) {
        final Table line = new Table();
        if (theme.getDivider() != null) {
            line.setBackground(theme.getDivider());
        }
        if (horizontal) {
            line.setHeight(size);
        } else {
            line.setWidth(size);
        }
        return line;
    }

    private void populateSelectBox() {
        updatingSelection = true;
        try {
            final Array<WtiExampleEntry> items = new Array<WtiExampleEntry>(entries.size());
            for (int i = 0; i < entries.size(); i++) {
                items.add(entries.get(i));
            }
            selectBox.setItems(items);
        } finally {
            updatingSelection = false;
        }
    }

    private void showEmptyCatalogState() {
        selectedIndex = -1;
        selectedEntry = null;
        currentRender = null;
        displayedSourceText = "";
        lineEndingSummary = "None";
        warningBannerText = "";
        openInlineEmbedCount = 0;
        previousOpenInlineAddresses = new LinkedHashSet<String>();
        lastOpenedInlineAddress = null;
        editEmbedButton.setDisabled(true);

        statusBadgeLabel.setText("EMPTY");
        statusBadgeLabel.setStyle(theme.getBadgeUnsupported());
        featureAreaLabel.setText("No examples configured");
        referencesLabel.setText("");
        expectedLabel.setText("The configured catalog returned no examples.");
        limitationLabel.setText("");
        sourceHeaderStatsLabel.setText("0 B \u2022 None");
        sourceLabel.setText("");
        renderHeaderStatsLabel.setText("No document");
        warningSlot.clearChildren();
        warningBannerLabel.setText("");
        limitationSlot.clearChildren();
        paperCard.clearChildren();
        lastEventMessage = "Catalog is empty";
        refreshStatusMessage();
    }

    /// Selects an example by its zero-based index, wrapping cleanly within catalog bounds.
    ///
    /// @return true when the catalog is non-empty and the index was applied
    public boolean selectIndex(int index) {
        if (entries.isEmpty()) {
            return false;
        }
        final int wrapped = ((index % entries.size()) + entries.size()) % entries.size();
        final WtiExampleEntry entry = entries.get(wrapped);
        if (selectedEntry != null && liveEditorView != null && liveEditorView.getSession().getSnapshot().isDirty()) {
            if (entry == selectedEntry) {
                return true;
            }
            dirtySwitchBanner.showFor(selectedEntry.getTitle(), wrapped);
            lastEventMessage = "Save or revert your draft in Live Editor before switching examples";
            refreshStatusMessage();
            return false;
        }
        dirtySwitchBanner.hideBanner();
        hideCitationSourceBanner();
        overlay.closeOverlay();

        selectedIndex = wrapped;
        selectedEntry = entry;
        displayedSourceText = entry.getSourceText();
        lineEndingSummary = detectLineEndings(displayedSourceText);
        final int byteCount = displayedSourceText.getBytes(StandardCharsets.UTF_8).length;

        updatingSelection = true;
        try {
            selectBox.setSelected(entry);
        } finally {
            updatingSelection = false;
        }

        updateMetadataBar(entry);

        sourceHeaderStatsLabel.setText(byteCount + " B \u2022 " + lineEndingSummary);
        // Never trim or normalize the source text displayed in the left pane.
        sourceLabel.setText(displayedSourceText);
        sourceScrollPane.setScrollY(0f);

        final WtiRenderedDocument rendered = renderer.render(entry, hostListener);
        if (rendered == null) {
            throw new IllegalStateException("renderer returned null for example id " + entry.getId());
        }
        currentRender = rendered;
        final List<String> openAddresses = rendered.getOpenEmbedAddresses();
        openInlineEmbedCount = openAddresses == null ? 0 : openAddresses.size();
        previousOpenInlineAddresses = new LinkedHashSet<String>();
        if (openAddresses != null) {
            previousOpenInlineAddresses.addAll(openAddresses);
        }
        lastOpenedInlineAddress = null;
        editorBridge.onDocumentLoaded(entry.getId(), displayedSourceText);
        refreshEditButtonState();

        paperCard.clearChildren();
        if (liveEditorEnabled && liveEditorView != null) {
            loadLiveExample(entry);
            paperCard.add(liveEditorView).growX().minWidth(0f).top().left().pad(8f);
            liveEditorView.focusCaretBlock();
            editEmbedButton.setVisible(false);
        } else {
            editEmbedButton.setVisible(true);
            final Actor docActor = rendered.getActor();
            if (docActor != null) {
                paperCard.add(docActor).growX().minWidth(0f).top().left().pad(14f);
            }
        }
        renderedScrollPane.setScrollY(0f);

        updateWarningBanner(rendered);
        renderHeaderStatsLabel.setText(rendered.getStatusSummary());
        final String reconcileWarning = editorBridge.getController().getLastReconcileWarning();
        final String loadedMessage = "Loaded " + (wrapped + 1) + "/" + entries.size() + ": " + entry.getTitle();
        lastEventMessage = (reconcileWarning != null && !reconcileWarning.isEmpty())
                ? loadedMessage + " | " + reconcileWarning
                : loadedMessage;
        refreshStatusMessage();
        invalidateHierarchy();
        return true;
    }

    private void updateMetadataBar(WtiExampleEntry entry) {
        final WtiFeatureStatus status = entry.getStatus();
        statusBadgeLabel.setText(" " + status.getDisplayLabel().toUpperCase() + " ");
        if (status == WtiFeatureStatus.WORKS) {
            statusBadgeLabel.setStyle(theme.getBadgeWorks());
        } else if (status == WtiFeatureStatus.PARTIAL) {
            statusBadgeLabel.setStyle(theme.getBadgePartial());
        } else {
            statusBadgeLabel.setStyle(theme.getBadgeUnsupported());
        }
        featureAreaLabel.setText(entry.getFeatureArea());

        final StringBuilder refs = new StringBuilder();
        if (!entry.getQuestReferences().isEmpty()) {
            refs.append(entry.getQuestReferences());
        }
        if (!entry.getTestReference().isEmpty()) {
            if (refs.length() > 0) {
                refs.append(" \u2022 ");
            }
            refs.append(entry.getTestReference());
        }
        referencesLabel.setText(refs.toString());

        expectedLabel.setText(entry.getExpectedBehavior().isEmpty()
                ? ""
                : "Expected: " + entry.getExpectedBehavior());
        limitationSlot.clearChildren();
        if (entry.getDialectLimitation().isEmpty()) {
            limitationLabel.setText("");
        } else {
            limitationLabel.setText("Dialect note: " + entry.getDialectLimitation());
            limitationSlot.add(limitationLabel).growX().left().padTop(2f);
        }
    }

    private void updateWarningBanner(WtiRenderedDocument rendered) {
        final List<WtiDocUnsupported> unsupported = rendered.getUnsupportedNodes();
        final boolean hasUnsupported = unsupported != null && !unsupported.isEmpty();
        if (rendered.isSuccess() && !hasUnsupported) {
            warningBannerText = "";
            warningBannerLabel.setText("");
            warningSlot.clearChildren();
            return;
        }
        final StringBuilder message = new StringBuilder();
        if (!rendered.isSuccess()) {
            final WtiDocFailure failure = rendered.getFailure();
            message.append("Parse failed");
            if (failure != null && failure.getLine() > 0) {
                message.append(" at line ").append(failure.getLine());
                if (failure.getColumn() > 0) {
                    message.append(":").append(failure.getColumn());
                }
            }
            if (failure != null && !failure.getMessage().isEmpty()) {
                message.append(" - ").append(failure.getMessage());
            }
            message.append(". Raw text is shown below without silent edits.");
        }
        if (hasUnsupported) {
            if (message.length() > 0) {
                message.append("\n");
            }
            final Set<String> kinds = new LinkedHashSet<String>();
            for (int i = 0; i < unsupported.size(); i++) {
                kinds.add(unsupported.get(i).getKind());
            }
            message.append("Unsupported / marker-only nodes: ")
                    .append(unsupported.size())
                    .append(" (")
                    .append(joinStrings(kinds, ", "))
                    .append("). Shown inline as faint markers.");
        }
        warningBannerText = message.toString();
        warningBannerLabel.setText(warningBannerText);
        warningSlot.clearChildren();
        warningSlot.add(warningBanner).growX();
    }

    private void refreshStatusMessage() {
        final StringBuilder summary = new StringBuilder();
        summary.append(lastEventMessage);
        if (currentRender != null) {
            summary.append(" | ").append(currentRender.getStatusSummary());
        }
        summary.append(" | Inline open: ").append(openInlineEmbedCount);
        if (overlay != null && overlay.isOverlayOpen()) {
            summary.append(" | Overlay: ").append(overlay.getCurrentEmbedLabel());
        }
        statusMessage = summary.toString();
        footerStatusLabel.setText(statusMessage);
    }

    private String resolveCurrentRevision() {
        if (currentRender != null && currentRender.getDocument() != null) {
            return currentRender.getDocument().getRevision();
        }
        if (selectedEntry != null) {
            return selectedEntry.getId();
        }
        return "demo";
    }

    /// Selects the next example in catalog order, wrapping from last back to first.
    public void selectNext() {
        if (entries.isEmpty()) {
            return;
        }
        selectIndex(selectedIndex + 1);
    }

    /// Selects the previous example in catalog order, wrapping from first back to last.
    public void selectPrevious() {
        if (entries.isEmpty()) {
            return;
        }
        selectIndex(selectedIndex - 1);
    }

    /// Collapses all open inline embeds in the currently rendered document.
    public void collapseAll() {
        if (currentRender == null) {
            return;
        }
        currentRender.collapseAll();
        final List<String> openAddresses = currentRender.getOpenEmbedAddresses();
        openInlineEmbedCount = openAddresses == null ? 0 : openAddresses.size();
        lastEventMessage = "Collapsed all inline embeds";
        refreshStatusMessage();
    }

    @Override
    public Actor getRootActor() {
        return this;
    }

    @Override
    public boolean selectExample(String exampleId) {
        if (exampleId == null) {
            return false;
        }
        for (int i = 0; i < entries.size(); i++) {
            if (exampleId.equals(entries.get(i).getId())) {
                return selectIndex(i);
            }
        }
        return false;
    }

    @Override
    public WtiExampleEntry getSelectedExample() {
        return selectedEntry;
    }

    @Override
    public WtiRenderedDocument getCurrentRender() {
        return currentRender;
    }

    @Override
    public String getDisplayedSourceText() {
        return displayedSourceText;
    }

    @Override
    public String getStatusMessage() {
        return statusMessage;
    }

    @Override
    public boolean isOverlayOpen() {
        return overlay.isOverlayOpen();
    }

    @Override
    public void closeOverlay() {
        overlay.closeOverlay();
    }

    public SelectBox<WtiExampleEntry> getSelectBox() {
        return selectBox;
    }

    private void focusSelectBox() {
        final Stage stage = getStage();
        if (stage != null && !overlay.isOverlayOpen()) {
            stage.setKeyboardFocus(selectBox);
        }
    }

    boolean isSelectBoxOpen() {
        return selectBox.getScrollPane().hasParent();
    }

    boolean selectAdjacent(int delta) {
        if (entries.isEmpty() || selectedIndex < 0) {
            return false;
        }
        final int target = selectedIndex + delta;
        if (target < 0 || target >= entries.size()) {
            return false;
        }
        return selectIndex(target);
    }

    public Label getSourceLabel() {
        return sourceLabel;
    }

    public String getWarningBannerText() {
        return warningBannerText;
    }

    public String getDialectPinText() {
        return dialectPinLabel.getText().toString();
    }

    public String getLineEndingSummary() {
        return lineEndingSummary;
    }

    public ScrollPane getRenderedScrollPane() {
        return renderedScrollPane;
    }

    public ScrollPane getSourceScrollPane() {
        return sourceScrollPane;
    }

    /// Opens the most recently opened inline embed in the scoped M2 editor.
    public boolean editOpenEmbed() {
        final String target = resolveEditableOpenAddress();
        if (target == null) {
            lastEventMessage = "Open an inline embed first to edit it";
            refreshStatusMessage();
            return false;
        }
        return editorBridge.openEmbed(target);
    }

    /// Opens a specific embed address in the scoped M2 editor.
    public boolean editEmbed(String address) {
        return editorBridge.openEmbed(address);
    }

    /// Reloads the current example's saved bytes verbatim from the configured document store.
    public boolean reopenSavedDocument() {
        return editorBridge.reopenFromStore();
    }

    public boolean supportsLiveEditor() {
        return liveEditorView != null;
    }

    public WtiEditorWorkspaceHost getWorkspaceHost() {
        return workspaceHost;
    }

    public boolean isMultiPanelEnabled() {
        return multiPanelEnabled && multiPanelView != null;
    }

    public boolean isLiveEditorEnabled() {
        return (liveEditorEnabled && liveEditorView != null) || isMultiPanelEnabled();
    }

    public WtiStructuredDocumentView getLiveEditorView() {
        return workspaceHost != null && workspaceHost.getActiveView() != null
                ? workspaceHost.getActiveView()
                : liveEditorView;
    }

    public boolean isLiveEditorActor(Actor actor) {
        return (liveEditorEnabled || multiPanelEnabled)
                && workspaceHost != null
                && workspaceHost.isEditingActor(actor);
    }

    public void toggleMultiPanelMode() {
        if (multiPanelView == null) {
            return;
        }
        multiPanelEnabled = !multiPanelEnabled;
        if (multiPanelEnabled) {
            dirtySwitchBanner.hideBanner();
            if (editorBridge.getPanel().isPanelOpen()) {
                editorBridge.closeEditor();
            }
            editEmbedButton.setVisible(false);
            multiPanelModeButton.setText("Single Doc");
            liveEditorModeButton.setText("Reader View");
            paperCard.clearChildren();
            paperCard.add(multiPanelView).growX().minWidth(0f).top().left().pad(8f);
            lastEventMessage = "Multi-panel board (" + multiPanelView.getPanelCount() + " live panels sharing one host)";
            renderedScrollPane.setScrollY(0f);
            refreshStatusMessage();
            invalidateHierarchy();
        } else {
            multiPanelModeButton.setText("Multi-Panel");
            liveEditorEnabled = false;
            toggleLiveEditorMode();
        }
    }

    private void jumpToCitationSource(WtiCitationStatement statement, int sliceStart, int sliceEnd) {
        if (statement == null) {
            return;
        }
        if (statement.isLivePanel() && multiPanelView != null) {
            if (!multiPanelEnabled) {
                toggleMultiPanelMode();
            }
            if (multiPanelView.jumpToPanelStatement(statement.getPanelDocId(), sliceStart, sliceEnd)) {
                hideCitationSourceBanner();
                lastEventMessage = "Jumped to cited panel: " + statement.getSourceLabel();
                refreshStatusMessage();
                return;
            }
        }
        showCitationSourceBanner(statement, sliceStart, sliceEnd);
    }

    private void showCitationSourceBanner(WtiCitationStatement statement, int sliceStart, int sliceEnd) {
        if (statement == null) {
            return;
        }
        shownCitationStatement = statement;
        shownCitationStart = sliceStart;
        shownCitationEnd = sliceEnd;
        final String full = statement.getFullText();
        final int s = Math.max(0, Math.min(sliceStart, full.length()));
        final int e = Math.max(s, Math.min(sliceEnd, full.length()));
        final String highlighted = full.substring(0, s)
                + "\u27e6" + full.substring(s, e) + "\u27e7"
                + full.substring(e);
        final String ts = statement.getTimestampLabel().isEmpty() ? "" : (" \u00b7 " + statement.getTimestampLabel());
        citationSourceLabel.setText(
                "Cited source \u00b7 @" + statement.getAuthorHandle()
                        + " \u00b7 " + statement.getSourceLabel() + ts + "\n" + highlighted);
        citationOpenPanelButton.setVisible(statement.isLivePanel());
        citationSourceSlot.clearChildren();
        citationSourceSlot.add(citationSourceBanner).growX();
        lastEventMessage = "Viewing cited source: @" + statement.getAuthorHandle() + " (" + statement.getSourceLabel() + ")";
        refreshStatusMessage();
        invalidateHierarchy();
    }

    private void hideCitationSourceBanner() {
        shownCitationStatement = null;
        citationSourceSlot.clearChildren();
        invalidateHierarchy();
    }

    private void loadLiveExample(WtiExampleEntry entry) {
        byte[] savedBytes = null;
        String initialSource = entry.getSourceText();
        try {
            if (documentStoreRef.exists(entry.getId())) {
                savedBytes = documentStoreRef.load(entry.getId());
                if (savedBytes != null) {
                    initialSource = new String(savedBytes, StandardCharsets.UTF_8);
                }
            }
        } catch (IOException ignored) {
            // Fall back to catalog example bytes if saved entry cannot be read.
        }
        liveEditorView.loadDocument(entry.getId(), initialSource, savedBytes);
    }

    public void toggleLiveEditorMode() {
        if (liveEditorView == null || selectedEntry == null) {
            return;
        }
        if (multiPanelEnabled) {
            multiPanelEnabled = false;
            multiPanelModeButton.setText("Multi-Panel");
            liveEditorEnabled = false;
        }
        liveEditorEnabled = !liveEditorEnabled;
        liveEditorModeButton.setText(liveEditorEnabled ? "Reader View" : "Live Editor");
        if (liveEditorEnabled) {
            if (!selectedEntry.getId().equals(liveEditorView.getSession().getDocumentId())) {
                loadLiveExample(selectedEntry);
            }
            if (editorBridge.getPanel().isPanelOpen()) {
                editorBridge.closeEditor();
            }
            editEmbedButton.setVisible(false);
            paperCard.clearChildren();
            paperCard.add(liveEditorView).growX().minWidth(0f).top().left().pad(8f);
            liveEditorView.focusCaretBlock();
            lastEventMessage = "Live structured editor active (Ctrl+E for reader view)";
        } else {
            liveEditorView.getLinkPopup().setVisible(false);
            editEmbedButton.setVisible(true);
            final String liveText = liveEditorView.getSession().getSource();
            final WtiExampleEntry snapshotEntry = new WtiExampleEntry(
                    selectedEntry.getId(),
                    selectedEntry.getTitle(),
                    selectedEntry.getFeatureArea(),
                    selectedEntry.getQuestReferences(),
                    selectedEntry.getStatus(),
                    selectedEntry.getExpectedBehavior(),
                    selectedEntry.getDialectLimitation(),
                    selectedEntry.getTestReference(),
                    liveText);
            final WtiRenderedDocument rendered = renderer.render(snapshotEntry, hostListener);
            currentRender = rendered;
            displayedSourceText = liveText;
            lineEndingSummary = detectLineEndings(liveText);
            sourceHeaderStatsLabel.setText(
                    liveText.getBytes(StandardCharsets.UTF_8).length + " B \u2022 " + lineEndingSummary);
            sourceLabel.setText(liveText);
            paperCard.clearChildren();
            if (rendered.getActor() != null) {
                paperCard.add(rendered.getActor()).growX().minWidth(0f).top().left().pad(14f);
            }
            updateWarningBanner(rendered);
            renderHeaderStatsLabel.setText(rendered.getStatusSummary());
            lastEventMessage = "Reader view active (Ctrl+E for live editor)";
        }
        renderedScrollPane.setScrollY(0f);
        refreshStatusMessage();
        invalidateHierarchy();
    }

    public WtiScopedEditorBridge getEditorBridge() {
        return editorBridge;
    }

    public WtiScopedEditorPanel getEditorPanel() {
        return editorBridge.getPanel();
    }

    public TextButton getEditEmbedButton() {
        return editEmbedButton;
    }

    /// Registers a listener for the top-bar `A-`, `100%`, and `A+` zoom controls.
    public void setZoomListener(ZoomListener zoomListener) {
        this.zoomListener = zoomListener;
    }

    /// Updates the text displayed on the zoom reset button (for example `"150%"`).
    public void updateZoomLabel(String label) {
        if (label != null && !label.isEmpty()) {
            zoomResetButton.setText(label);
        }
    }

    TextButton getZoomOutButton() {
        return zoomOutButton;
    }

    TextButton getZoomResetButton() {
        return zoomResetButton;
    }

    TextButton getZoomInButton() {
        return zoomInButton;
    }

    private String resolveEditableOpenAddress() {
        if (lastOpenedInlineAddress != null
                && previousOpenInlineAddresses.contains(lastOpenedInlineAddress)
                && editorBridge.canEditAddress(lastOpenedInlineAddress)) {
            return lastOpenedInlineAddress;
        }
        if (currentRender != null) {
            final List<String> open = currentRender.getOpenEmbedAddresses();
            if (open != null) {
                for (int i = open.size() - 1; i >= 0; i--) {
                    final String addr = open.get(i);
                    if (editorBridge.canEditAddress(addr)) {
                        return addr;
                    }
                }
            }
        }
        return null;
    }

    private void refreshEditButtonState() {
        editEmbedButton.setDisabled(resolveEditableOpenAddress() == null);
    }

    private void applyUpdatedSource(String newSource, String statusDetail, Set<String> toRestore) {
        if (selectedEntry == null || newSource == null) {
            return;
        }
        final WtiExampleEntry updatedEntry = new WtiExampleEntry(
                selectedEntry.getId(),
                selectedEntry.getTitle(),
                selectedEntry.getFeatureArea(),
                selectedEntry.getQuestReferences(),
                selectedEntry.getStatus(),
                selectedEntry.getExpectedBehavior(),
                selectedEntry.getDialectLimitation(),
                selectedEntry.getTestReference(),
                newSource);
        displayedSourceText = newSource;
        lineEndingSummary = detectLineEndings(newSource);
        final int byteCount = newSource.getBytes(StandardCharsets.UTF_8).length;
        sourceHeaderStatsLabel.setText(byteCount + " B \u2022 " + lineEndingSummary);
        sourceLabel.setText(newSource);

        final WtiRenderedDocument rendered = renderer.render(updatedEntry, hostListener);
        if (rendered == null) {
            throw new IllegalStateException("renderer returned null for example id " + updatedEntry.getId());
        }
        currentRender = rendered;
        paperCard.clearChildren();
        final Actor docActor = rendered.getActor();
        if (docActor != null) {
            paperCard.add(docActor).growX().minWidth(0f).top().left().pad(14f);
        }
        updateWarningBanner(rendered);
        renderHeaderStatsLabel.setText(rendered.getStatusSummary());

        restoringOpenEmbeds = true;
        try {
            if (toRestore != null) {
                for (String addr : toRestore) {
                    rendered.toggleEmbed(addr);
                }
            }
        } finally {
            restoringOpenEmbeds = false;
        }
        final List<String> openNow = rendered.getOpenEmbedAddresses();
        previousOpenInlineAddresses = new LinkedHashSet<String>();
        if (openNow != null) {
            previousOpenInlineAddresses.addAll(openNow);
        }
        if (lastOpenedInlineAddress != null && !previousOpenInlineAddresses.contains(lastOpenedInlineAddress)) {
            lastOpenedInlineAddress = previousOpenInlineAddresses.isEmpty()
                    ? null
                    : new ArrayList<String>(previousOpenInlineAddresses)
                            .get(previousOpenInlineAddresses.size() - 1);
        }
        openInlineEmbedCount = previousOpenInlineAddresses.size();
        refreshEditButtonState();
        if (statusDetail != null && !statusDetail.isEmpty()) {
            lastEventMessage = statusDetail;
        }
        refreshStatusMessage();
        invalidateHierarchy();
    }

    public WtiDemoSeparateEmbedOverlay getOverlay() {
        return overlay;
    }

    /// Detects the exact line-ending convention present in a source string without altering it.
    static String detectLineEndings(String text) {
        if (text == null || text.isEmpty()) {
            return "None";
        }
        boolean hasCrlf = false;
        boolean hasLf = false;
        boolean hasCr = false;
        final int length = text.length();
        for (int i = 0; i < length; i++) {
            final char c = text.charAt(i);
            if (c == '\r') {
                if (i + 1 < length && text.charAt(i + 1) == '\n') {
                    hasCrlf = true;
                    i++;
                } else {
                    hasCr = true;
                }
            } else if (c == '\n') {
                hasLf = true;
            }
        }
        final int kinds = (hasCrlf ? 1 : 0) + (hasLf ? 1 : 0) + (hasCr ? 1 : 0);
        if (kinds == 0) {
            return "None";
        }
        if (kinds > 1) {
            final Set<String> found = new LinkedHashSet<String>();
            if (hasCrlf) {
                found.add("CRLF");
            }
            if (hasLf) {
                found.add("LF");
            }
            if (hasCr) {
                found.add("CR");
            }
            return "Mixed (" + joinStrings(found, "/") + ")";
        }
        if (hasCrlf) {
            return "CRLF";
        }
        if (hasLf) {
            return "LF";
        }
        return "CR";
    }

    /// Builds a warning-banner label style reusing font/color without duplicating the panel background.
    private static Label.LabelStyle labelStyleWithoutBackground(Label.LabelStyle base) {
        return new Label.LabelStyle(base.font, base.fontColor);
    }

    private static String joinStrings(Set<String> values, String separator) {
        final StringBuilder builder = new StringBuilder();
        for (String value : values) {
            if (builder.length() > 0) {
                builder.append(separator);
            }
            builder.append(value);
        }
        return builder.toString();
    }
}
