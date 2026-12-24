package de.mocra.cy.shared.ast;

import xapi.collect.simple.SimpleStack;
import xapi.util.api.Pair;
import xapi.util.impl.PairBuilder;

import java.util.function.BiFunction;
import java.util.function.Predicate;

/**
 * @author James X. Nelson (james@wetheinter.net)
 *         Created on 09/11/15.
 */
@SuppressWarnings("unchecked")
public class ComposableAstVisitor <C> implements WtiAstVisitor {

  private SimpleStack<Pair<Predicate<? extends SimpleNode>, BiFunction<? extends SimpleNode, VisitorContext, VisitorContext>>> processors;
  private BiFunction<SimpleNode, VisitorContext, VisitorContext>
      content, section, line, textBlock, block, link, reference, invocation, command, code, nested,
//      embed,
      format, fold, unparsed, quoted, bullet;

  public ComposableAstVisitor() {
    content = section = line = textBlock = block
        = link = reference = invocation = command
        = code = nested = bullet =
//        embed =
        format = fold = unparsed = this::defaultVisit;
    quoted = (n, c)->unparsed.apply(n, c);
    processors = new SimpleStack<>();
  }

  public <N extends SimpleNode> ComposableAstVisitor <C> with(Predicate<N> test, BiFunction<N, VisitorContext<C>, VisitorContext<C>> processor) {
    processors.add(PairBuilder.pairOf(test, (BiFunction)processor)); // we are erasing types that are within the correct bounds.
    return this;
  }

  public <T> VisitorContext <T> defaultVisit(
      SimpleNode node,
      VisitorContext <T> data
  ) {
    node.childrenAccept(this, data);
    return data;
  }

  @Override
  public <T> VisitorContext<T> visit(SimpleNode node, VisitorContext<T> data) {
    return node.jjtAccept(this, data);
  }

  protected BiFunction<SimpleNode, VisitorContext, VisitorContext> wrap(BiFunction<? extends SimpleNode, VisitorContext<C>, VisitorContext<C>> processor) {
    // We use a method here to be able to coerce the more specific node type to ? extends SimpleNode, which is then a coerceable method handle.
    return ((BiFunction<SimpleNode, VisitorContext, VisitorContext>)(BiFunction)processor)::apply;
  }

  @Override
  public <T> VisitorContext<T> visitWtiContentAst(WtiContentAst node, VisitorContext<T> data) {
    return content.apply(node, data);
  }

  public ComposableAstVisitor<C> withContent(BiFunction<WtiContentAst, VisitorContext<C>, VisitorContext<C>> processor) {
    content = wrap(processor);
    return this;
  }

  @Override
  public <T> VisitorContext<T> visitWtiSectionAst(WtiSectionAst node, VisitorContext<T> data) {
    return section.apply(node, data);
  }

  public ComposableAstVisitor <C> withSection(BiFunction<WtiSectionAst, VisitorContext<C>, VisitorContext<C>> processor) {
    section = wrap(processor);
    return this;
  }

  @Override
  public <T> VisitorContext<T> visitWtiRowAst(WtiRowAst node, VisitorContext<T> data) {
    return line.apply(node, data);
  }

  public ComposableAstVisitor <C> withLine(BiFunction<WtiRowAst, VisitorContext<C>, VisitorContext<C>> processor) {
    line = wrap(processor);
    return this;
  }

  public ComposableAstVisitor <C> withFold(BiFunction<WtiFoldAst, VisitorContext<C>, VisitorContext<C>> processor) {
    fold = wrap(processor);
    return this;
  }

  @Override
  public <T> VisitorContext<T> visitWtiFoldAst(WtiFoldAst node, VisitorContext<T> data) {
    return fold.apply(node, data);
  }

  public ComposableAstVisitor <C> withFormat(BiFunction<WtiFormatAst, VisitorContext<C>, VisitorContext<C>> processor) {
    format = wrap(processor);
    return this;
  }

  @Override
  public <T> VisitorContext<T> visitWtiFormatAst(WtiFormatAst node, VisitorContext<T> data) {
    return format.apply(node, data);
  }

