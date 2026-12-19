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
package org.gbif.metadata.dc.parse;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertThrows;

/** Checks that Dublin Core documents cannot resolve external entities (XXE). */
public class DatasetDcParserXxeTest {

  @TempDir Path tmp;

  private byte[] xxeDc() throws Exception {
    Path secret = Files.write(tmp.resolve("secret.txt"), "SECRET".getBytes(StandardCharsets.UTF_8));
    return ("<?xml version=\"1.0\"?>\n"
            + "<!DOCTYPE metadata [<!ENTITY xxe SYSTEM \""
            + secret.toUri()
            + "\">]>\n"
            + "<metadata xmlns:dc=\"http://purl.org/dc/terms/\"><dc:title>&xxe;</dc:title></metadata>")
        .getBytes(StandardCharsets.UTF_8);
  }

  @Test
  public void testBuildRejectsDoctype() throws Exception {
    byte[] xml = xxeDc();
    assertThrows(IllegalArgumentException.class, () -> DatasetDcParser.build(xml));
  }

  @Test
  public void testParseRejectsDoctype() throws Exception {
    byte[] xml = xxeDc();
    assertThrows(
        IllegalArgumentException.class, () -> DatasetDcParser.parse(new ByteArrayInputStream(xml)));
  }
}
