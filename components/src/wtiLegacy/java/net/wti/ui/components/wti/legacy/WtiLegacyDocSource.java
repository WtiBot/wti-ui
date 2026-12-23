package net.wti.ui.components.wti.legacy;

import de.mocra.cy.shared.ast.FormatChars;
import de.mocra.cy.shared.ast.ParseException;
import de.mocra.cy.shared.ast.SimpleNode;
import de.mocra.cy.shared.ast.Token;
import de.mocra.cy.shared.ast.TokenMgrError;
import de.mocra.cy.shared.ast.WtiAst;
import de.mocra.cy.shared.ast.WtiBulletAst;
import de.mocra.cy.shared.ast.WtiCodeAst;
import de.mocra.cy.shared.ast.WtiCommandAst;
import de.mocra.cy.shared.ast.WtiContentAst;
import de.mocra.cy.shared.ast.WtiFormatAst;
import de.mocra.cy.shared.ast.WtiLinkAst;
import de.mocra.cy.shared.ast.WtiNestedAst;
import de.mocra.cy.shared.ast.WtiQuotedAst;
import de.mocra.cy.shared.ast.WtiReferenceAst;
import de.mocra.cy.shared.ast.WtiRowAst;
import de.mocra.cy.shared.ast.WtiSectionAst;
import de.mocra.cy.shared.ast.WtiTextAst;
import net.wti.ui.components.wti.doc.WtiDoc;
import net.wti.ui.components.wti.doc.WtiDocCode;
import net.wti.ui.components.wti.doc.WtiDocEmbed;
import net.wti.ui.components.wti.doc.WtiDocFailure;
import net.wti.ui.components.wti.doc.WtiDocFormat;
import net.wti.ui.components.wti.doc.WtiDocInline;
import net.wti.ui.components.wti.doc.WtiDocLink;
import net.wti.ui.components.wti.doc.WtiDocResult;
import net.wti.ui.components.wti.doc.WtiDocRow;
import net.wti.ui.components.wti.doc.WtiDocPiece;
import net.wti.ui.components.wti.doc.WtiDocSection;
import net.wti.ui.components.wti.doc.WtiDocSource;
import net.wti.ui.components.wti.doc.WtiDocUnsupported;

import java.io.StringReader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/// Fills the viewer's document contract from today's wti-lang parser (`Wti.jjt`, WtiBot/wti
/// `shared`), so the viewer can ship before the new parser (WTI-UI-01.1 step 3a).
///
/// A clean visitor written for the contract, not a wrapper over the legacy UI builder. It
/// reads the AST and nothing else: no rendering classes, no string output.
///
/// Addresses are the path of child positions in the AST, dotted; an embed's body lives under
/// `<embed address>.body`, so closing an embed can close everything opened inside it.
///
/// Known differences from what an author may expect, all from today's parser and kept as is
/// (the new parser fixes them on purpose, WTI-PARSER-01): a space before the arrow makes a
/// large embed small; an escaped `]` or `)` ends a label early; a `*` at the start of a line
/// is dropped. A document the parser rejects becomes one {@link WtiDocFailure}.
public final class WtiLegacyDocSource implements WtiDocSource {

    @Override
    public WtiDocResult parse(String revision, String text) {
        final WtiContentAst ast;
        try {
            ast = new WtiAst(new StringReader(text == null ? "" : text)).ContentAst();
        } catch (ParseException e) {
            final Token at = e.currentToken == null ? null : (e.currentToken.next == null ? e.currentToken : e.currentToken.next);
            return WtiDocResult.failed(new WtiDocFailure("The text doesn't follow wti-lang syntax here.",
                at == null ? 0 : at.beginLine, at == null ? 0 : at.beginColumn));
        } catch (TokenMgrError e) {
            return WtiDocResult.failed(new WtiDocFailure("The text has a character wti-lang can't read here.", 0, 0));
        } catch (RuntimeException e) {
            return WtiDocResult.failed(new WtiDocFailure("The parser stopped: " + e.getClass().getSimpleName(), 0, 0));
        }
        return WtiDocResult.of(new WtiDoc(revision, sections(ast, "0")));
    }

    /// Collects the sections under a content or block node. Rows that sit outside any
    /// section are gathered into a section of their own, so nothing is lost.
    private List<WtiDocSection> sections(SimpleNode container, String address) {
        final List<WtiDocSection> out = new ArrayList<>();
        if (container == null) {
            return out;
        }
        final List<WtiDocRow> loose = new ArrayList<>();
        for (int i = 0; i < container.jjtGetNumChildren(); i++) {
            final SimpleNode child = (SimpleNode) container.jjtGetChild(i);
            final String childAddress = address + "." + i;
            if (child instanceof WtiSectionAst) {
                out.add(section(child, childAddress));
            } else {
                loose.add(rowFor(child, childAddress));
            }
        }
        if (!loose.isEmpty()) {
            out.add(new WtiDocSection(address + ".loose", loose));
        }
        return out;
    }

