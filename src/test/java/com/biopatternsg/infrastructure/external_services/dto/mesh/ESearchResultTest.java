/*
 * Copyright © 2026 biopatternsg (biopatternsg@gmail.com)
 *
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
package com.biopatternsg.infrastructure.external_services.dto.mesh;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ESearchResultTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void deserializesIdListFromNcbiJsonResponse() throws Exception {
        String json = """
                {
                  "header": { "type": "esearch", "version": "0.3" },
                  "esearchresult": {
                    "count": "1",
                    "retmax": "1",
                    "retstart": "0",
                    "idlist": ["68002784"],
                    "querytranslation": "D002784[All Fields]"
                  }
                }
                """;

        ESearchResult result = objectMapper.readValue(json, ESearchResult.class);

        assertEquals(List.of("68002784"), result.getIdList());
    }

    @Test
    void returnsEmptyListWhenEsearchResultOrIdListIsMissing() throws Exception {
        ESearchResult emptyResult = objectMapper.readValue("{}", ESearchResult.class);
        ESearchResult emptyIds = objectMapper.readValue("{\"esearchresult\": {}}", ESearchResult.class);

        assertTrue(emptyResult.getIdList().isEmpty());
        assertTrue(emptyIds.getIdList().isEmpty());
    }
}