  public ComposableAstVisitor<C> withNestedAst(BiFunction<WtiNestedAst, VisitorContext<C>, VisitorContext<C>> processor) {
    nested = wrap(processor);
    return this;
  }

  @Override
  public <T> VisitorContext<T> visitWtiNestedAst(WtiNestedAst node, VisitorContext<T> data) {
    return nested.apply(node, data);
  }

  @Override
  public <T> VisitorContext<T> visitWtiTextAst(WtiTextAst node, VisitorContext<T> data) {
    return textBlock.apply(node, data);
  }

  public ComposableAstVisitor <C> withTextBlock(BiFunction<WtiTextAst, VisitorContext<C>, VisitorContext<C>> processor) {
    textBlock = wrap(processor);
    return this;
  }

  @Override
  public <T> VisitorContext<T> visitWtiQuotedAst(WtiQuotedAst node, VisitorContext<T> data) {
    return quoted.apply(node, data);
  }

  public ComposableAstVisitor <C> withQuotedAst(BiFunction<WtiQuotedAst, VisitorContext<C>, VisitorContext<C>> processor) {
    quoted = wrap(processor);
    return this;
  }

  public <T extends SimpleNode /*& HasUnparsedContent ...gwt 2.8.2 regression.  Search IntersectionType */> ComposableAstVisitor <C> withUnparsedAst(BiFunction<T, VisitorContext<C>, VisitorContext<C>> processor) {
    unparsed = wrap(processor);
    return this;
  }

  @Override
  public <T> VisitorContext<T> visitWtiBlockAst(WtiBlockAst node, VisitorContext<T> data) {
    return block.apply(node, data);
  }

  public ComposableAstVisitor <C> withWtiBlockAst(BiFunction<WtiBlockAst, VisitorContext<C>, VisitorContext<C>> processor) {
    block = wrap(processor);
    return this;
  }

  @Override
  public <T> VisitorContext<T> visitWtiLinkAst(WtiLinkAst node, VisitorContext<T> data) {
    return link.apply(node, data);
  }

  public ComposableAstVisitor <C> withLink(BiFunction<WtiLinkAst, VisitorContext<C>, VisitorContext<C>> processor) {
    link = wrap(processor);
    return this;
  }

  @Override
  public <T> VisitorContext<T> visitWtiReferenceAst(WtiReferenceAst node, VisitorContext<T> data) {
    return reference.apply(node, data);
  }

  public ComposableAstVisitor <C> withReference(BiFunction<WtiReferenceAst, VisitorContext<C>, VisitorContext<C>> processor) {
    reference = wrap(processor);
    return this;
  }

  @Override
  public <T> VisitorContext<T> visitWtiCommandAst(WtiCommandAst node, VisitorContext<T> data) {
    return command.apply(node, data);
  }

  public ComposableAstVisitor <C> withCommand(BiFunction<WtiCommandAst, VisitorContext<C>, VisitorContext<C>> processor) {
    command = wrap(processor);
    return this;
  }

  @Override
  public <T> VisitorContext<T> visitWtiCodeAst(WtiCodeAst node, VisitorContext<T> data) {
    return code.apply(node, data);
  }

  public ComposableAstVisitor <C> withCode(BiFunction<WtiCodeAst, VisitorContext<C>, VisitorContext<C>> processor) {
    code = wrap(processor);
    return this;
  }

  @Override
  public <T> VisitorContext<T> visitWtiBulletAst(WtiBulletAst node, VisitorContext<T> data) {
    return bullet.apply(node, data);
  }

  public ComposableAstVisitor <C> withBullet(BiFunction<WtiBulletAst, VisitorContext<C>, VisitorContext<C>> processor) {
    bullet = wrap(processor);
    return this;
  }

//  @Override
//  public <T> VisitorContext<T> visitWtiEmbedAst(WtiEmbedAst node, VisitorContext<T> data) {
//    return embed.apply(node, data);
//  }
//
//  public ComposableAstVisitor <C> withEmbed(BiFunction<WtiEmbedAst, VisitorContext<C>, VisitorContext<C>> processor) {
//    embed = wrap(processor);
//    return this;
//  }

}
