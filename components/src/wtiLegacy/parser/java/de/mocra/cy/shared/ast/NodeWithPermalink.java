package de.mocra.cy.shared.ast;

import xapi.fu.Mutable;

import java.io.StringReader;

/**
 * @author James X. Nelson (james@wetheinter.net)
 *         Created on 1/8/16.
 */
public abstract class NodeWithPermalink extends ContainerNode {

  private WtiLinkAst permalink;
  private WtiRowAst title;

  public NodeWithPermalink(int i) {
    super(i);
  }

  public NodeWithPermalink(WtiAst p, int i) {
    super(p, i);
  }


  public void setPermalink(WtiLinkAst permalink) {
    this.permalink = permalink;
  }

  public void setTitle(String title) {
    WtiAst ast = new WtiAst(new StringReader(title));
    final WtiRowAst node;
    try {
      if (parser == null) {
        node = ast.RowAst(new Mutable<>(new FormatState()));
      } else {
        node = ast.RowAst(parser.newFormat());
      }
    } catch (ParseException e) {
      throw new RuntimeException(e);
    }
    setTitle(node);
  }

  public void setTitle(WtiRowAst title) {
    this.title = title;
  }

  public WtiRowAst getTitle() {
    return title;
  }

  public WtiLinkAst getPermalink() {
    return permalink;
  }

}