    private WtiDocSection section(SimpleNode section, String address) {
        final List<WtiDocRow> rows = new ArrayList<>();
        for (int i = 0; i < section.jjtGetNumChildren(); i++) {
            rows.add(rowFor((SimpleNode) section.jjtGetChild(i), address + "." + i));
        }
        return new WtiDocSection(address, rows);
    }

    /// A row from a row node; any other node in a row's place (most often an embed at the
    /// start of a section, which the legacy builder dropped) becomes a row holding just it.
    private WtiDocRow rowFor(SimpleNode node, String address) {
        if (node instanceof WtiRowAst) {
            return row(node, address);
        }
        return new WtiDocRow(address, Collections.singletonList(inline(node, address + ".0")), 0);
    }

    private WtiDocRow row(SimpleNode row, String address) {
        final List<WtiDocInline> items = new ArrayList<>();
        int bullet = 0;
        for (int i = 0; i < row.jjtGetNumChildren(); i++) {
            final SimpleNode child = (SimpleNode) row.jjtGetChild(i);
            if (child instanceof WtiBulletAst) {
                final String level = ((WtiBulletAst) child).getLevel();
                bullet = Math.max(1, level == null ? 1 : level.trim().length());
                continue;
            }
            items.add(inline(child, address + "." + i));
        }
        return new WtiDocRow(address, items, bullet);
    }

    private WtiDocInline inline(SimpleNode node, String address) {
        if (node instanceof WtiTextAst) {
            return new WtiDocPiece(address, ((WtiTextAst) node).getText(), format(node.getFormat()));
        }
        if (node instanceof WtiCodeAst) {
            return new WtiDocCode(address, ((WtiCodeAst) node).getCode());
        }
        if (node instanceof WtiLinkAst) {
            final WtiLinkAst link = (WtiLinkAst) node;
            return new WtiDocLink(address, link.getIdentifier(), link.getTitle(), link.isExternal());
        }
        if (node instanceof WtiNestedAst) {
            final WtiNestedAst embed = (WtiNestedAst) node;
            return new WtiDocEmbed(address, embed.getIdentifier(), embed.isInline(), embed.isSmall(),
                sections(embed.getBody(), address + ".body"));
        }
        if (node instanceof WtiFormatAst) {
            // Format marks carry the whitespace around them; keep it so words don't run together.
            final String marks = ((WtiFormatAst) node).render(null);
            return new WtiDocPiece(address, whitespaceOf(marks), WtiDocFormat.PLAIN);
        }
        if (node instanceof WtiCommandAst) {
            return new WtiDocUnsupported(address, "command", ((WtiCommandAst) node).toSource());
        }
        if (node instanceof WtiQuotedAst) {
            return new WtiDocUnsupported(address, "quote", ((WtiQuotedAst) node).getText());
        }
        if (node instanceof WtiReferenceAst) {
            return new WtiDocUnsupported(address, "reference", "@" + ((WtiReferenceAst) node).getIdentifier());
        }
        return new WtiDocUnsupported(address, node.getClass().getSimpleName().replace("Wti", "").replace("Ast", "").toLowerCase(), "");
    }

    /// Keeps only the whitespace of a format node's text (the marks themselves are drawn as
    /// formatting, not as characters).
    private static String whitespaceOf(String marks) {
        if (marks == null) {
            return "";
        }
        for (int i = 0; i < marks.length(); i++) {
            if (Character.isWhitespace(marks.charAt(i))) {
                return " ";
            }
        }
        return "";
    }

    private static int format(int[] fmt) {
        if (fmt == null) {
            return WtiDocFormat.PLAIN;
        }
        int out = WtiDocFormat.PLAIN;
        out |= on(fmt, FormatChars.BOLD) ? WtiDocFormat.BOLD : 0;
        out |= on(fmt, FormatChars.ITALIC) ? WtiDocFormat.ITALIC : 0;
        out |= on(fmt, FormatChars.UNDERLINE) ? WtiDocFormat.UNDERLINE : 0;
        out |= on(fmt, FormatChars.BIGGER) ? WtiDocFormat.BIGGER : 0;
        out |= on(fmt, FormatChars.SMALLER) ? WtiDocFormat.SMALLER : 0;
        return out;
    }

    private static boolean on(int[] fmt, FormatChars f) {
        return fmt.length > f.ordinal() && fmt[f.ordinal()] > 0;
    }
}
