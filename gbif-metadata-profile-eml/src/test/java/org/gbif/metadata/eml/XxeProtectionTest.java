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
package org.gbif.metadata.eml;

import org.gbif.metadata.eml.ipt.EmlFactory;
import org.gbif.metadata.eml.ipt.ValidatorFactory;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;

import javax.xml.transform.stream.StreamSource;
import javax.xml.validation.Validator;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.xml.sax.SAXException;

import com.sun.net.httpserver.HttpServer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Checks that EML documents cannot resolve external entities (XXE) in the IPT factory and the
 * validators. See also {@code DatasetEmlParserXxeTest}.
 */
public class XxeProtectionTest {

  @TempDir Path tmp;

  // records whether any parser reached out for an external entity
  private HttpServer server;
  private final AtomicInteger requests = new AtomicInteger();

  @BeforeEach
  public void startServer() throws IOException {
    server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    server.createContext(
        "/",
        exchange -> {
          requests.incrementAndGet();
          byte[] body = "SECRET".getBytes(StandardCharsets.UTF_8);
          exchange.sendResponseHeaders(200, body.length);
          exchange.getResponseBody().write(body);
          exchange.close();
        });
    server.start();
  }

  @AfterEach
  public void stopServer() {
    server.stop(0);
  }

  private String entityUrl() {
    return "http://127.0.0.1:" + server.getAddress().getPort() + "/xxe";
  }

  private byte[] xxeEml(String entityUri) {
    return ("<?xml version=\"1.0\"?>\n"
            + "<!DOCTYPE eml:eml [<!ENTITY xxe SYSTEM \""
            + entityUri
            + "\">]>\n"
            + "<eml:eml xmlns:eml=\"eml://ecoinformatics.org/eml-2.1.1\" packageId=\"p\" system=\"s\">"
            + "<dataset><title>&xxe;</title></dataset></eml:eml>")
        .getBytes(StandardCharsets.UTF_8);
  }

  // a parameter entity is resolved while reading the DOCTYPE, before any element is validated
  private byte[] oobXxeEml() {
    return ("<?xml version=\"1.0\"?>\n"
            + "<!DOCTYPE eml:eml [<!ENTITY % ext SYSTEM \""
            + entityUrl()
            + "\"> %ext;]>\n"
            + "<eml:eml xmlns:eml=\"eml://ecoinformatics.org/eml-2.1.1\" packageId=\"p\" system=\"s\">"
            + "<dataset><title>t</title></dataset></eml:eml>")
        .getBytes(StandardCharsets.UTF_8);
  }

  private byte[] xxeEmlWithFile() throws IOException {
    Path secret = Files.write(tmp.resolve("secret.txt"), "SECRET".getBytes(StandardCharsets.UTF_8));
    return xxeEml(secret.toUri().toString());
  }

  @Test
  public void testEmlFactoryRejectsDoctype() throws Exception {
    byte[] xml = xxeEmlWithFile();
    assertThrows(SAXException.class, () -> EmlFactory.build(new ByteArrayInputStream(xml)));
  }

  @Test
  public void testEmlValidatorDoesNotResolveExternalEntities() throws Exception {
    EmlValidator validator = EmlValidator.newValidator(EMLProfileVersion.GBIF_1_3);
    byte[] xml = oobXxeEml();
    assertThrows(
        InvalidEmlException.class, () -> validator.validate(new ByteArrayInputStream(xml)));
    assertEquals(0, requests.get(), "validator fetched an external entity");
  }

  @Test
  public void testEmlValidatorRejectsDoctype() throws Exception {
    EmlValidator validator = EmlValidator.newValidator(EMLProfileVersion.GBIF_1_3);
    String valid;
    try (InputStream in =
        getClass().getClassLoader().getResourceAsStream("eml-metadata-profile/sample10-v1.3.xml")) {
      valid = new String(in.readAllBytes(), StandardCharsets.UTF_8);
    }
    // the sample is valid as it is
    validator.validate(valid);
    // a harmless internal DOCTYPE alone makes it invalid
    String withDoctype = "<!DOCTYPE eml:eml [<!ENTITY e \"x\">]>\n" + valid;
    assertThrows(InvalidEmlException.class, () -> validator.validate(withDoctype));
  }

  @Test
  public void testIptValidatorDoesNotResolveExternalEntities() throws Exception {
    Validator validator = ValidatorFactory.getGbifValidator();
    byte[] xml = oobXxeEml();
    assertThrows(
        SAXException.class,
        () -> validator.validate(new StreamSource(new ByteArrayInputStream(xml))));
    assertEquals(0, requests.get(), "validator fetched an external entity");
  }
}
