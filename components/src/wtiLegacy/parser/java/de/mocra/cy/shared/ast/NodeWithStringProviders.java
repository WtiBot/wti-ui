package de.mocra.cy.shared.ast;

import xapi.collect.X_Collect;
import xapi.collect.api.IntTo;
import xapi.util.api.ProvidesValue;
import xapi.util.impl.ImmutableProvider;

/**
 * Created by james on 05/10/15.
 */
public class NodeWithStringProviders extends RenderableNode implements ProvidesValue<String> {

  private final IntTo<ProvidesValue<String>> items;

  public NodeWithStringProviders(int id) {
    super(id);
    items = X_Collect.newList(ProvidesValue.class);
  }

  public NodeWithStringProviders(WtiAst p, int id) {
    super(p, id);
    items = X_Collect.newList(ProvidesValue.class);
  }

  public void addText(String text) {
    if (text != null) {
      items.add(new ImmutableProvider<>(text));
    }
  }

  public void addProvider(ProvidesValue<String> text) {
    if (text != null) {
      items.add(text);
    }
  }

  public void addWhitespace(String text) {
    // currently ignored, but we may want to make it significant later
  }

  public void addNode(ProvidesValue<String> text) {
    if (text != null) {
      items.add(text);
    }
  }

  @Override
  public String get() {
    if (items.isEmpty()) {
      return "";
    }
    StringBuilder asString = new StringBuilder();
    for (ProvidesValue<String> item : items.forEach()) {
      asString.append(item.get());
    }
    return asString.substring(0, asString.length());
  }

  @Override
  public String toString() {
    return super.toString()+" "+get();
  }
}
