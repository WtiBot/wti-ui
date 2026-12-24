package de.mocra.cy.shared.render;

import xapi.fu.In1Out1;

/**
 * @author James X. Nelson (james@wetheinter.net)
 *         Created on 27/11/15.
 */
public interface NodeRendererMapping <In, Out> extends In1Out1<Class<? extends In>, NodeRenderer<In, Out>> {
}
