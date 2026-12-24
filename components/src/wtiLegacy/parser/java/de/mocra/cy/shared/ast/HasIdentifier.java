package de.mocra.cy.shared.ast;

import xapi.fu.In1Out1;
import xapi.fu.ReturnSelf;

/**
 * Created by james on 05/10/15.
 */
public interface HasIdentifier <Self extends HasIdentifier<Self>> extends ReturnSelf<Self> {

  String getIdentifier();


  default String getIdentifier(In1Out1<Self, String> mapIfNull) {
    String identifier = getIdentifier();
    if (identifier == null) {
      identifier = mapIfNull.io(self());
    }
    return identifier;
  }

  Self setIdentifier(String identifier);

}
