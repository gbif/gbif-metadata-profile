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

import java.io.ByteArrayInputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import javax.xml.XMLConstants;
import javax.xml.parsers.SAXParserFactory;
import javax.xml.transform.stream.StreamSource;
import javax.xml.validation.Schema;
import javax.xml.validation.SchemaFactory;
import javax.xml.validation.Validator;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.xml.sax.SAXParseException;
import org.xml.sax.helpers.DefaultHandler;

import static org.junit.jupiter.api.Assertions.assertThrows;

/** Checks that XML read from untrusted documents cannot resolve external entities (XXE). */
public class XmlSecurityTest {

  @TempDir Path tmp;

  private String xxeEml() throws Exception {
    Path secret = Files.write(tmp.resolve("secret.txt"), "SECRET".getBytes(StandardCharsets.UTF_8));
    return "<?xml version=\"1.0\"?>\n"
        + "<!DOCTYPE eml [<!ENTITY xxe SYSTEM \""
        + secret.toUri()
        + "\">]>\n"
        + "<eml><dataset><title>&xxe;</title></dataset></eml>";
  }

  @Test
  public void testDetectParserTypeRejectsDoctype() throws Exception {
    byte[] xml = xxeEml().getBytes(StandardCharsets.UTF_8);
    assertThrows(
        IllegalArgumentException.class,
        () -> MetadataUtils.detectParserType(new ByteArrayInputStream(xml)));
  }

  @Test
  public void testSecureSourceRejectsDoctypeInValidation() throws Exception {
    Schema schema =
        SchemaFactory.newInstance(XMLConstants.W3C_XML_SCHEMA_NS_URI)
            .newSchema(
                new StreamSource(
                    new StringReader(
                        "<xs:schema xmlns:xs=\"http://www.w3.org/2001/XMLSchema\">"
                            + "<xs:element name=\"r\" type=\"xs:string\"/></xs:schema>")));
    Validator validator = schema.newValidator();
    XmlSecurity.harden(validator);

    // a plain document still validates
    validator.validate(XmlSecurity.secureSource(new StreamSource(new StringReader("<r>ok</r>"))));

    // the JDK validator alone accepts an internal DOCTYPE; the secure source must reject it
    String withDoctype = "<!DOCTYPE r [<!ENTITY e \"x\">]><r>&e;</r>";
    assertThrows(
        SAXParseException.class,
        () ->
            validator.validate(
                XmlSecurity.secureSource(new StreamSource(new StringReader(withDoctype)))));
  }

  @Test
  public void testHardenedSaxParserFactoryRejectsDoctype() throws Exception {
    byte[] xml = xxeEml().getBytes(StandardCharsets.UTF_8);
    SAXParserFactory factory = SAXParserFactory.newInstance();
    factory.setNamespaceAware(true);
    XmlSecurity.harden(factory);
    assertThrows(
        SAXParseException.class,
        () -> factory.newSAXParser().parse(new ByteArrayInputStream(xml), new DefaultHandler()));
  }
}
