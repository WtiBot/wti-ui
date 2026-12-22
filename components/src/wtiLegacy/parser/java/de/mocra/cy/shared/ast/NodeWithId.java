package de.mocra.cy.shared.ast;

/**
 * Created by james on 05/10/15.
 */
public class NodeWithId extends ContainerNode implements HasIdentifier<NodeWithId> {

  private String identifier;

  public NodeWithId(WtiAst p, int i) {
    super(p, i);
  }

  public NodeWithId(int i) {
    super(i);
  }

  @Override
  public String getIdentifier() {
    return identifier;
  }

  public NodeWithId setIdentifier(String identifier) {
    this.identifier = identifier;
    addText(identifier);
    return this;
  }

}
