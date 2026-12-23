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
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ESummaryResultTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void extractsTermsDeduplicatedNumericParentsAndMeshUiFromDynamicUidNode() throws Exception {
        String json = """
                {
                  "header": { "type": "esummary", "version": "0.3" },
                  "result": {
                    "uids": ["68002784"],
                    "68002784": {
                      "uid": "68002784",
                      "ds_meshterms": ["Cholesterol", "Epicholesterol"],
                      "ds_idxlinks": [
                        { "parent": 68002782, "treenum": "D04.210.500.247.222.284" },
                        { "parent": 68013261, "treenum": "D04.210.500.247.808.197" },
                        { "parent": 68013261, "treenum": "D10.570.938.208" },
                        { "parent": 0, "treenum": "ZERO" },
                        { "parent": null, "treenum": "NULL" }
                      ],
                      "ds_meshui": "D002784"
                    }
                  }
                }
                """;

        ESummaryResult summary = objectMapper.readValue(json, ESummaryResult.class);

        assertEquals(List.of("Cholesterol", "Epicholesterol"), summary.extractMeshTerms("68002784").stream().toList());
        assertEquals(Set.of("68002782", "68013261"), summary.extractParents("68002784"));
        assertEquals("D002784", summary.extractMeshUi("68002784"));
    }

    @Test
    void handlesSupplementalConceptRecordWithoutIdxLinksOrTermsSafely() throws Exception {
        String json = """
                {
                  "result": {
                    "uids": ["67553219"],
                    "67553219": {
                      "uid": "67553219",
                      "ds_meshui": "C553219"
                    }
                  }
                }
                """;

        ESummaryResult summary = objectMapper.readValue(json, ESummaryResult.class);

        assertTrue(summary.extractMeshTerms("67553219").isEmpty());
        assertTrue(summary.extractParents("67553219").isEmpty());
        assertEquals("C553219", summary.extractMeshUi("67553219"));
    }

    @Test
    void handlesMissingUidOrNullResultSafely() throws Exception {
        ESummaryResult summary = objectMapper.readValue("{\"result\": {\"uids\": []}}", ESummaryResult.class);

        assertTrue(summary.extractMeshTerms("999").isEmpty());
        assertTrue(summary.extractParents("999").isEmpty());
        assertTrue(summary.extractHeadingMappedToList("999").isEmpty());
        assertNull(summary.extractMeshUi("999"));
    }

    @Test
    void extractsDeduplicatedHeadingMappedToListIgnoringBlankZeroAndNull() throws Exception {
        String json = """
                {
                  "header": { "type": "esummary", "version": "0.3" },
                  "result": {
                    "uids": ["68013261"],
                    "68013261": {
                      "uid": "68013261",
                      "ds_meshterms": ["Sterols", "Sterol"],
                      "ds_idxlinks": [
                        { "parent": 68002776, "treenum": "D04.210.500.247.808" },
                        { "parent": 68008563, "treenum": "D10.570.938" }
                      ],
                      "ds_headingmappedtolist": ["68002776", "68008563", "68002776", "0", " ", null],
                      "ds_meshui": "D013261"
                    }
                  }
                }
                """;

        ESummaryResult summary = objectMapper.readValue(json, ESummaryResult.class);

        assertEquals(List.of("68002776", "68008563"), summary.extractHeadingMappedToList("68013261").stream().toList());
        assertEquals("D013261", summary.extractMeshUi("68013261"));
    }
}
