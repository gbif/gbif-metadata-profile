/*
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.gbif.metadata.common.util;

import javax.xml.XMLConstants;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.parsers.SAXParserFactory;
import javax.xml.transform.sax.SAXSource;
import javax.xml.transform.stream.StreamSource;
import javax.xml.validation.SchemaFactory;
import javax.xml.validation.Validator;

import org.xml.sax.SAXException;
import org.xml.sax.SAXNotRecognizedException;
import org.xml.sax.SAXNotSupportedException;
import org.xml.sax.XMLReader;

/**
 * Helpers that harden XML parsers against XXE (XML External Entity) and related attacks before they
 * are used on untrusted input such as uploaded metadata documents.
 *
 * <p>Metadata documents never legitimately carry a DOCTYPE declaration, so the parsers here simply
 * reject any document that contains one, and additionally refuse to resolve external entities.
 */
public final class XmlSecurity {

  // Xerces feature that makes the parser throw as soon as it sees a DOCTYPE declaration.
  private static final String DISALLOW_DOCTYPE =
      "http://apache.org/xml/features/disallow-doctype-decl";
  private static final String EXTERNAL_GENERAL_ENTITIES =
      "http://xml.org/sax/features/external-general-entities";
  private static final String EXTERNAL_PARAMETER_ENTITIES =
      "http://xml.org/sax/features/external-parameter-entities";

  // Protocols the (trusted) GBIF schemas may use to import or include other schema documents.
  private static final String SCHEMA_PROTOCOLS = "http,https";

  private XmlSecurity() {}

  /**
   * Hardens a {@link SAXParserFactory} (for a Digester use {@code digester.getFactory()}, before
   * the first parse): no DOCTYPE, no external general or parameter entities.
   */
  public static void harden(SAXParserFactory factory)
      throws SAXNotRecognizedException, SAXNotSupportedException, ParserConfigurationException {
    factory.setFeature(DISALLOW_DOCTYPE, true);
    factory.setFeature(EXTERNAL_GENERAL_ENTITIES, false);
    factory.setFeature(EXTERNAL_PARAMETER_ENTITIES, false);
    factory.setXIncludeAware(false);
  }

  /** Hardens a SAX {@link XMLReader}: no DOCTYPE, no external general or parameter entities. */
  public static void harden(XMLReader reader)
      throws SAXNotRecognizedException, SAXNotSupportedException {
    reader.setFeature(DISALLOW_DOCTYPE, true);
    reader.setFeature(EXTERNAL_GENERAL_ENTITIES, false);
    reader.setFeature(EXTERNAL_PARAMETER_ENTITIES, false);
  }

  /**
   * Configures a {@link SchemaFactory} used to load trusted schemas: secure processing limits are
   * applied, while the schemas may still import or include other schema documents over http(s).
   *
   * <p>This does not protect the documents being validated: use {@link #harden(Validator)} on each
   * validator created from the resulting schema.
   */
  public static void harden(SchemaFactory factory) throws SAXException {
    // in the JDK, secure processing also blocks all external access, so re-allow http(s) imports
    factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
    setPropertyQuietly(factory, XMLConstants.ACCESS_EXTERNAL_SCHEMA, SCHEMA_PROTOCOLS);
  }

  /**
   * Wraps an untrusted document in a {@link SAXSource} read by a hardened, namespace aware parser,
   * so a {@link Validator} given this source rejects any DOCTYPE whatever XML implementation is
   * in use. Prefer this to passing the {@link StreamSource} itself to the validator.
   */
  public static SAXSource secureSource(StreamSource source)
      throws SAXException, ParserConfigurationException {
    SAXParserFactory factory = SAXParserFactory.newInstance();
    factory.setNamespaceAware(true);
    harden(factory);
    XMLReader reader = factory.newSAXParser().getXMLReader();
    return new SAXSource(reader, SAXSource.sourceToInputSource(source));
  }

  /**
   * Hardens a {@link Validator} so that validating an untrusted document cannot resolve external
   * entities, DTDs or schemas.
   *
   * <p>The properties used are those of the JDK's built-in implementation (JAXP 1.5); others, such
   * as Apache Xerces, may ignore them. Validate a {@link #secureSource(StreamSource)} as well.
   */
  public static void harden(Validator validator) {
    setPropertyQuietly(validator, XMLConstants.ACCESS_EXTERNAL_DTD, "");
    setPropertyQuietly(validator, XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
  }

  private static void setPropertyQuietly(SchemaFactory factory, String name, String value) {
    try {
      factory.setProperty(name, value);
    } catch (SAXNotRecognizedException | SAXNotSupportedException ignored) {
      // Property not supported by this implementation.
    }
  }

  private static void setPropertyQuietly(Validator validator, String name, String value) {
    try {
      validator.setProperty(name, value);
    } catch (SAXNotRecognizedException | SAXNotSupportedException ignored) {
      // Property not supported by this implementation.
    }
  }
}
