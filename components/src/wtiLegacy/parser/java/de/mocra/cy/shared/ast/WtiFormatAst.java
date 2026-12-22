package de.mocra.cy.shared.ast;

import de.mocra.cy.shared.render.AstRenderer;
import xapi.fu.itr.Chain;
import xapi.fu.itr.ChainBuilder;

/**
 * Created by James X. Nelson (james @wetheinter.net) on 12/18/16.
 */
public class WtiFormatAst extends RenderableNode {

    String whitespace;

    public WtiFormatAst(int i) {
        super(i);
    }

    public WtiFormatAst(WtiAst p, int i) {
        super(p, i);
    }

    /** Accept the visitor. **/
    public <T> de.mocra.cy.shared.ast.VisitorContext <T> jjtAccept(WtiAstVisitor visitor, de.mocra.cy.shared.ast.VisitorContext <T> data) {
        return
            visitor.visitWtiFormatAst(this, data);
    }

    @Override
    public String render(AstRenderer renderer) {
        return whitespace == null ? "" : whitespace;
    }

    public void spyToken(String t) {
        whitespace = "";

        int i = 0;
        while (
            i < t.length()
            && Character.isWhitespace(t.charAt(i))
        ) {
            i++;
        }
        if (i > 0) {
            whitespace = t.substring(0, i);
        }
        i = t.length();
        while ( i > 0 && Character.isWhitespace(t.charAt(i-1))) {
            i--;
        }
        if (i != t.length()) {
            whitespace += t.substring(i, t.length());
        }
    }
    public void terminateFormat() {
        ChainBuilder<Character> terminal = Chain.startChain();
        terminal.add('\0');
        FormatState end = formatEnd;
        while (end.format.isFormatting()) {
            terminal.insert(end.getPrev());
            end = end.parent;
        }
        end = formatEnd;
        for (Character c : terminal) {
            end = end.maybeDescend(c);
        }
        formatEnd = end;
    }
}
